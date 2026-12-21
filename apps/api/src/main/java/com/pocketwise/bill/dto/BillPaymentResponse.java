package com.pocketwise.bill.dto;

import com.pocketwise.bill.entity.BillPayment;
import com.pocketwise.common.money.MoneyMath;
import java.time.LocalDate;
import java.util.UUID;

/** {@code paidByUserId}: who recorded the payment (any member may pay a shared bill). */
public record BillPaymentResponse(UUID id, String amount, LocalDate paidOn, UUID transactionId, UUID paidByUserId) {
    public static BillPaymentResponse from(BillPayment p) {
        return new BillPaymentResponse(p.getId(), MoneyMath.format(p.getAmount()), p.getPaidOn(), p.getTransactionId(),
                p.getOwnerUserId());
    }
}
