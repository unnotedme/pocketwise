package com.pocketwise.goal.dto;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.common.ownership.PlanScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class GoalDtos {

    private GoalDtos() {}

    /** {@code scope} applies on create only (PERSONAL by default). */
    public record GoalRequest(PlanScope scope, @NotBlank @Size(max = 80) String name,
            @NotNull @MoneyAmount String targetAmount, LocalDate targetDate,
            @MoneyAmount String plannedMonthlyContribution) {}

    /** Positive adds to the goal; negative records a withdrawal. Date defaults to today. */
    public record ContributionRequest(@NotNull @MoneyAmount(positive = false) String amount, LocalDate contributedOn,
            @Size(max = 200) String note) {}

    public record ContributionResponse(UUID id, String amount, LocalDate contributedOn, String note, UUID userId,
            String userName, boolean mine) {}

    /**
     * {@code savedAmount}: sum of contributions. {@code suggestedMonthly}: what would reach the target by
     * {@code targetDate} from this month on (null without a date or once reached). {@code contributedThisMonth}
     * counts everyone's contributions.
     */
    public record GoalResponse(UUID id, PlanScope scope, String name, String targetAmount, String currency,
            LocalDate targetDate, String plannedMonthlyContribution, String savedAmount, String remainingAmount,
            int percentComplete, boolean reached, String contributedThisMonth, String suggestedMonthly,
            List<ContributionResponse> recentContributions, boolean editable) {}
}
