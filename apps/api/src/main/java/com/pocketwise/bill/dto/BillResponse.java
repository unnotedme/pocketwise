package com.pocketwise.bill.dto;

import com.pocketwise.bill.entity.Bill;
import com.pocketwise.bill.entity.BillStatus;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.Ownership;
import com.pocketwise.recurrence.RecurrenceDto;
import java.time.LocalDate;
import java.util.UUID;

/**
 * {@code nextDueDate}: the next due date that isn't paid or skipped (null when none or cancelled).
 * {@code responsibleUserId}: who is expected to pay (the owner unless a member is assigned).
 * {@code editable} is false for another member's shared bill; its account is then left out.
 */
public record BillResponse(UUID id, String name, String amount, String currency, UUID categoryId, UUID accountId,
        RecurrenceDto schedule, boolean autopay, int reminderDaysBefore, BillStatus status, String notes,
        LocalDate nextDueDate, Ownership ownership, UUID ownerUserId, UUID responsibleUserId, boolean editable) {

    public static BillResponse from(Bill b, LocalDate nextDue) {
        return from(b, nextDue, b.getOwnerUserId());
    }

    public static BillResponse from(Bill b, LocalDate nextDue, UUID viewerId) {
        boolean mine = b.getOwnerUserId().equals(viewerId);
        return new BillResponse(b.getId(), b.getName(), MoneyMath.format(b.getAmount()), b.getCurrency(),
                b.getCategoryId(), mine ? b.getAccountId() : null, RecurrenceDto.from(b.rule()), b.isAutopay(),
                b.getReminderDaysBefore(), b.getStatus(), b.getNotes(), nextDue, b.getOwnership(),
                b.getOwnerUserId(), b.effectiveResponsible(), mine);
    }
}
