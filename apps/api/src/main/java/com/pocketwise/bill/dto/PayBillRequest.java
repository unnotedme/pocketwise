package com.pocketwise.bill.dto;

import com.pocketwise.common.money.MoneyAmount;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Records a payment. Defaults: the remaining amount, today, the bill's pay-from account, and a
 * matching expense transaction (set {@code recordTransaction=false} if it's already entered).
 */
public record PayBillRequest(@MoneyAmount String amount, LocalDate paidOn, UUID accountId, Boolean recordTransaction) {}
