package com.pocketwise.forecast;

import com.pocketwise.account.dto.AccountResponse;
import com.pocketwise.account.service.AccountService;
import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.bill.entity.EffectiveBillStatus;
import com.pocketwise.bill.service.BillService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.forecast.ForecastDtos.AffordRequest;
import com.pocketwise.forecast.ForecastDtos.AffordResponse;
import com.pocketwise.forecast.ForecastDtos.DayDto;
import com.pocketwise.forecast.ForecastDtos.EventDto;
import com.pocketwise.forecast.ForecastDtos.ForecastResponse;
import com.pocketwise.forecast.ForecastDtos.Verdict;
import com.pocketwise.forecast.ForecastEngine.Day;
import com.pocketwise.forecast.ForecastEngine.Event;
import com.pocketwise.forecast.ForecastEngine.EventType;
import com.pocketwise.forecast.ForecastEngine.Projection;
import com.pocketwise.goal.service.GoalService;
import com.pocketwise.income.dto.IncomeOccurrenceResponse;
import com.pocketwise.income.entity.IncomeOccurrenceStatus;
import com.pocketwise.income.service.IncomeService;
import com.pocketwise.recurrence.Frequency;
import com.pocketwise.recurringcharge.RecurringChargeService;
import com.pocketwise.recurringcharge.RecurringDetector.Suggestion;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Projects the balance of the accounts counted in "available to spend", day by day: bills you're
 * responsible for, expected pay, planned savings, charges that look like bills but aren't set up yet, and
 * (optionally) your usual everyday spending. It's an estimate built only from what Pocketwise knows.
 */
@Service
public class ForecastService {

    public static final int DEFAULT_DAYS = 60;
    public static final int MAX_DAYS = 180;
    static final int EVERYDAY_LOOKBACK_DAYS = 90;
    static final int EVERYDAY_MIN_HISTORY_DAYS = 14;
    static final int BILL_LOOKBACK_DAYS = 90;
    static final BigDecimal MIN_CUSHION = new BigDecimal("100.00");

    private final UserService users;
    private final UserDates dates;
    private final AccountService accounts;
    private final BillService bills;
    private final IncomeService income;
    private final GoalService goals;
    private final RecurringChargeService recurring;
    private final NamedParameterJdbcTemplate jdbc;

    public ForecastService(UserService users, UserDates dates, AccountService accounts, BillService bills,
            IncomeService income, GoalService goals, RecurringChargeService recurring, NamedParameterJdbcTemplate jdbc) {
        this.users = users;
        this.dates = dates;
        this.accounts = accounts;
        this.bills = bills;
        this.income = income;
        this.goals = goals;
        this.recurring = recurring;
        this.jdbc = jdbc;
    }

    /** Everything a projection needs, loaded once. */
    record Inputs(LocalDate today, String currency, BigDecimal start, int accountCount, List<Event> events,
            BigDecimal dailyEveryday, LocalDate nextPayday, LocalDate billsThrough, BigDecimal availableToSpend) {}

    @Transactional
    public ForecastResponse forecast(UUID userId, int days, boolean includeEveryday) {
        if (days < 7 || days > MAX_DAYS) {
            throw ApiException.validation("days must be between 7 and " + MAX_DAYS);
        }
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        Inputs in = inputs(userId, user.getDefaultCurrency(), today, today.plusDays(days), includeEveryday);
        if (in == null) {
            return ForecastResponse.unavailable(today, user.getDefaultCurrency());
        }
        Projection p = ForecastEngine.project(in.start(), today, today.plusDays(days), in.events(), in.dailyEveryday());
        Day lowestBeforePayday = in.nextPayday() == null ? null : p.lowestThrough(in.nextPayday().minusDays(1));
        return new ForecastResponse(true, today, in.currency(), MoneyMath.format(in.start()), in.accountCount(),
                in.dailyEveryday() == null ? null : MoneyMath.format(in.dailyEveryday()), includeEveryday,
                MoneyMath.format(p.lowestBalance()), p.lowestDate(), p.firstBelowZero(), in.nextPayday(),
                lowestBeforePayday == null ? null : MoneyMath.format(lowestBeforePayday.balance()),
                lowestBeforePayday == null ? null : lowestBeforePayday.date(),
                p.days().stream().map(ForecastService::day).toList());
    }

