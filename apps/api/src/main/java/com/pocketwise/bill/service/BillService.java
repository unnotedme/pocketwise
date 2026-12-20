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
    private final Clock clock;

    public BillService(BillRepository bills, BillOccurrenceRepository occurrences, BillPaymentRepository payments,
            AccountService accounts, CategoryService categories, TransactionService transactions, UserService users,
            UserDates dates, JdbcTemplate jdbc, Clock clock) {
        this.bills = bills;
        this.occurrences = occurrences;
        this.payments = payments;
        this.accounts = accounts;
        this.categories = categories;
        this.transactions = transactions;
        this.users = users;
        this.dates = dates;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ---- Bills ----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<BillResponse> list(UUID userId) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        return bills.findAllForOwner(userId).stream().map(b -> BillResponse.from(b, nextDue(b, today))).toList();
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
        bill.apply(r.name(), MoneyMath.parse(r.amount().strip()), currency, r.categoryId(), r.accountId(), rule,
                Boolean.TRUE.equals(r.autopay()), r.reminderDaysBefore() == null ? 3 : r.reminderDaysBefore(), r.notes());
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
        for (Bill b : bills.findGenerating(userId)) {
            for (LocalDate d : Recurrence.between(b.rule(), from, to)) {
                rows.add(new Object[] {UUID.randomUUID(), b.getId(), userId, d, b.getAmount(), b.getCurrency()});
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
        UserDates.requireRange(from, to, UserDates.MAX_RANGE_DAYS);
        User user = users.requireActive(userId);
        ensureOccurrences(userId, from, to);
        return toResponses(occurrences.findInRange(userId, from, to), dates.today(user.getTimezone()));
    }

    @Transactional(readOnly = true)
    public List<BillOccurrenceResponse> occurrencesGenerated(UUID userId, LocalDate from, LocalDate to, LocalDate today) {
        return toResponses(occurrences.findInRange(userId, from, to), today);
    }

    @Transactional
    public BillOccurrenceResponse pay(UUID userId, UUID occurrenceId, PayBillRequest r) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        BillOccurrence o = requireOccurrence(userId, occurrenceId);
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
            UUID accountId = r.accountId() != null ? r.accountId() : bill.getAccountId();
            Transaction t = transactions.recordFromSchedule(userId, bill.getName(), amount, o.getCurrency(),
                    TransactionDirection.DEBIT, paidOn, accountId, bill.getCategoryId());
            transactionId = t.getId();
        }
        payments.save(new BillPayment(o.getId(), userId, amount, paidOn, transactionId));
        payments.flush();
        o.applyPaidTotal(payments.totalPaid(o.getId()));
        return single(o, today);
    }

    /** Undo a payment; a transaction recorded with it is removed too. */
    @Transactional
    public BillOccurrenceResponse deletePayment(UUID userId, UUID paymentId) {
        User user = users.requireActive(userId);
        BillPayment p = payments.findByIdAndOwnerUserId(paymentId, userId).orElseThrow(ApiException::notFound);
        if (p.getTransactionId() != null) {
            transactions.deleteFromSchedule(userId, p.getTransactionId());
        }
        BillOccurrence o = requireOccurrence(userId, p.getBillOccurrenceId());
        payments.delete(p);
        payments.flush();
        o.applyPaidTotal(payments.totalPaid(o.getId()));
        return single(o, dates.today(user.getTimezone()));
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

    private BillOccurrence requireOccurrence(UUID userId, UUID id) {
        return occurrences.findByIdAndOwnerUserId(id, userId).orElseThrow(ApiException::notFound);
    }

    private Bill billOf(BillOccurrence o) {
        return bills.findAllByIdIncludingDeleted(List.of(o.getBillId())).getFirst();
    }

    private BillOccurrenceResponse single(BillOccurrence o, LocalDate today) {
        return toResponses(List.of(o), today).getFirst();
    }

    private List<BillOccurrenceResponse> toResponses(List<BillOccurrence> list, LocalDate today) {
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
                    ps.stream().map(BillPaymentResponse::from).toList(), paid, today);
        }).toList();
    }

    private Map<UUID, Bill> billsById(Collection<BillOccurrence> list) {
        Set<UUID> ids = list.stream().map(BillOccurrence::getBillId).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of()
                : bills.findAllByIdIncludingDeleted(ids).stream().collect(Collectors.toMap(Bill::getId, Function.identity()));
    }
}
