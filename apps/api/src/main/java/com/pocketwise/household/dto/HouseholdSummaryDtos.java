package com.pocketwise.household.dto;

import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.budget.dto.BudgetDtos.BudgetResponse;
import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.goal.dto.GoalDtos.GoalResponse;
import com.pocketwise.household.entity.HouseholdRole;
import com.pocketwise.income.entity.AmountBasis;
import com.pocketwise.transaction.dto.TransactionResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class HouseholdSummaryDtos {

    private HouseholdSummaryDtos() {}

    /**
     * One member's household figures for the month. {@code sharedIncomeMonthly} is null when they haven't
     * shared any income (their private income is never read).
     */
    public record MemberSummary(UUID userId, String displayName, HouseholdRole role, boolean me, String sharedSpent,
            String sharedIncomeMonthly, String billsResponsibleMonthly) {}

    /**
     * The combined household view, in the household's currency. Only SHARED records and household plans
     * appear here. {@code sharedBillsMonthly} is the average monthly cost of active shared bills (weekly × 52
     * ÷ 12 and so on), the default amount for the contribution calculator.
     */
    public record HouseholdSummaryResponse(UUID householdId, String name, String currency, LocalDate today,
            LocalDate monthStart, LocalDate monthEnd, String sharedSpent, String sharedBillsMonthly,
            String billsThisMonth, String billsPaidThisMonth, List<MemberSummary> members,
            List<BillOccurrenceResponse> upcomingBills, List<BudgetResponse> budgets, List<GoalResponse> goals,
            List<TransactionResponse> recentShared, boolean otherCurrenciesExcluded) {}

    public enum SplitMethod {
        /** Same amount each. */
        EQUAL,
        /** In proportion to each member's shared monthly income ({@code basis}, NET by default). */
        INCOME,
        /** Percentages you choose (must add up to 100). */
        PERCENT,
        /** Fixed amounts you choose; the total is their sum. */
        FIXED
    }

    /** {@code value}: a percentage (PERCENT) or an amount (FIXED). */
    public record MemberShare(@NotNull UUID userId, @NotNull @MoneyAmount(positive = false) String value) {}

    /**
     * {@code total}: what to split each month; defaults to the monthly cost of shared bills. Ignored for
     * FIXED. {@code shares}: one per member, required for PERCENT and FIXED.
     */
    public record ContributionRequest(@NotNull SplitMethod method, @MoneyAmount(positive = false) String total,
            AmountBasis basis, @Valid @Size(max = 8) List<MemberShare> shares) {}

    public record MemberContribution(UUID userId, String displayName, String amount, String percent, String basisAmount,
            String explanation) {}

    /** Suggested monthly contributions; {@code steps} spells out the arithmetic. Nothing is saved. */
    public record ContributionResponse(SplitMethod method, String total, String currency, String totalSource,
            AmountBasis basis, List<MemberContribution> members, List<String> steps, List<String> notes) {}
}