    /**
     * "Can I afford this?": runs the forecast with and without the purchase and says whether the balance
     * stays above a small cushion, dips into planned savings, or runs short, and when waiting would help.
     */
    @Transactional
    public AffordResponse afford(UUID userId, AffordRequest request) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        LocalDate date = request.date() == null ? today : request.date();
        if (date.isBefore(today) || date.isAfter(today.plusDays(365))) {
            throw ApiException.validation("Choose a date between today and a year from now");
        }
        BigDecimal amount = MoneyMath.parse(request.amount().strip());
        boolean everyday = request.includeEveryday() == null || request.includeEveryday();
        LocalDate end = date.plusDays(45);
        LocalDate horizon = end.isAfter(today.plusDays(DEFAULT_DAYS)) ? end : today.plusDays(DEFAULT_DAYS);
        Inputs in = inputs(userId, user.getDefaultCurrency(), today, horizon.plusDays(120), everyday);
        if (in == null) {
            throw ApiException.validation("Add an account that counts toward available to spend first");
        }
        String label = request.description() == null || request.description().isBlank() ? "This purchase"
                : request.description().strip();

        BigDecimal cushion = in.dailyEveryday() == null ? MIN_CUSHION
                : in.dailyEveryday().multiply(BigDecimal.valueOf(7)).max(MIN_CUSHION).setScale(2, RoundingMode.HALF_EVEN);
        Projection without = ForecastEngine.project(in.start(), today, horizon, in.events(), in.dailyEveryday());
        Outcome with = outcome(in, today, horizon, date, amount, label, cushion);

