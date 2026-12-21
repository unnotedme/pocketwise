package com.pocketwise.bill.service;

import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.account.service.AccountService;
import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.bill.dto.BillPaymentResponse;
import com.pocketwise.bill.dto.BillRequest;
import com.pocketwise.bill.dto.BillResponse;
import com.pocketwise.bill.dto.PayBillRequest;
import com.pocketwise.bill.entity.Bill;
import com.pocketwise.bill.entity.BillOccurrence;
import com.pocketwise.bill.entity.BillOccurrenceStatus;
import com.pocketwise.bill.entity.BillPayment;
import com.pocketwise.bill.entity.BillStatus;
import com.pocketwise.bill.repository.BillOccurrenceRepository;
import com.pocketwise.bill.repository.BillPaymentRepository;
import com.pocketwise.bill.repository.BillRepository;
import com.pocketwise.category.entity.Category;
import com.pocketwise.category.entity.CategoryKind;
import com.pocketwise.category.service.CategoryService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.Ownership;
import com.pocketwise.household.service.HouseholdAccess;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.recurrence.Recurrence;
import com.pocketwise.recurrence.RecurrenceRule;
import com.pocketwise.transaction.entity.Transaction;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.service.TransactionDeletedEvent;
import com.pocketwise.transaction.service.TransactionService;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillService {

    private final BillRepository bills;
    private final BillOccurrenceRepository occurrences;
    private final BillPaymentRepository payments;
    private final AccountService accounts;
    private final CategoryService categories;
    private final TransactionService transactions;
    private final UserService users;
    private final UserDates dates;
    private final JdbcTemplate jdbc;
    private final HouseholdAccess households;
    private final Clock clock;

    public BillService(BillRepository bills, BillOccurrenceRepository occurrences, BillPaymentRepository payments,
            AccountService accounts, CategoryService categories, TransactionService transactions, UserService users,
            UserDates dates, JdbcTemplate jdbc, HouseholdAccess households, Clock clock) {
        this.bills = bills;
        this.occurrences = occurrences;
        this.payments = payments;
        this.accounts = accounts;
        this.categories = categories;
        this.transactions = transactions;
        this.users = users;
        this.dates = dates;
        this.jdbc = jdbc;
        this.households = households;
        this.clock = clock;
    }

    // ---- Bills ----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<BillResponse> list(UUID userId) {
        return list(userId, false);
    }

    /** {@code household}: every member's shared bills instead of your own. */
    @Transactional(readOnly = true)
    public List<BillResponse> list(UUID userId, boolean household) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        List<Bill> list;
        if (household) {
            UUID householdId = households.householdIdOrNull(userId);
            list = householdId == null ? List.of() : bills.findSharedInHousehold(householdId);
        } else {
            list = bills.findAllForOwner(userId);
        }
        return list.stream().map(b -> BillResponse.from(b, nextDue(b, today), userId)).toList();
    }

    @Transactional
    public BillResponse create(UUID userId, BillRequest request) {
        User user = users.requireActive(userId);
        Bill bill = new Bill(userId);
        applyValidated(user, bill, request);
        bills.save(bill);
        return BillResponse.from(bill, nextDue(bill, dates.today(user.getTimezone())));
    }

    @Transactional
    public BillResponse update(UUID userId, UUID billId, BillRequest request) {
        User user = users.requireActive(userId);
        Bill bill = bills.findActive(billId, userId).orElseThrow(ApiException::notFound);
        RecurrenceRule before = bill.rule();
        BigDecimal amountBefore = bill.getAmount();
        String currencyBefore = bill.getCurrency();
        applyValidated(user, bill, request);
        LocalDate today = dates.today(user.getTimezone());
        if (!before.equals(bill.rule()) || amountBefore.compareTo(bill.getAmount()) != 0
                || !currencyBefore.equals(bill.getCurrency())) {
            bills.flush();
            occurrences.deleteOpenFrom(billId, today);
        }
        return BillResponse.from(bill, nextDue(bill, today));
    }

    /** Stops future due dates; history and anything already overdue stay visible. */
    @Transactional
    public BillResponse setActive(UUID userId, UUID billId, boolean active) {
        User user = users.requireActive(userId);
        Bill bill = bills.findActive(billId, userId).orElseThrow(ApiException::notFound);
        LocalDate today = dates.today(user.getTimezone());
        bill.setStatus(active ? BillStatus.ACTIVE : BillStatus.CANCELLED);
        if (!active) {
            bills.flush();
            occurrences.deleteOpenFrom(billId, today);
        }
        return BillResponse.from(bill, nextDue(bill, today));
    }

    @Transactional
    public void delete(UUID userId, UUID billId) {
        Bill bill = bills.findActive(billId, userId).orElseThrow(ApiException::notFound);
        bill.softDelete(clock.instant());
        bills.flush();
        // Occurrences with payments stay as history.
        occurrences.deleteOpenFrom(billId, RecurrenceRule.EARLIEST_START);
    }

    private void applyValidated(User user, Bill bill, BillRequest r) {
        UUID userId = user.getId();
        RecurrenceRule rule = r.schedule().toRule();
        FinancialAccount account = null;
        if (r.accountId() != null) {
            account = Objects.equals(r.accountId(), bill.getAccountId())
                    ? accounts.requireOwned(userId, r.accountId())
                    : accounts.requireAssignable(userId, r.accountId());
        }
        String currency = r.currency() != null ? r.currency()
                : account != null ? account.getCurrency() : user.getDefaultCurrency();
        if (!Currencies.isSupported(currency)) {
            throw ApiException.validation("Unsupported currency");
        }
        if (account != null && !account.getCurrency().equals(currency)) {
            throw ApiException.validation("Currency must match the pay-from account's currency (" + account.getCurrency() + ")");
        }
        if (r.categoryId() != null && !r.categoryId().equals(bill.getCategoryId())) {
            Category c = categories.requireAssignable(userId, r.categoryId());
            if (c.getKind() != CategoryKind.EXPENSE) {
                throw ApiException.validation("Choose an expense category");
            }
        }
        Ownership ownership = r.ownership() != null ? r.ownership() : bill.getOwnership();
        UUID householdId = households.householdForSharing(userId, ownership);
        UUID responsible = null;
        if (ownership == Ownership.SHARED && r.responsibleUserId() != null && !r.responsibleUserId().equals(userId)) {
            if (!households.memberIds(householdId).contains(r.responsibleUserId())) {
                throw ApiException.validation("The person responsible must be a member of your household");
            }
            responsible = r.responsibleUserId();
        } else if (r.ownership() == null && r.responsibleUserId() == null && ownership == Ownership.SHARED) {
            responsible = bill.getResponsibleUserId();
        }
        bill.apply(r.name(), MoneyMath.parse(r.amount().strip()), currency, r.categoryId(), r.accountId(), rule,
                Boolean.TRUE.equals(r.autopay()), r.reminderDaysBefore() == null ? 3 : r.reminderDaysBefore(), r.notes());
        bill.share(ownership, householdId);
        bill.assignResponsible(responsible);
    }

    private LocalDate nextDue(Bill b, LocalDate today) {
        if (b.getStatus() != BillStatus.ACTIVE) {
            return null;
        }
        Set<LocalDate> settled = new HashSet<>(b.isNew() ? List.of() : occurrences.settledDatesFrom(b.getId(), today));
        return Recurrence.between(b.rule(), today, today.plusDays(UserDates.MAX_RANGE_DAYS)).stream()
                .filter(d -> !settled.contains(d)).findFirst().orElse(null);
    }

    // ---- Occurrences ----------------------------------------------------------------------------

    /** Idempotent: unique (bill, due date) + ON CONFLICT DO NOTHING. */
    @Transactional
    public void ensureOccurrences(UUID userId, LocalDate from, LocalDate to) {
        List<Object[]> rows = new ArrayList<>();
        for (Bill b : bills.findGeneratingVisible(userId, households.householdIdOrNull(userId))) {
            for (LocalDate d : Recurrence.between(b.rule(), from, to)) {
                rows.add(new Object[] {UUID.randomUUID(), b.getId(), b.getOwnerUserId(), d, b.getAmount(), b.getCurrency()});
            }
        }
        if (!rows.isEmpty()) {
            jdbc.batchUpdate("""
                    INSERT INTO bill_occurrences (id, bill_id, owner_user_id, due_date, amount, currency, status)
                    VALUES (?, ?, ?, ?, ?, ?, 'UPCOMING')
                    ON CONFLICT (bill_id, due_date) DO NOTHING
                    """, rows);
        }
    }

    @Transactional
    public List<BillOccurrenceResponse> occurrences(UUID userId, LocalDate from, LocalDate to) {
        return occurrences(userId, from, to, false);
    }

    /**
     * Default ("mine"): bills you own plus shared bills you're responsible for. {@code household}: every
     * due date of the household's shared bills.
     */
    @Transactional
    public List<BillOccurrenceResponse> occurrences(UUID userId, LocalDate from, LocalDate to, boolean household) {
        UserDates.requireRange(from, to, UserDates.MAX_RANGE_DAYS);
        User user = users.requireActive(userId);
        ensureOccurrences(userId, from, to);
        LocalDate today = dates.today(user.getTimezone());
        UUID householdId = households.householdIdOrNull(userId);
        if (household) {
            return householdId == null ? List.of()
                    : toResponses(occurrences.findHouseholdInRange(householdId, from, to), today, userId);
        }
        return toResponses(occurrences.findMineInRange(userId, householdId, from, to), today, userId);
    }

    @Transactional(readOnly = true)
    public List<BillOccurrenceResponse> occurrencesGenerated(UUID userId, LocalDate from, LocalDate to, LocalDate today) {
        return toResponses(occurrences.findMineInRange(userId, households.householdIdOrNull(userId), from, to), today,
                userId);
    }

    @Transactional(readOnly = true)
    public List<BillOccurrenceResponse> householdOccurrencesGenerated(UUID userId, UUID householdId, LocalDate from,
            LocalDate to, LocalDate today) {
        return toResponses(occurrences.findHouseholdInRange(householdId, from, to), today, userId);
    }

    @Transactional
    public BillOccurrenceResponse pay(UUID userId, UUID occurrenceId, PayBillRequest r) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        BillOccurrence o = requireVisibleOccurrence(userId, occurrenceId);
        if (o.getStatus() != BillOccurrenceStatus.UPCOMING) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, o.getStatus() == BillOccurrenceStatus.PAID
                    ? "This bill is already paid" : "This bill was skipped. Unskip it before recording a payment.");
        }
        Bill bill = billOf(o);
        BigDecimal remaining = o.getAmount().subtract(payments.totalPaid(o.getId()));
        BigDecimal amount = r.amount() == null ? remaining : MoneyMath.parse(r.amount().strip());
        LocalDate paidOn = r.paidOn() == null ? today : r.paidOn();
        if (paidOn.isAfter(today)) {
            throw ApiException.validation("Payment date can't be in the future");
        }
        UUID transactionId = null;
        if (r.recordTransaction() == null || r.recordTransaction()) {
            // The bill's pay-from account is the owner's; another member pays from their own (or none).
            UUID accountId = r.accountId() != null ? r.accountId()
                    : bill.getOwnerUserId().equals(userId) ? bill.getAccountId() : null;
            Transaction t = transactions.recordFromSchedule(userId, bill.getName(), amount, o.getCurrency(),
                    TransactionDirection.DEBIT, paidOn, accountId, bill.getCategoryId(), bill.getOwnership());
            transactionId = t.getId();
        }
        payments.save(new BillPayment(o.getId(), userId, amount, paidOn, transactionId));
        payments.flush();
        o.applyPaidTotal(payments.totalPaid(o.getId()));
        return single(o, today, userId);
    }

    /** Undo a payment (the person who recorded it); a transaction recorded with it is removed too. */
    @Transactional
    public BillOccurrenceResponse deletePayment(UUID userId, UUID paymentId) {
        User user = users.requireActive(userId);
        BillPayment p = payments.findByIdAndOwnerUserId(paymentId, userId).orElseThrow(ApiException::notFound);
        if (p.getTransactionId() != null) {
            transactions.deleteFromSchedule(userId, p.getTransactionId());
        }
        BillOccurrence o = occurrences.findById(p.getBillOccurrenceId()).orElseThrow(ApiException::notFound);
        payments.delete(p);
        payments.flush();
        o.applyPaidTotal(payments.totalPaid(o.getId()));
        return single(o, dates.today(user.getTimezone()), userId);
    }

    @Transactional
    public BillOccurrenceResponse changeAmount(UUID userId, UUID occurrenceId, String amount) {
        User user = users.requireActive(userId);
        BillOccurrence o = requireOccurrence(userId, occurrenceId);
        if (o.getStatus() == BillOccurrenceStatus.PAID) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "Undo the payment before changing a paid bill's amount");
        }
        o.changeAmount(MoneyMath.parse(amount.strip()));
        o.applyPaidTotal(payments.totalPaid(o.getId()));
        return single(o, dates.today(user.getTimezone()));
    }

    @Transactional
    public BillOccurrenceResponse skip(UUID userId, UUID occurrenceId, boolean skip) {
        User user = users.requireActive(userId);
        BillOccurrence o = requireOccurrence(userId, occurrenceId);
        if (skip) {
            if (o.getStatus() == BillOccurrenceStatus.PAID || payments.existsByBillOccurrenceId(o.getId())) {
                throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "Undo payments before skipping this bill");
            }
            o.skip();
        } else if (o.getStatus() == BillOccurrenceStatus.SKIPPED) {
            o.unskip();
        }
        return single(o, dates.today(user.getTimezone()));
    }

    @EventListener
    public void onTransactionDeleted(TransactionDeletedEvent event) {
        payments.findByTransactionIdAndOwnerUserId(event.transactionId(), event.userId()).ifPresent(p -> {
            UUID occurrenceId = p.getBillOccurrenceId();
            payments.delete(p);
            payments.flush();
            occurrences.findById(occurrenceId).ifPresent(o -> o.applyPaidTotal(payments.totalPaid(occurrenceId)));
        });
    }

    /** Owner only (changing amounts, skipping). A member who can see it gets 403. */
    private BillOccurrence requireOccurrence(UUID userId, UUID id) {
        return occurrences.findByIdAndOwnerUserId(id, userId).orElseThrow(() -> {
            boolean visible = occurrences.findById(id).filter(o -> canView(userId, o)).isPresent();
            return visible ? new ApiException(ErrorCode.FORBIDDEN, "Only the person who added this bill can change it")
                    : ApiException.notFound();
        });
    }

    private BillOccurrence requireVisibleOccurrence(UUID userId, UUID id) {
        return occurrences.findById(id).filter(o -> canView(userId, o)).orElseThrow(ApiException::notFound);
    }

    private boolean canView(UUID userId, BillOccurrence o) {
        if (o.getOwnerUserId().equals(userId)) {
            return true;
        }
        Bill b = billOf(o);
        return b.getDeletedAt() == null && b.getOwnership() == Ownership.SHARED
                && HouseholdAccess.canView(userId, households.householdIdOrNull(userId), b.getOwnerUserId(),
                        b.getHouseholdId());
    }

    private Bill billOf(BillOccurrence o) {
        return bills.findAllByIdIncludingDeleted(List.of(o.getBillId())).getFirst();
    }

    private BillOccurrenceResponse single(BillOccurrence o, LocalDate today) {
        return single(o, today, o.getOwnerUserId());
    }

    private BillOccurrenceResponse single(BillOccurrence o, LocalDate today, UUID viewerId) {
        return toResponses(List.of(o), today, viewerId).getFirst();
    }

    private List<BillOccurrenceResponse> toResponses(List<BillOccurrence> list, LocalDate today, UUID viewerId) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, Bill> billById = billsById(list);
        Map<UUID, List<BillPayment>> paymentsByOcc = payments.findByBillOccurrenceIdInOrderByPaidOnAscCreatedAtAsc(
                list.stream().map(BillOccurrence::getId).toList())
                .stream().collect(Collectors.groupingBy(BillPayment::getBillOccurrenceId));
        return list.stream().map(o -> {
            List<BillPayment> ps = paymentsByOcc.getOrDefault(o.getId(), List.of());
            BigDecimal paid = ps.stream().map(BillPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            return BillOccurrenceResponse.from(o, billById.get(o.getBillId()),
                    ps.stream().map(BillPaymentResponse::from).toList(), paid, today, viewerId);
        }).toList();
    }

    private Map<UUID, Bill> billsById(Collection<BillOccurrence> list) {
        Set<UUID> ids = list.stream().map(BillOccurrence::getBillId).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of()
                : bills.findAllByIdIncludingDeleted(ids).stream().collect(Collectors.toMap(Bill::getId, Function.identity()));
    }
}
