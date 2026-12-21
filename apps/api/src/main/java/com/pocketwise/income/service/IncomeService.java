package com.pocketwise.income.service;

import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.account.service.AccountService;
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
import com.pocketwise.income.dto.IncomeOccurrenceResponse;
import com.pocketwise.income.dto.IncomeSourceRequest;
import com.pocketwise.income.dto.IncomeSourceResponse;
import com.pocketwise.income.dto.ReceiveIncomeRequest;
import com.pocketwise.income.entity.AmountBasis;
import com.pocketwise.income.entity.IncomeOccurrence;
import com.pocketwise.income.entity.IncomeOccurrenceStatus;
import com.pocketwise.income.entity.IncomeSource;
import com.pocketwise.income.repository.IncomeOccurrenceRepository;
import com.pocketwise.income.repository.IncomeSourceRepository;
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
public class IncomeService {

    private final HouseholdAccess households;

    private final IncomeSourceRepository sources;
    private final IncomeOccurrenceRepository occurrences;
    private final AccountService accounts;
    private final CategoryService categories;
    private final TransactionService transactions;
    private final UserService users;
    private final UserDates dates;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public IncomeService(IncomeSourceRepository sources, IncomeOccurrenceRepository occurrences,
            AccountService accounts, CategoryService categories, TransactionService transactions, UserService users,
            UserDates dates, JdbcTemplate jdbc, Clock clock, HouseholdAccess households) {
        this.households = households;
        this.sources = sources;
        this.occurrences = occurrences;
        this.accounts = accounts;
        this.categories = categories;
        this.transactions = transactions;
        this.users = users;
        this.dates = dates;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ---- Sources --------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<IncomeSourceResponse> list(UUID userId) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        return sources.findAllForOwner(userId).stream()
                .map(s -> IncomeSourceResponse.from(s, nextExpected(s, today)))
                .toList();
    }

    @Transactional
    public IncomeSourceResponse create(UUID userId, IncomeSourceRequest request) {
        User user = users.requireActive(userId);
        IncomeSource source = new IncomeSource(userId);
        applyValidated(user, source, request);
        sources.save(source);
        return IncomeSourceResponse.from(source, nextExpected(source, dates.today(user.getTimezone())));
    }

    @Transactional
    public IncomeSourceResponse update(UUID userId, UUID sourceId, IncomeSourceRequest request) {
        User user = users.requireActive(userId);
        IncomeSource source = sources.findActive(sourceId, userId).orElseThrow(ApiException::notFound);
        RecurrenceRule before = source.rule();
        BigDecimal amountBefore = source.getAmount();
        String currencyBefore = source.getCurrency();
        boolean activeBefore = source.isActive();
        applyValidated(user, source, request);
        LocalDate today = dates.today(user.getTimezone());
        if (!before.equals(source.rule()) || amountBefore.compareTo(source.getAmount()) != 0
                || !currencyBefore.equals(source.getCurrency()) || activeBefore != source.isActive()) {
            sources.flush();
            // Future paydays that aren't settled regenerate from the new schedule on next read.
            occurrences.deleteExpectedFrom(sourceId, today);
        }
        return IncomeSourceResponse.from(source, nextExpected(source, today));
    }

    @Transactional
    public void delete(UUID userId, UUID sourceId) {
        IncomeSource source = sources.findActive(sourceId, userId).orElseThrow(ApiException::notFound);
        source.softDelete(clock.instant());
        sources.flush();
        // Received paydays stay as history; everything else goes.
        occurrences.deleteUnreceived(sourceId);
    }

    private void applyValidated(User user, IncomeSource source, IncomeSourceRequest r) {
        UUID userId = user.getId();
        RecurrenceRule rule = r.schedule().toRule();
        FinancialAccount account = null;
        if (r.accountId() != null) {
            account = Objects.equals(r.accountId(), source.getAccountId())
                    ? accounts.requireOwned(userId, r.accountId())
                    : accounts.requireAssignable(userId, r.accountId());
        }
        String currency = r.currency() != null ? r.currency()
                : account != null ? account.getCurrency() : user.getDefaultCurrency();
        if (!Currencies.isSupported(currency)) {
            throw ApiException.validation("Unsupported currency");
        }
        if (account != null && !account.getCurrency().equals(currency)) {
            throw ApiException.validation("Currency must match the deposit account's currency (" + account.getCurrency() + ")");
        }
        if (r.categoryId() != null && !r.categoryId().equals(source.getCategoryId())) {
            Category c = categories.requireAssignable(userId, r.categoryId());
            if (c.getKind() != CategoryKind.INCOME) {
                throw ApiException.validation("Choose an income category");
            }
        }
        source.apply(r.name(), r.type(), MoneyMath.parse(r.amount().strip()), currency,
                r.amountBasis() == null ? AmountBasis.NET : r.amountBasis(), r.accountId(), r.categoryId(), rule,
                r.active() == null || r.active(), r.notes());
        Ownership ownership = r.ownership() != null ? r.ownership() : source.getOwnership();
        source.share(ownership, households.householdForSharing(userId, ownership));
    }

    private LocalDate nextExpected(IncomeSource s, LocalDate today) {
        if (!s.isActive()) {
            return null;
        }
        Set<LocalDate> settled = new HashSet<>(s.isNew() ? List.of() : occurrences.settledDatesFrom(s.getId(), today));
        return Recurrence.between(s.rule(), today, today.plusDays(UserDates.MAX_RANGE_DAYS)).stream()
                .filter(d -> !settled.contains(d))
                .findFirst().orElse(null);
    }

