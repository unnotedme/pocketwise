package com.pocketwise.bill.dto;

import com.pocketwise.bill.entity.Bill;
import com.pocketwise.bill.entity.BillOccurrence;
import com.pocketwise.bill.entity.EffectiveBillStatus;
import com.pocketwise.common.money.MoneyMath;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record BillOccurrenceResponse(UUID id, UUID billId, String billName, LocalDate dueDate, String amount,
        String paidAmount, String remainingAmount, String currency, EffectiveBillStatus status, boolean autopay,
        UUID categoryId, UUID accountId, List<BillPaymentResponse> payments) {

    public static BillOccurrenceResponse from(BillOccurrence o, Bill bill, List<BillPaymentResponse> payments,
            java.math.BigDecimal paid, LocalDate today) {
        java.math.BigDecimal remaining = o.getAmount().subtract(paid).max(java.math.BigDecimal.ZERO);
        return new BillOccurrenceResponse(o.getId(), o.getBillId(), bill == null ? "Bill" : bill.getName(), o.getDueDate(),
                MoneyMath.format(o.getAmount()), MoneyMath.format(paid), MoneyMath.format(remaining), o.getCurrency(),
                EffectiveBillStatus.of(o.getStatus(), o.getDueDate(), today), bill != null && bill.isAutopay(),
                bill == null ? null : bill.getCategoryId(), bill == null ? null : bill.getAccountId(), payments);
    }
}
