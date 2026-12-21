package com.pocketwise.notification.service;

import com.pocketwise.bank.entity.ConnectionStatus;
import com.pocketwise.bank.entity.FinancialConnection;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.bill.entity.EffectiveBillStatus;
import com.pocketwise.bill.service.BillService;
import com.pocketwise.budget.dto.BudgetDtos.BudgetResponse;
import com.pocketwise.budget.dto.BudgetDtos.BudgetState;
import com.pocketwise.budget.service.BudgetService;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.income.dto.IncomeOccurrenceResponse;
import com.pocketwise.income.entity.IncomeOccurrenceStatus;
import com.pocketwise.income.service.IncomeService;
import com.pocketwise.notification.config.NotificationProperties;
import com.pocketwise.notification.model.NotificationType;
import com.pocketwise.notification.service.NotificationPreferenceService.Settings;
import com.pocketwise.notification.service.NotificationService.Draft;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Looks at each user's bills, paydays, budgets and bank connections in their own timezone and creates the
 * reminders that are due. Runs every {@code generator-interval} (15 minutes) and visits each user at most once per {@code checkEvery};
 * notification keys make every reminder idempotent, so overlapping runs are harmless.
 *
 * <p>Wording is calm and factual: "is still open", never "overdue!" or anything that shames.
 */
@Component
public class ReminderGenerator {

    private static final Logger log = LoggerFactory.getLogger(ReminderGenerator.class);
    private static final int PAST_DUE_WINDOW_DAYS = 7;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final UserRepository users;
    private final BillService bills;
    private final IncomeService income;
    private final BudgetService budgets;
    private final FinancialConnectionRepository connections;
    private final NotificationService notifications;
    private final NotificationPreferenceService preferences;
    private final NotificationProperties props;
    private final UserDates dates;
    private final Clock clock;

    public ReminderGenerator(JdbcTemplate jdbc, TransactionTemplate tx, UserRepository users, BillService bills,
            IncomeService income, BudgetService budgets, FinancialConnectionRepository connections,
            NotificationService notifications, NotificationPreferenceService preferences, NotificationProperties props,
            UserDates dates, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.users = users;
        this.bills = bills;
        this.income = income;
        this.budgets = budgets;
        this.connections = connections;
        this.notifications = notifications;
        this.preferences = preferences;
        this.props = props;
        this.dates = dates;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${pocketwise.notifications.generator-interval:PT15M}",
            fixedDelayString = "${pocketwise.notifications.generator-interval:PT15M}")
    public void scheduled() {
        if (props.schedulerEnabled()) {
            int n = runDue();
            if (n > 0) log.info("Reminder check visited {} user(s)", n);
        }
    }

    /** Visits users not checked within {@code checkEvery}; returns how many were visited. */
    public int runDue() {
        Instant cutoff = clock.instant().minus(props.checkEvery());
        List<UUID> due = jdbc.queryForList("""
                SELECT u.id FROM users u LEFT JOIN notification_settings s ON s.user_id = u.id
                WHERE u.status = 'ACTIVE' AND u.onboarding_completed_at IS NOT NULL
                  AND (s.last_checked_at IS NULL OR s.last_checked_at < ?)
                ORDER BY s.last_checked_at NULLS FIRST LIMIT 500
                """, UUID.class, Timestamp.from(cutoff));
        for (UUID id : due) {
            try {
                checkUser(id);
            } catch (RuntimeException e) {
                log.warn("Reminder check for user {} failed: {}", id, e.getClass().getSimpleName());
                markChecked(id);
            }
        }
        return due.size();
    }

    /** Creates whatever reminders are due for one user now. Returns how many were new. */
    public int checkUser(UUID userId) {
        Integer created = tx.execute(status -> {
            User user = users.findById(userId).filter(User::isActive).orElse(null);
            if (user == null) return 0;
            Settings settings = preferences.settings(userId);
            LocalDate today = dates.today(user.getTimezone());
            Locale locale = Locale.forLanguageTag(user.getLocale() == null ? "en-CA" : user.getLocale());
            int n = 0;
            n += billReminders(user, today, settings.billLeadDays(), locale);
            n += paydayReminders(user, today, locale);
            n += budgetReminders(user, today, locale);
            n += bankReminders(user);
            return n;
        });
        markChecked(userId);
        return created == null ? 0 : created;
    }