    // ---- Occurrences ----------------------------------------------------------------------------

    /**
     * Idempotently creates occurrence rows for every active source within the window. Safe to call
     * concurrently: the unique (source, date) constraint plus ON CONFLICT DO NOTHING dedupes.
     */
    @Transactional
    public void ensureOccurrences(UUID userId, LocalDate from, LocalDate to) {
        List<Object[]> rows = new ArrayList<>();
        for (IncomeSource s : sources.findGenerating(userId)) {
            for (LocalDate d : Recurrence.between(s.rule(), from, to)) {
                rows.add(new Object[] {UUID.randomUUID(), s.getId(), userId, d, s.getAmount(), s.getCurrency()});
            }
        }
        if (!rows.isEmpty()) {
            jdbc.batchUpdate("""
                    INSERT INTO income_occurrences (id, income_source_id, owner_user_id, expected_date, expected_amount, currency, status)
                    VALUES (?, ?, ?, ?, ?, ?, 'EXPECTED')
                    ON CONFLICT (income_source_id, expected_date) DO NOTHING
                    """, rows);
        }
    }

    @Transactional
    public List<IncomeOccurrenceResponse> occurrences(UUID userId, LocalDate from, LocalDate to) {
        UserDates.requireRange(from, to, UserDates.MAX_RANGE_DAYS);
        User user = users.requireActive(userId);
        ensureOccurrences(userId, from, to);
        return toResponses(occurrences.findInRange(userId, from, to), dates.today(user.getTimezone()));
    }

    /** Occurrence rows (already generated by the caller) for dashboard/calendar aggregation. */
    @Transactional(readOnly = true)
    public List<IncomeOccurrenceResponse> occurrencesGenerated(UUID userId, LocalDate from, LocalDate to, LocalDate today) {
        return toResponses(occurrences.findInRange(userId, from, to), today);
    }

    @Transactional
    public IncomeOccurrenceResponse receive(UUID userId, UUID occurrenceId, ReceiveIncomeRequest r) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        IncomeOccurrence o = occurrences.findByIdAndOwnerUserId(occurrenceId, userId).orElseThrow(ApiException::notFound);
        if (o.getStatus() == IncomeOccurrenceStatus.RECEIVED) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "This payday is already marked as received");
        }
        IncomeSource source = sources.findAllByIdIncludingDeleted(List.of(o.getIncomeSourceId())).getFirst();
        BigDecimal amount = r.amount() == null ? o.getExpectedAmount() : MoneyMath.parse(r.amount().strip());
        LocalDate on = r.receivedOn() == null ? today : r.receivedOn();
        if (on.isAfter(today)) {
            throw ApiException.validation("Received date can't be in the future");
        }
        UUID transactionId = null;
        if (r.recordTransaction() == null || r.recordTransaction()) {
            UUID accountId = r.accountId() != null ? r.accountId() : source.getAccountId();
            Transaction t = transactions.recordFromSchedule(userId, source.getName(), amount, o.getCurrency(),
                    TransactionDirection.CREDIT, on, accountId, source.getCategoryId());
            transactionId = t.getId();
        }
        o.markReceived(amount, on, transactionId);
        return IncomeOccurrenceResponse.from(o, source, today);
    }

    @Transactional
    public IncomeOccurrenceResponse markMissed(UUID userId, UUID occurrenceId) {
        return settle(userId, occurrenceId, true);
    }

    /** Back to EXPECTED; a transaction recorded when confirming is removed too. */
    @Transactional
    public IncomeOccurrenceResponse reset(UUID userId, UUID occurrenceId) {
        return settle(userId, occurrenceId, false);
    }

    private IncomeOccurrenceResponse settle(UUID userId, UUID occurrenceId, boolean missed) {
        User user = users.requireActive(userId);
        IncomeOccurrence o = occurrences.findByIdAndOwnerUserId(occurrenceId, userId).orElseThrow(ApiException::notFound);
        if (o.getTransactionId() != null) {
            transactions.deleteFromSchedule(userId, o.getTransactionId());
        }
        if (missed) {
            o.markMissed();
        } else {
            o.resetToExpected();
        }
        IncomeSource source = sources.findAllByIdIncludingDeleted(List.of(o.getIncomeSourceId())).getFirst();
        return IncomeOccurrenceResponse.from(o, source, dates.today(user.getTimezone()));
    }

    @EventListener
    public void onTransactionDeleted(TransactionDeletedEvent event) {
        occurrences.findByTransactionIdAndOwnerUserId(event.transactionId(), event.userId())
                .ifPresent(IncomeOccurrence::resetToExpected);
    }

    private List<IncomeOccurrenceResponse> toResponses(List<IncomeOccurrence> list, LocalDate today) {
        Map<UUID, IncomeSource> byId = sourcesById(list);
        return list.stream().map(o -> IncomeOccurrenceResponse.from(o, byId.get(o.getIncomeSourceId()), today)).toList();
    }

    private Map<UUID, IncomeSource> sourcesById(List<IncomeOccurrence> list) {
        Set<UUID> ids = list.stream().map(IncomeOccurrence::getIncomeSourceId).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of()
                : sources.findAllByIdIncludingDeleted(ids).stream().collect(Collectors.toMap(IncomeSource::getId, Function.identity()));
    }
}
