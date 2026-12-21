package com.pocketwise.budget.dto;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.common.ownership.PlanScope;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

public final class BudgetDtos {

    private BudgetDtos() {}

    /**
     * {@code scope} applies on create only (PERSONAL by default). No {@code categoryId} means an overall
     * monthly budget. Household budgets use the default categories every member shares.
     */
    public record BudgetRequest(PlanScope scope, UUID categoryId, @NotNull @MoneyAmount String amount,
            @Min(1) @Max(100) Integer warnAtPercent) {}

    /** ON_TRACK, NEARING (at or past the warning level) or OVER the limit. Never a judgment, just where it stands. */
    public enum BudgetState {
        ON_TRACK,
        NEARING,
        OVER
    }

    /**
     * Progress for {@code monthStart}…{@code monthEnd}. Spending counts debits minus refunds in the
     * budget's currency: for a personal budget, everything you entered; for a household budget, every
     * member's shared transactions. {@code percentUsed} is rounded down.
     */
    public record BudgetResponse(UUID id, PlanScope scope, UUID categoryId, String categoryName, String amount,
            String currency, int warnAtPercent, LocalDate monthStart, LocalDate monthEnd, String spent,
            String remaining, int percentUsed, BudgetState state, String summary, boolean editable) {}
}
