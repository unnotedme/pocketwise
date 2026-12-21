package com.pocketwise.bill.dto;

import com.pocketwise.bill.entity.Bill;
import com.pocketwise.bill.entity.BillOccurrence;
import com.pocketwise.bill.entity.EffectiveBillStatus;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.Ownership;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * {@code editable}: the viewer owns the bill (may change the amount or skip). Any member who can see
 * a shared bill may record a payment. {@code accountId} is only given to the bill's owner.
 */
public record BillOccurrenceResponse(UUID id, UUID billId, String billName, LocalDate dueDate, String amount,
        String paidAmount, String remainingAmount, String currency, EffectiveBillStatus status, boolean autopay,
        UUID categoryId, UUID accountId, List<BillPaymentResponse> payments, Ownership ownership,
        UUID ownerUserId, UUID responsibleUserId, boolean editable) {

    public static BillOccurrenceResponse from(BillOccurrence o, Bill bill, List<BillPaymentResponse> payments,
            BigDecimal paid, LocalDate today) {
        return from(o, bill, payments, paid, today, bill == null ? null : bill.getOwnerUserId());
    }

    public static BillOccurrenceResponse from(BillOccurrence o, Bill bill, List<BillPaymentResponse> payments,
            BigDecimal paid, LocalDate today, UUID viewerId) {
        BigDecimal remaining = o.getAmount().subtract(paid).max(BigDecimal.ZERO);
        boolean mine = o.getOwnerUserId().equals(viewerId);
        return new BillOccurrenceResponse(o.getId(), o.getBillId(), bill == null ? "Bill" : bill.getName(), o.getDueDate(),
                MoneyMath.format(o.getAmount()), MoneyMath.format(paid), MoneyMath.format(remaining), o.getCurrency(),
                EffectiveBillStatus.of(o.getStatus(), o.getDueDate(), today), bill != null && bill.isAutopay(),
                bill == null ? null : bill.getCategoryId(), bill == null || !mine ? null : bill.getAccountId(), payments,
                bill == null ? Ownership.PRIVATE : bill.getOwnership(), o.getOwnerUserId(),
                bill == null ? o.getOwnerUserId() : bill.effectiveResponsible(), mine);
    }
}
