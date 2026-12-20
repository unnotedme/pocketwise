package com.pocketwise.bill.dto;

import com.pocketwise.bill.entity.Bill;
import com.pocketwise.bill.entity.BillStatus;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.recurrence.RecurrenceDto;
import java.time.LocalDate;
import java.util.UUID;

/** {@code nextDueDate}: the next due date that isn't paid or skipped (null when none or cancelled). */
public record BillResponse(UUID id, String name, String amount, String currency, UUID categoryId, UUID accountId,
        RecurrenceDto schedule, boolean autopay, int reminderDaysBefore, BillStatus status, String notes,
        LocalDate nextDueDate) {

    public static BillResponse from(Bill b, LocalDate nextDue) {
        return new BillResponse(b.getId(), b.getName(), MoneyMath.format(b.getAmount()), b.getCurrency(),
                b.getCategoryId(), b.getAccountId(), RecurrenceDto.from(b.rule()), b.isAutopay(),
                b.getReminderDaysBefore(), b.getStatus(), b.getNotes(), nextDue);
    }
}
