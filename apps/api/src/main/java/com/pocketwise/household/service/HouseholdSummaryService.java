package com.pocketwise.household.service;

import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.bill.entity.Bill;
import com.pocketwise.bill.entity.BillStatus;
import com.pocketwise.bill.entity.EffectiveBillStatus;
import com.pocketwise.bill.repository.BillRepository;
import com.pocketwise.bill.service.BillService;
import com.pocketwise.budget.service.BudgetService;
import com.pocketwise.budget.service.SpendingTotals;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.goal.service.GoalService;
import com.pocketwise.household.dto.HouseholdSummaryDtos.ContributionRequest;
import com.pocketwise.household.dto.HouseholdSummaryDtos.ContributionResponse;
import com.pocketwise.household.dto.HouseholdSummaryDtos.HouseholdSummaryResponse;
import com.pocketwise.household.dto.HouseholdSummaryDtos.MemberShare;
import com.pocketwise.household.dto.HouseholdSummaryDtos.MemberSummary;
import com.pocketwise.household.dto.HouseholdSummaryDtos.SplitMethod;
import com.pocketwise.household.entity.Household;
import com.pocketwise.household.entity.HouseholdMember;
import com.pocketwise.household.repository.HouseholdMemberRepository;
import com.pocketwise.household.repository.HouseholdRepository;
import com.pocketwise.income.entity.AmountBasis;
import com.pocketwise.income.entity.IncomeSource;
import com.pocketwise.income.repository.IncomeSourceRepository;
import com.pocketwise.recurrence.Recurrence;
import com.pocketwise.transaction.dto.TransactionFilter;
import com.pocketwise.transaction.service.TransactionService;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The combined household view and contribution calculator. Reads only SHARED records and household plans. */
@Service
public class HouseholdSummaryService {

    static final int UPCOMING_DAYS = 14;

    private final HouseholdAccess access;
    private final HouseholdRepository households;
    private final HouseholdMemberRepository members;
    private final UserRepository userRepository;
    private final UserService users;
    private final UserDates dates;
    private final BillRepository billRepository;
    private final BillService bills;
    private final IncomeSourceRepository incomeSources;
    private final SpendingTotals spending;
    private final BudgetService budgets;
    private final GoalService goals;
    private final TransactionService transactions;

    public HouseholdSummaryService(HouseholdAccess access, HouseholdRepository households,
            HouseholdMemberRepository members, UserRepository userRepository, UserService users, UserDates dates,
            BillRepository billRepository, BillService bills, IncomeSourceRepository incomeSources,
            SpendingTotals spending, BudgetService budgets, GoalService goals, TransactionService transactions) {
        this.access = access;
        this.households = households;
        this.members = members;
        this.userRepository = userRepository;
        this.users = users;
        this.dates = dates;
        this.billRepository = billRepository;
        this.bills = bills;
        this.incomeSources = incomeSources;
        this.spending = spending;
        this.budgets = budgets;
        this.goals = goals;
        this.transactions = transactions;
    }

    @Transactional
    public HouseholdSummaryResponse summary(UUID userId) {
        User user = users.requireActive(userId);
        UUID householdId = access.requireMembership(userId).householdId();
        Household h = households.findById(householdId).orElseThrow(ApiException::notFound);
        String currency = h.getCurrency();
        LocalDate today = dates.today(user.getTimezone());
        YearMonth ym = YearMonth.from(today);
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();

        bills.ensureOccurrences(userId, monthStart, today.plusDays(UPCOMING_DAYS).isAfter(monthEnd)
                ? today.plusDays(UPCOMING_DAYS) : monthEnd);
        List<BillOccurrenceResponse> occ = bills.householdOccurrencesGenerated(userId, householdId, monthStart,
                today.plusDays(UPCOMING_DAYS).isAfter(monthEnd) ? today.plusDays(UPCOMING_DAYS) : monthEnd, today)
                .stream().filter(o -> o.currency().equals(currency)).toList();
        List<BillOccurrenceResponse> monthBills = occ.stream()
                .filter(o -> !o.dueDate().isAfter(monthEnd) && o.status() != EffectiveBillStatus.SKIPPED).toList();
        List<BillOccurrenceResponse> upcoming = occ.stream()
                .filter(o -> o.status() == EffectiveBillStatus.UPCOMING || o.status() == EffectiveBillStatus.DUE
                        || o.status() == EffectiveBillStatus.OVERDUE)
                .filter(o -> !o.dueDate().isAfter(today.plusDays(UPCOMING_DAYS))).limit(10).toList();

        Map<UUID, BigDecimal> spentByMember = spending.householdByMember(householdId, currency, monthStart, monthEnd);
        Map<UUID, BigDecimal> incomeByMember = sharedIncome(householdId, currency, null);
        Map<UUID, BigDecimal> billsByResponsible = new HashMap<>();
        BigDecimal billsMonthly = BigDecimal.ZERO;
        for (Bill b : activeSharedBills(householdId, currency)) {
            BigDecimal monthly = Recurrence.monthlyEquivalent(b.rule(), b.getAmount());
            billsMonthly = billsMonthly.add(monthly);
            billsByResponsible.merge(b.effectiveResponsible(), monthly, BigDecimal::add);
        }

        List<HouseholdMember> active = members.findActiveByHousehold(householdId);
        Map<UUID, User> people = people(active);
        List<MemberSummary> memberSummaries = active.stream().map(m -> new MemberSummary(m.getUserId(),
                people.get(m.getUserId()).getDisplayName(), m.getRole(), m.getUserId().equals(userId),
                MoneyMath.format(spentByMember.getOrDefault(m.getUserId(), BigDecimal.ZERO)),
                incomeByMember.containsKey(m.getUserId()) ? MoneyMath.format(incomeByMember.get(m.getUserId())) : null,
                MoneyMath.format(billsByResponsible.getOrDefault(m.getUserId(), BigDecimal.ZERO)))).toList();

        boolean otherCurrencies = spending.householdHasOtherCurrency(householdId, currency, monthStart, monthEnd);
        return new HouseholdSummaryResponse(householdId, h.getName(), currency, today, monthStart, monthEnd,
                MoneyMath.format(SpendingTotals.total(spentByMember)), MoneyMath.format(billsMonthly),
                MoneyMath.format(sum(monthBills, o -> new BigDecimal(o.amount()))),
                MoneyMath.format(sum(monthBills, o -> new BigDecimal(o.paidAmount()))),
                memberSummaries, upcoming, budgets.household(userId, householdId, ym),
                goals.household(userId, householdId, today),
                transactions.list(userId, new TransactionFilter(null, null, null, null, null, null, null,
                        TransactionFilter.Scope.HOUSEHOLD), 0, 5).items(),
                otherCurrencies);
    }

