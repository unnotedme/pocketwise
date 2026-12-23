package com.pocketwise.household.settleup;

import com.pocketwise.common.money.MoneyAmount;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class SettleUpDtos {

    private SettleUpDtos() {}

    /** {@code net}: positive means the household owes this person; negative means they owe. */
    public record MemberBalance(UUID userId, String name, boolean currentMember, String paid, String share,
            String settledOut, String settledIn, String net) {}

    public record SuggestedPayment(UUID fromUserId, String fromName, UUID toUserId, String toName, String amount) {}

    public record SettlementResponse(UUID id, UUID fromUserId, String fromName, UUID toUserId, String toName,
            String amount, String currency, LocalDate settledOn, String note, UUID recordedByUserId, boolean canDelete) {}

    public record SettleUpResponse(String currency, int sharedTransactionCount, List<MemberBalance> members,
            List<SuggestedPayment> suggested, List<SettlementResponse> recentSettlements) {}

    public record SettlementRequest(
            @NotNull UUID fromUserId,
            @NotNull UUID toUserId,
            @NotNull @MoneyAmount String amount,
            LocalDate settledOn,
            @Size(max = 200) String note) {}
}