    private int billReminders(User user, LocalDate today, int leadDays, Locale locale) {
        int n = 0;
        List<BillOccurrenceResponse> occ = bills.occurrences(user.getId(), today.minusDays(PAST_DUE_WINDOW_DAYS),
                today.plusDays(leadDays));
        for (BillOccurrenceResponse o : occ) {
            long days = ChronoUnit.DAYS.between(today, o.dueDate());
            String amount = money(o.remainingAmount(), o.currency(), locale);
            String date = o.dueDate().format(DateTimeFormatter.ofPattern("EEE, MMM d", locale));
            if ((o.status() == EffectiveBillStatus.UPCOMING || o.status() == EffectiveBillStatus.DUE) && days >= 0
                    && days <= leadDays) {
                String when = days == 0 ? "today" : days == 1 ? "tomorrow" : "in " + days + " days";
                Draft d = o.autopay()
                        ? new Draft(NotificationType.BILL_DUE, "bill-due:" + o.id(), o.billName() + " autopays " + when,
                                amount + " on " + date + ". Worth checking the account has enough in it.", "/bills")
                        : new Draft(NotificationType.BILL_DUE, "bill-due:" + o.id(), o.billName() + " is due " + when,
                                amount + " due " + date + ". Mark it paid in Pocketwise once it’s done.", "/bills");
                if (notifications.notify(user.getId(), d)) n++;
            } else if (o.status() == EffectiveBillStatus.OVERDUE && !o.autopay() && days < 0
                    && -days <= PAST_DUE_WINDOW_DAYS) {
                Draft d = new Draft(NotificationType.BILL_PAST_DUE, "bill-past-due:" + o.id(),
                        o.billName() + " is still open",
                        amount + " was due " + date + ". If you’ve already paid it, mark it paid so your numbers stay "
                                + "accurate.", "/bills");
                if (notifications.notify(user.getId(), d)) n++;
            }
        }
        return n;
    }

    private int paydayReminders(User user, LocalDate today, Locale locale) {
        int n = 0;
        for (IncomeOccurrenceResponse o : income.occurrences(user.getId(), today, today)) {
            if (o.status() != IncomeOccurrenceStatus.EXPECTED) continue;
            Draft d = new Draft(NotificationType.PAYDAY, "payday:" + o.id(), "Payday expected today: " + o.sourceName(),
                    money(o.expectedAmount(), o.currency(), locale) + " expected. Confirm it once it arrives so "
                            + "available to spend stays accurate.", "/income");
            if (notifications.notify(user.getId(), d)) n++;
        }
        return n;
    }

    private int budgetReminders(User user, LocalDate today, Locale locale) {
        int n = 0;
        YearMonth month = YearMonth.from(today);
        for (BudgetResponse b : budgets.list(user.getId(), month)) {
            String name = b.categoryName() == null ? "Your overall" : b.categoryName();
            String used = money(b.spent(), b.currency(), locale) + " of " + money(b.amount(), b.currency(), locale);
            if (b.state() == BudgetState.OVER) {
                Draft d = new Draft(NotificationType.BUDGET_OVER, "budget-over:" + b.id() + ":" + month,
                        name + " budget went over for " + monthName(month, locale),
                        used + " used. Nothing urgent: you could adjust the budget, or use it to plan next month.",
                        "/budgets");
                if (notifications.notify(user.getId(), d)) n++;
            } else if (b.state() == BudgetState.NEARING) {
                long daysLeft = ChronoUnit.DAYS.between(today, month.atEndOfMonth());
                Draft d = new Draft(NotificationType.BUDGET_NEARING, "budget-nearing:" + b.id() + ":" + month,
                        name + " budget is at " + b.percentUsed() + "%",
                        used + " used, with " + daysLeft + (daysLeft == 1 ? " day" : " days") + " left in "
                                + monthName(month, locale) + ".", "/budgets");
                if (notifications.notify(user.getId(), d)) n++;
            }
        }
        return n;
    }

    private int bankReminders(User user) {
        int n = 0;
        for (FinancialConnection c : connections.findLiveForOwner(user.getId())) {
            if (c.getStatus() != ConnectionStatus.NEEDS_REAUTH) continue;
            String since = c.getLastSyncedAt() == null ? "never" : Long.toString(c.getLastSyncedAt().getEpochSecond());
            Draft d = new Draft(NotificationType.BANK_ATTENTION, "bank-reauth:" + c.getId() + ":" + since,
                    c.getInstitutionName() + " needs you to sign in again",
                    "Balances and transactions from this bank won’t update until you reconnect it on the Accounts page.",
                    "/accounts");
            if (notifications.notify(user.getId(), d)) n++;
        }
        return n;
    }

    private void markChecked(UUID userId) {
        jdbc.update("""
                INSERT INTO notification_settings (user_id, quiet_start, quiet_end, last_checked_at)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET last_checked_at = EXCLUDED.last_checked_at
                """, userId, java.sql.Time.valueOf(NotificationPreferenceService.DEFAULT_QUIET_START),
                java.sql.Time.valueOf(NotificationPreferenceService.DEFAULT_QUIET_END), Timestamp.from(clock.instant()));
    }

    static String money(String amount, String currency, Locale locale) {
        NumberFormat f = NumberFormat.getCurrencyInstance(locale);
        f.setCurrency(Currency.getInstance(currency));
        return f.format(new BigDecimal(amount == null ? "0" : amount));
    }

    private static String monthName(YearMonth m, Locale locale) {
        return m.format(DateTimeFormatter.ofPattern("MMMM", locale));
    }
}
