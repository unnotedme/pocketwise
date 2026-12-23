package com.pocketwise.goal.service;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.PlanScope;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.goal.dto.GoalDtos.ContributionRequest;
import com.pocketwise.goal.dto.GoalDtos.ContributionResponse;
import com.pocketwise.goal.dto.GoalDtos.GoalRequest;
import com.pocketwise.goal.dto.GoalDtos.GoalResponse;
import com.pocketwise.goal.entity.SavingsContribution;
import com.pocketwise.goal.entity.SavingsGoal;
import com.pocketwise.goal.repository.SavingsContributionRepository;
import com.pocketwise.goal.repository.SavingsGoalRepository;
import com.pocketwise.household.entity.Household;
import com.pocketwise.household.repository.HouseholdRepository;
import com.pocketwise.household.service.HouseholdAccess;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoalService {

    static final int RECENT_CONTRIBUTIONS = 5;

    private final SavingsGoalRepository goals;
    private final SavingsContributionRepository contributions;
    private final HouseholdAccess households;
    private final HouseholdRepository householdRepository;
    private final UserRepository userRepository;
    private final UserService users;
    private final UserDates dates;
    private final Clock clock;

    public GoalService(SavingsGoalRepository goals, SavingsContributionRepository contributions,
            HouseholdAccess households, HouseholdRepository householdRepository, UserRepository userRepository,
            UserService users, UserDates dates, Clock clock) {
        this.goals = goals;
        this.contributions = contributions;
        this.households = households;
        this.householdRepository = householdRepository;
        this.userRepository = userRepository;
        this.users = users;
        this.dates = dates;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<GoalResponse> list(UUID userId) {
        User user = users.requireActive(userId);
        List<SavingsGoal> list = new ArrayList<>(goals.findPersonal(userId));
        UUID householdId = households.householdIdOrNull(userId);
        if (householdId != null) {
            list.addAll(goals.findHousehold(householdId));
        }
        return toResponses(userId, list, dates.today(user.getTimezone()));
    }

    @Transactional(readOnly = true)
    public List<GoalResponse> household(UUID userId, UUID householdId, LocalDate today) {
        return toResponses(userId, goals.findHousehold(householdId), today);
    }

    @Transactional
    public GoalResponse create(UUID userId, GoalRequest r) {
        User user = users.requireActive(userId);
        SavingsGoal g;
        if (r.scope() == PlanScope.HOUSEHOLD) {
            UUID householdId = households.requireMembership(userId).householdId();
            Household h = householdRepository.findById(householdId).orElseThrow();
            g = SavingsGoal.household(householdId, userId, h.getCurrency());
        } else {
            g = SavingsGoal.personal(userId, user.getDefaultCurrency());
        }
        apply(g, r, dates.today(user.getTimezone()));
        goals.save(g);
        return toResponses(userId, List.of(g), dates.today(user.getTimezone())).getFirst();
    }

    @Transactional
    public GoalResponse update(UUID userId, UUID goalId, GoalRequest r) {
        User user = users.requireActive(userId);
        SavingsGoal g = requireEditable(userId, goalId);
        apply(g, r, dates.today(user.getTimezone()));
        goals.flush();
        return toResponses(userId, List.of(g), dates.today(user.getTimezone())).getFirst();
    }

    /** Archives the goal; its contribution history is kept. */
    @Transactional
    public void delete(UUID userId, UUID goalId) {
        users.requireActive(userId);
        requireEditable(userId, goalId).archive(clock.instant());
    }

    @Transactional
    public GoalResponse contribute(UUID userId, UUID goalId, ContributionRequest r) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        SavingsGoal g = requireEditable(userId, goalId);
        BigDecimal amount = MoneyMath.parse(r.amount().strip());
        if (amount.signum() == 0) {
            throw ApiException.validation("Enter an amount other than zero");
        }
        LocalDate on = r.contributedOn() == null ? today : r.contributedOn();
        if (on.isAfter(today) || on.isBefore(LocalDate.of(2000, 1, 1))) {
            throw ApiException.validation("Date can't be in the future");
        }
        if (amount.signum() < 0 && contributions.totalFor(g.getId()).add(amount).signum() < 0) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "You can't withdraw more than this goal has saved");
        }
        contributions.save(new SavingsContribution(g.getId(), userId, amount, on, r.note()));
        contributions.flush();
        return toResponses(userId, List.of(g), today).getFirst();
    }

    /** Only the person who recorded a contribution can remove it. */
    @Transactional
    public GoalResponse deleteContribution(UUID userId, UUID contributionId) {
        User user = users.requireActive(userId);
        SavingsContribution c = contributions.findById(contributionId).orElseThrow(ApiException::notFound);
        SavingsGoal g = requireEditable(userId, c.getGoalId());
        if (!userId.equals(c.getUserId())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only the person who recorded this can remove it");
        }
        if (c.getAmount().signum() > 0 && contributions.totalFor(g.getId()).subtract(c.getAmount()).signum() < 0) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "Removing this would leave the goal below zero. Remove the withdrawal first.");
        }
        contributions.delete(c);
        contributions.flush();
        return toResponses(userId, List.of(g), dates.today(user.getTimezone())).getFirst();
    }

    /**
     * Savings still planned this month, for available-to-spend: for each of your personal goals in
     * {@code currency} with a planned monthly amount, what you haven't put in yet this month (never more
     * than the goal still needs). Household goals are planned together and not counted here.
     */
    @Transactional(readOnly = true)
    public BigDecimal plannedRemainingThisMonth(UUID userId, String currency, LocalDate today) {
        YearMonth ym = YearMonth.from(today);
        BigDecimal total = BigDecimal.ZERO;
        for (SavingsGoal g : goals.findPersonal(userId)) {
            if (g.getPlannedMonthlyContribution() == null || !g.getCurrency().equals(currency)) {
                continue;
            }
            BigDecimal stillNeeded = g.getTargetAmount().subtract(contributions.totalFor(g.getId()));
            if (stillNeeded.signum() <= 0) {
                continue;
            }
            BigDecimal done = contributions.totalByUserBetween(g.getId(), userId, ym.atDay(1), ym.atEndOfMonth());
            BigDecimal left = g.getPlannedMonthlyContribution().subtract(done.max(BigDecimal.ZERO)).max(BigDecimal.ZERO);
            total = total.add(left.min(stillNeeded));
        }
        return total;
    }

    /**
     * Planned contributions for the months after this one (keyed by month), for the forecast. Each goal
     * contributes its planned monthly amount until it would be fully funded.
     */
    @Transactional(readOnly = true)
    public java.util.Map<YearMonth, BigDecimal> plannedFutureMonths(UUID userId, String currency, LocalDate today, int months) {
        YearMonth ym = YearMonth.from(today);
        java.util.Map<YearMonth, BigDecimal> out = new java.util.TreeMap<>();
        for (SavingsGoal g : goals.findPersonal(userId)) {
            if (g.getPlannedMonthlyContribution() == null || !g.getCurrency().equals(currency)) {
                continue;
            }
            BigDecimal remaining = g.getTargetAmount().subtract(contributions.totalFor(g.getId()));
            BigDecimal done = contributions.totalByUserBetween(g.getId(), userId, ym.atDay(1), ym.atEndOfMonth());
            BigDecimal leftThisMonth = g.getPlannedMonthlyContribution().subtract(done.max(BigDecimal.ZERO)).max(BigDecimal.ZERO);
            remaining = remaining.subtract(leftThisMonth.min(remaining.max(BigDecimal.ZERO)));
            for (int i = 1; i <= months && remaining.signum() > 0; i++) {
                BigDecimal amount = g.getPlannedMonthlyContribution().min(remaining);
                out.merge(ym.plusMonths(i), amount, BigDecimal::add);
                remaining = remaining.subtract(amount);
            }
        }
        return out;
    }

    private void apply(SavingsGoal g, GoalRequest r, LocalDate today) {
        BigDecimal target = MoneyMath.parse(r.targetAmount().strip());
        BigDecimal planned = r.plannedMonthlyContribution() == null || r.plannedMonthlyContribution().isBlank() ? null
                : MoneyMath.parse(r.plannedMonthlyContribution().strip());
        if (r.targetDate() != null && (r.targetDate().isBefore(today) || r.targetDate().isAfter(LocalDate.of(2100, 12, 31)))) {
            if (!Objects.equals(r.targetDate(), g.getTargetDate())) {
                throw ApiException.validation("Target date must be today or later");
            }
        }
        g.apply(r.name(), target, r.targetDate(), planned);
    }

    private SavingsGoal requireEditable(UUID userId, UUID goalId) {
        SavingsGoal g = goals.findActive(goalId).orElseThrow(ApiException::notFound);
        boolean allowed = g.scope() == PlanScope.PERSONAL ? userId.equals(g.getOwnerUserId())
                : g.getHouseholdId().equals(households.householdIdOrNull(userId));
        if (!allowed) {
            throw ApiException.notFound();
        }
        return g;
    }

    private List<GoalResponse> toResponses(UUID viewerId, List<SavingsGoal> list, LocalDate today) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<SavingsContribution>> byGoal = contributions
                .findByGoalIdInOrderByContributedOnDescCreatedAtDesc(list.stream().map(SavingsGoal::getId).toList())
                .stream().collect(Collectors.groupingBy(SavingsContribution::getGoalId));
        Map<UUID, String> names = new HashMap<>();
        userRepository.findAllById(byGoal.values().stream().flatMap(List::stream).map(SavingsContribution::getUserId)
                .filter(Objects::nonNull).collect(Collectors.toSet()))
                .forEach(u -> names.put(u.getId(), u.isActive() ? u.getDisplayName() : "Former member"));
        YearMonth ym = YearMonth.from(today);
        return list.stream().map(g -> {
            List<SavingsContribution> cs = byGoal.getOrDefault(g.getId(), List.of());
            BigDecimal saved = cs.stream().map(SavingsContribution::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal thisMonth = cs.stream().filter(c -> YearMonth.from(c.getContributedOn()).equals(ym))
                    .map(SavingsContribution::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal remaining = g.getTargetAmount().subtract(saved).max(BigDecimal.ZERO);
            int percent = saved.signum() <= 0 ? 0 : Math.min(100, saved.multiply(BigDecimal.valueOf(100))
                    .divide(g.getTargetAmount(), 0, RoundingMode.FLOOR).intValue());
            String suggested = null;
            if (g.getTargetDate() != null && remaining.signum() > 0) {
                long months = Math.max(1, ChronoUnit.MONTHS.between(ym, YearMonth.from(g.getTargetDate())) + 1);
                suggested = MoneyMath.format(remaining.divide(BigDecimal.valueOf(months), 2, RoundingMode.UP));
            }
            List<ContributionResponse> recent = cs.stream().limit(RECENT_CONTRIBUTIONS)
                    .map(c -> new ContributionResponse(c.getId(), MoneyMath.format(c.getAmount()), c.getContributedOn(),
                            c.getNote(), c.getUserId(), names.getOrDefault(c.getUserId(), "Former member"),
                            viewerId.equals(c.getUserId())))
                    .toList();
            return new GoalResponse(g.getId(), g.scope(), g.getName(), MoneyMath.format(g.getTargetAmount()),
                    g.getCurrency(), g.getTargetDate(), MoneyMath.format(g.getPlannedMonthlyContribution()),
                    MoneyMath.format(saved), MoneyMath.format(remaining), percent, remaining.signum() == 0,
                    MoneyMath.format(thisMonth), suggested, recent, true);
        }).toList();
    }
}
