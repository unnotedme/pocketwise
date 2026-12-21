package com.pocketwise.dashboard;

import com.pocketwise.account.dto.AccountResponse;
import com.pocketwise.account.service.AccountService;
import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.bill.entity.EffectiveBillStatus;
import com.pocketwise.bill.service.BillService;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.goal.service.GoalService;
import com.pocketwise.dashboard.DashboardResponse.AvailableToSpend;
import com.pocketwise.dashboard.DashboardResponse.Balances;
import com.pocketwise.dashboard.DashboardResponse.Basis;
import com.pocketwise.dashboard.DashboardResponse.CategorySpend;
import com.pocketwise.dashboard.DashboardResponse.Month;
import com.pocketwise.dashboard.DashboardResponse.NextPayday;
import com.pocketwise.dashboard.DashboardResponse.Setup;
import com.pocketwise.income.dto.IncomeOccurrenceResponse;
import com.pocketwise.income.entity.IncomeOccurrenceStatus;
import com.pocketwise.income.service.IncomeService;
import com.pocketwise.transaction.service.TransactionService;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {

    /** Unpaid bills older than this are not counted (and not generated) by the dashboard. */
    static final int LOOKBACK_DAYS = 90;
    static final int HORIZON_DAYS = 62;
    static final int UPCOMING_BILL_DAYS = 14;
    static final int UPCOMING_INCOME_DAYS = 30;

    private final UserService users;
    private final UserDates dates;
    private final AccountService accounts;
    private final BillService bills;
    private final IncomeService income;
    private final TransactionService transactions;
    private final DashboardQueries queries;
    private final GoalService goals;

    public DashboardService(UserService users, UserDates dates, AccountService accounts, BillService bills,
            IncomeService income, TransactionService transactions, DashboardQueries queries, GoalService goals) {
        this.goals = goals;
        this.users = users;
        this.dates = dates;
        this.accounts = accounts;
        this.bills = bills;
        this.income = income;
        this.transactions = transactions;
        this.queries = queries;
    }

    @Transactional
    public DashboardResponse summary(UUID userId) {
        User user = users.requireActive(userId);
        String currency = user.getDefaultCurrency();
        LocalDate today = dates.today(user.getTimezone());
        YearMonth ym = YearMonth.from(today);
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();
        LocalDate from = today.minusDays(LOOKBACK_DAYS);
        LocalDate to = today.plusDays(HORIZON_DAYS);

        bills.ensureOccurrences(userId, from, to);
        income.ensureOccurrences(userId, from, to);
        // Bills this person is expected to pay: their own, and shared bills assigned to them.
        List<BillOccurrenceResponse> billOcc = bills.occurrencesGenerated(userId, from, to, today).stream()
                .filter(o -> o.currency().equals(currency))
                .filter(o -> userId.equals(o.responsibleUserId())).toList();
        List<IncomeOccurrenceResponse> incomeOcc = income.occurrencesGenerated(userId, from, to, today).stream()
                .filter(o -> o.currency().equals(currency)).toList();

        // ---- Balances
        List<AccountResponse> active = accounts.list(userId).stream().filter(a -> !a.archived()).toList();
        List<AccountResponse> sameCurrency = active.stream().filter(a -> a.currency().equals(currency)).toList();
        List<AccountResponse> included = sameCurrency.stream().filter(AccountResponse::includeInAvailable).toList();
        BigDecimal total = sum(sameCurrency, a -> new BigDecimal(a.currentBalance()));
        BigDecimal includedBalance = sum(included, a -> new BigDecimal(a.currentBalance()));

        // ---- Available to spend
        Optional<IncomeOccurrenceResponse> payday = incomeOcc.stream()
                .filter(o -> o.status() == IncomeOccurrenceStatus.EXPECTED && !o.expectedDate().isBefore(today))
                .findFirst();
        Basis basis = payday.isPresent() ? Basis.NEXT_PAYDAY : Basis.END_OF_MONTH;
        // Bills due on payday itself are assumed to be paid from that pay.
        LocalDate billsThrough = payday.map(p -> p.expectedDate().minusDays(1)).orElse(monthEnd);
        Predicate<BillOccurrenceResponse> unpaid = o -> o.status() == EffectiveBillStatus.UPCOMING
                || o.status() == EffectiveBillStatus.DUE || o.status() == EffectiveBillStatus.OVERDUE;
        List<BillOccurrenceResponse> billsDue = billOcc.stream()
                .filter(unpaid).filter(o -> !o.dueDate().isAfter(billsThrough)).toList();
        BigDecimal billsDueTotal = sum(billsDue, o -> new BigDecimal(o.remainingAmount()));
        BigDecimal overdue = sum(billsDue.stream().filter(o -> o.status() == EffectiveBillStatus.OVERDUE).toList(),
                o -> new BigDecimal(o.remainingAmount()));
        BigDecimal plannedSavings = goals.plannedRemainingThisMonth(userId, currency, today);
        String available = included.isEmpty() ? null
                : MoneyMath.format(includedBalance.subtract(billsDueTotal).subtract(plannedSavings));
        NextPayday next = payday.map(p -> new NextPayday(p.expectedDate(), p.expectedAmount(), p.sourceName(), p.id()))
                .orElse(null);

        // ---- This month
        DashboardQueries.Totals totals = queries.totals(userId, currency, monthStart, monthEnd);
        List<IncomeOccurrenceResponse> monthIncome = incomeOcc.stream()
                .filter(o -> !o.expectedDate().isBefore(monthStart) && !o.expectedDate().isAfter(monthEnd))
                .filter(o -> o.status() != IncomeOccurrenceStatus.MISSED).toList();
        List<BillOccurrenceResponse> monthBills = billOcc.stream()
                .filter(o -> !o.dueDate().isBefore(monthStart) && !o.dueDate().isAfter(monthEnd))
                .filter(o -> o.status() != EffectiveBillStatus.SKIPPED).toList();
        Month month = new Month(monthStart, monthEnd, MoneyMath.format(totals.spent()), MoneyMath.format(totals.income()),
                MoneyMath.format(sum(monthIncome, o -> new BigDecimal(o.expectedAmount()))),
                MoneyMath.format(sum(monthBills, o -> new BigDecimal(o.amount()))),
                MoneyMath.format(sum(monthBills, o -> new BigDecimal(o.paidAmount()))));

        List<CategorySpend> byCategory = queries.spendingByCategory(userId, currency, monthStart, monthEnd).stream()
                .map(c -> new CategorySpend(c.categoryId(), MoneyMath.format(c.amount()))).toList();

        List<BillOccurrenceResponse> upcomingBills = billOcc.stream().filter(unpaid)
                .filter(o -> !o.dueDate().isAfter(today.plusDays(UPCOMING_BILL_DAYS))).limit(8).toList();
        List<IncomeOccurrenceResponse> upcomingIncome = incomeOcc.stream()
                .filter(o -> o.status() == IncomeOccurrenceStatus.EXPECTED)
                .filter(o -> !o.expectedDate().isBefore(today.minusDays(UPCOMING_BILL_DAYS))
                        && !o.expectedDate().isAfter(today.plusDays(UPCOMING_INCOME_DAYS)))
                .limit(6).toList();

        Setup setup = new Setup(!active.isEmpty(), !income.list(userId).isEmpty(), !bills.list(userId).isEmpty(),
                queries.hasTransactions(userId));

        return new DashboardResponse(today, currency, setup,
                new Balances(MoneyMath.format(total), MoneyMath.format(includedBalance), sameCurrency.size()),
                new AvailableToSpend(available, MoneyMath.format(includedBalance), MoneyMath.format(billsDueTotal),
                        MoneyMath.format(overdue), MoneyMath.format(plannedSavings), billsDue.size(), billsThrough, basis,
                        next),
                month, byCategory, upcomingBills, upcomingIncome, transactions.recent(userId, 5),
                queries.hasOtherCurrencyActivity(userId, currency, monthStart, monthEnd));
    }

    private static <T> BigDecimal sum(List<T> items, Function<T, BigDecimal> f) {
        return items.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