        Verdict verdict = with.verdict();
        LocalDate betterDate = null;
        if (verdict != Verdict.COMFORTABLE) {
            // Would waiting for a payday make it comfortable? Try the next few paydays.
            List<LocalDate> paydays = in.events().stream().filter(e -> e.type() == EventType.INCOME)
                    .map(Event::date).filter(d -> d.isAfter(date) && !d.isAfter(today.plusDays(120))).distinct().sorted()
                    .limit(4).toList();
            for (LocalDate candidate : paydays) {
                LocalDate candidateEnd = candidate.plusDays(45);
                Outcome o = outcome(in, today, candidateEnd.isAfter(horizon) ? candidateEnd : horizon, candidate, amount,
                        label, cushion);
                if (o.verdict() == Verdict.COMFORTABLE) {
                    betterDate = candidate;
                    break;
                }
            }
        }
        Day lowestWithout = without.lowestFrom(date);
        String availableAfter = in.availableToSpend() != null && in.billsThrough() != null && !date.isAfter(in.billsThrough())
                ? MoneyMath.format(in.availableToSpend().subtract(amount)) : null;
        return new AffordResponse(verdict, MoneyMath.format(amount), date, label, in.currency(),
                MoneyMath.format(lowestWithout.balance()), lowestWithout.date(),
                MoneyMath.format(with.lowest().balance()), with.lowest().date(),
                with.firstBelowZero(), with.lowest().balance().signum() < 0 ? MoneyMath.format(with.lowest().balance().negate()) : null,
                MoneyMath.format(cushion), in.availableToSpend() == null ? null : MoneyMath.format(in.availableToSpend()),
                availableAfter, in.nextPayday(), betterDate, in.dailyEveryday() == null ? null : MoneyMath.format(in.dailyEveryday()));
    }

    private record Outcome(Verdict verdict, Day lowest, LocalDate firstBelowZero) {}

    private Outcome outcome(Inputs in, LocalDate today, LocalDate horizon, LocalDate date, BigDecimal amount, String label,
            BigDecimal cushion) {
        List<Event> events = new ArrayList<>(in.events());
        events.add(new Event(date, EventType.PURCHASE, label, amount.negate(), false));
        Projection with = ForecastEngine.project(in.start(), today, horizon, events, in.dailyEveryday());
        Day lowest = with.lowestFrom(date);
        LocalDate below = with.days().stream().filter(d -> !d.date().isBefore(date) && d.balance().signum() < 0)
                .map(Day::date).findFirst().orElse(null);
        Verdict verdict;
        if (lowest.balance().compareTo(cushion) >= 0) {
            verdict = Verdict.COMFORTABLE;
        } else if (lowest.balance().signum() >= 0) {
            verdict = Verdict.TIGHT;
        } else {
            List<Event> noSavings = events.stream().filter(e -> e.type() != EventType.SAVINGS).toList();
            Day lowestNoSavings = ForecastEngine.project(in.start(), today, horizon, noSavings, in.dailyEveryday())
                    .lowestFrom(date);
            verdict = lowestNoSavings.balance().signum() >= 0 ? Verdict.ONLY_BY_PAUSING_SAVINGS : Verdict.SHORT;
        }
        return new Outcome(verdict, lowest, below);
    }

    // ----------------------------------------------------------------------------------- inputs

    Inputs inputs(UUID userId, String currency, LocalDate today, LocalDate end, boolean includeEveryday) {
        List<AccountResponse> included = accounts.list(userId).stream()
                .filter(a -> !a.archived() && a.includeInAvailable() && a.currency().equals(currency)).toList();
        if (included.isEmpty()) {
            return null;
        }
        BigDecimal start = included.stream().map(a -> new BigDecimal(a.currentBalance())).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Event> events = new ArrayList<>();

        LocalDate from = today.minusDays(BILL_LOOKBACK_DAYS);
        bills.ensureOccurrences(userId, from, end);
        income.ensureOccurrences(userId, from, end);
        for (BillOccurrenceResponse o : bills.occurrencesGenerated(userId, from, end, today)) {
            boolean unpaid = o.status() == EffectiveBillStatus.UPCOMING || o.status() == EffectiveBillStatus.DUE
                    || o.status() == EffectiveBillStatus.OVERDUE;
            if (unpaid && o.currency().equals(currency) && userId.equals(o.responsibleUserId())) {
                events.add(new Event(o.dueDate(), EventType.BILL, o.billName(), new BigDecimal(o.remainingAmount()).negate(),
                        o.dueDate().isBefore(today)));
            }
        }
        List<IncomeOccurrenceResponse> pay = income.occurrencesGenerated(userId, from, end, today).stream()
                .filter(o -> o.currency().equals(currency) && o.status() == IncomeOccurrenceStatus.EXPECTED
                        && !o.expectedDate().isBefore(today))
                .toList();
        for (IncomeOccurrenceResponse o : pay) {
            events.add(new Event(o.expectedDate(), EventType.INCOME, o.sourceName(), new BigDecimal(o.expectedAmount()), false));
        }
        LocalDate nextPayday = pay.stream().map(IncomeOccurrenceResponse::expectedDate).min(LocalDate::compareTo).orElse(null);

        BigDecimal thisMonthSavings = goals.plannedRemainingThisMonth(userId, currency, today);
        if (thisMonthSavings.signum() > 0) {
            events.add(new Event(today, EventType.SAVINGS, "Planned savings this month", thisMonthSavings.negate(), false));
        }
        int months = (int) ChronoUnit.MONTHS.between(YearMonth.from(today), YearMonth.from(end));
        goals.plannedFutureMonths(userId, currency, today, months).forEach((ym, amount) -> events.add(
                new Event(ym.atDay(1), EventType.SAVINGS, "Planned savings", amount.negate(), false)));

        List<Suggestion> likely = recurring.detect(userId, currency, today);
        for (Suggestion s : likely) {
            for (LocalDate d = s.nextDate(); !d.isAfter(end); d = next(d, s.frequency())) {
                events.add(new Event(d, EventType.LIKELY_BILL, s.name(), s.typicalAmount().negate(), false));
            }
        }
        BigDecimal daily = includeEveryday ? everydayPerDay(userId, currency, today, likely) : null;

        // Same rule as the dashboard: bills due before the next payday (or by month end) come out of what's available.
        LocalDate billsThrough = nextPayday != null ? nextPayday.minusDays(1) : YearMonth.from(today).atEndOfMonth();
        BigDecimal billsDue = events.stream().filter(e -> e.type() == EventType.BILL && !e.date().isAfter(billsThrough))
                .map(e -> e.amount().negate()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal available = start.subtract(billsDue).subtract(thisMonthSavings);
        return new Inputs(today, currency, start, included.size(), events, daily, nextPayday, billsThrough, available);
    }

    /**
     * Typical everyday spending per day over the last 90 days: money out minus refunds, leaving out bill
     * payments and the charges that look like bills (those are already scheduled). Null with under two weeks
     * of history.
     */
    BigDecimal everydayPerDay(UUID userId, String currency, LocalDate today, List<Suggestion> likely) {
        Set<UUID> scheduled = new HashSet<>();
        likely.forEach(s -> scheduled.addAll(s.transactionIds()));
        record Row(UUID id, LocalDate date, BigDecimal spent) {}
        List<Row> rows = jdbc.query("""
                SELECT t.id, t.transaction_date,
                       CASE WHEN t.direction = 'DEBIT' THEN t.amount ELSE -t.amount END AS spent
                FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
                WHERE t.owner_user_id = :userId AND t.deleted_at IS NULL AND t.currency = :currency
                  AND t.source <> 'RECURRING' AND t.transaction_date BETWEEN :from AND :today
                  AND (t.direction = 'DEBIT' OR (t.direction = 'CREDIT' AND c.kind = 'EXPENSE'))
                  AND NOT EXISTS (SELECT 1 FROM bill_payments bp WHERE bp.transaction_id = t.id)
                """, Map.of("userId", userId, "currency", currency, "from", today.minusDays(EVERYDAY_LOOKBACK_DAYS - 1),
                        "today", today),
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3)));
        LocalDate first = jdbc.queryForObject("""
                SELECT min(transaction_date) FROM transactions WHERE owner_user_id = :userId AND deleted_at IS NULL
                """, Map.of("userId", userId), LocalDate.class);
        if (first == null) {
            return null;
        }
        long covered = Math.min(EVERYDAY_LOOKBACK_DAYS, ChronoUnit.DAYS.between(first, today) + 1);
        if (covered < EVERYDAY_MIN_HISTORY_DAYS) {
            return null;
        }
        BigDecimal total = rows.stream().filter(r -> !scheduled.contains(r.id())).map(Row::spent)
                .reduce(BigDecimal.ZERO, BigDecimal::add).max(BigDecimal.ZERO);
        return total.divide(BigDecimal.valueOf(covered), 2, RoundingMode.HALF_EVEN);
    }

    private static LocalDate next(LocalDate d, Frequency f) {
        return switch (f) {
            case WEEKLY -> d.plusWeeks(1);
            case BIWEEKLY -> d.plusWeeks(2);
            case MONTHLY -> d.plusMonths(1);
            case QUARTERLY -> d.plusMonths(3);
            default -> d.plusYears(1);
        };
    }

    private static DayDto day(Day d) {
        return new DayDto(d.date(), MoneyMath.format(d.balance()), MoneyMath.format(d.everyday()),
                d.events().stream().map(e -> new EventDto(e.type(), e.label(), MoneyMath.format(e.amount()), e.overdue()))
                        .toList());
    }
}