    @Transactional(readOnly = true)
    public ContributionResponse contributions(UUID userId, ContributionRequest r) {
        users.requireActive(userId);
        UUID householdId = access.requireMembership(userId).householdId();
        Household h = households.findById(householdId).orElseThrow(ApiException::notFound);
        String currency = h.getCurrency();
        List<HouseholdMember> active = members.findActiveByHousehold(householdId);
        Map<UUID, User> people = people(active);
        List<ContributionCalculator.Member> calcMembers = active.stream()
                .map(m -> new ContributionCalculator.Member(m.getUserId(), people.get(m.getUserId()).getDisplayName()))
                .toList();

        BigDecimal billsMonthly = activeSharedBills(householdId, currency).stream()
                .map(b -> Recurrence.monthlyEquivalent(b.rule(), b.getAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean entered = r.total() != null && !r.total().isBlank();
        BigDecimal total = entered ? MoneyMath.parse(r.total().strip()) : billsMonthly;

        AmountBasis basis = r.basis() == null ? AmountBasis.NET : r.basis();
        Map<UUID, BigDecimal> values = new HashMap<>();
        if (r.method() == SplitMethod.INCOME) {
            values.putAll(sharedIncome(householdId, currency, basis));
        } else if (r.method() == SplitMethod.PERCENT || r.method() == SplitMethod.FIXED) {
            if (r.shares() == null) {
                throw ApiException.validation("Enter a value for each member");
            }
            for (MemberShare s : r.shares()) {
                if (calcMembers.stream().noneMatch(m -> m.userId().equals(s.userId()))) {
                    throw ApiException.validation("Shares must be for current household members");
                }
                values.put(s.userId(), new BigDecimal(s.value().strip()));
            }
        }
        ContributionCalculator.Result result = ContributionCalculator.split(r.method(),
                r.method() == SplitMethod.FIXED && !entered ? billsMonthly.signum() > 0 ? billsMonthly : null : total,
                calcMembers, values, currency, basis == AmountBasis.NET ? "net" : "gross");
        String source = r.method() == SplitMethod.FIXED ? "The amounts you entered"
                : entered ? "The amount you entered" : "Monthly cost of shared bills";
        return new ContributionResponse(r.method(), MoneyMath.format(result.total()), currency, source,
                r.method() == SplitMethod.INCOME ? basis : null, result.members(), result.steps(), result.notes());
    }

    /** Monthly-equivalent shared income per member, optionally only for one basis (NET/GROSS). */
    private Map<UUID, BigDecimal> sharedIncome(UUID householdId, String currency, AmountBasis basis) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        for (IncomeSource s : incomeSources.findSharedInHousehold(householdId)) {
            if (!s.getCurrency().equals(currency) || (basis != null && s.getAmountBasis() != basis)) {
                continue;
            }
            result.merge(s.getOwnerUserId(), Recurrence.monthlyEquivalent(s.rule(), s.getAmount()), BigDecimal::add);
        }
        return result;
    }

    private List<Bill> activeSharedBills(UUID householdId, String currency) {
        return billRepository.findSharedInHousehold(householdId).stream()
                .filter(b -> b.getStatus() == BillStatus.ACTIVE && b.getCurrency().equals(currency)).toList();
    }

    private Map<UUID, User> people(List<HouseholdMember> active) {
        return userRepository.findAllById(active.stream().map(HouseholdMember::getUserId).toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private static <T> BigDecimal sum(List<T> items, Function<T, BigDecimal> f) {
        return items.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
