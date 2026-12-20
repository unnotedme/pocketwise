package com.pocketwise.bill.dto;

import com.pocketwise.bill.entity.BillPayment;
import com.pocketwise.common.money.MoneyMath;
import java.time.LocalDate;
import java.util.UUID;

public record BillPaymentResponse(UUID id, String amount, LocalDate paidOn, UUID transactionId) {
    public static BillPaymentResponse from(BillPayment p) {
        return new BillPaymentResponse(p.getId(), MoneyMath.format(p.getAmount()), p.getPaidOn(), p.getTransactionId());
    }
}
