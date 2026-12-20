package com.pocketwise.transaction.service;

import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.account.service.AccountService;
import com.pocketwise.category.entity.Category;
import com.pocketwise.category.service.CategoryService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.common.web.PageResponse;
import com.pocketwise.transaction.dto.TransactionFilter;
import com.pocketwise.transaction.dto.TransactionRequest;
import com.pocketwise.transaction.dto.TransactionResponse;
import com.pocketwise.transaction.entity.PaymentMethod;
import com.pocketwise.transaction.entity.Transaction;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.entity.TransactionSource;
import com.pocketwise.transaction.entity.TransactionStatus;
import com.pocketwise.transaction.repository.TransactionRepository;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionService {

    public static final LocalDate EARLIEST_DATE = LocalDate.of(2000, 1, 1);
    public static final int MAX_PAGE_SIZE = 100;

    private final TransactionRepository transactions;
    private final AccountService accounts;
    private final CategoryService categories;
    private final UserService users;
    private final UserDates dates;
    private final List<TransactionLinkLookup> linkLookups;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public TransactionService(TransactionRepository transactions, AccountService accounts, CategoryService categories,
            UserService users, UserDates dates, List<TransactionLinkLookup> linkLookups,
            ApplicationEventPublisher events, Clock clock) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.categories = categories;
        this.users = users;
        this.dates = dates;
        this.linkLookups = linkLookups;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> list(UUID userId, TransactionFilter filter, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.validation("page must be ≥ 0 and size between 1 and " + MAX_PAGE_SIZE);
        }
        Sort sort = Sort.by(Sort.Order.desc("transactionDate"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        Page<Transaction> result = transactions.findAll(spec(userId, filter), PageRequest.of(page, size, sort));
        return PageResponse.of(result, decorate(result.getContent()));
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> recent(UUID userId, int limit) {
        return decorate(transactions.findRecent(userId, PageRequest.of(0, limit)));
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(UUID userId, UUID id) {
        return decorate(List.of(require(userId, id))).getFirst();
    }

    @Transactional
    public TransactionResponse create(UUID userId, TransactionRequest request) {
        User user = users.requireActive(userId);
        Transaction t = new Transaction(userId, TransactionSource.MANUAL);
        applyValidated(user, t, request, dates.today(user.getTimezone()));
        transactions.save(t);
        return TransactionResponse.from(t, null);
    }

    @Transactional
    public TransactionResponse update(UUID userId, UUID id, TransactionRequest request) {
        User user = users.requireActive(userId);
        Transaction t = require(userId, id);
        TransactionLink link = linksFor(List.of(id)).get(id);
        if (link != null) {
            BigDecimal newAmount = MoneyMath.parse(request.amount().strip());
            TransactionDirection newDirection = request.direction() == null ? t.getDirection() : request.direction();
            if (newAmount.compareTo(t.getAmount()) != 0 || newDirection != t.getDirection()) {
                throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, link.type() == TransactionLink.Type.BILL_PAYMENT
                        ? "This transaction records a bill payment. To change the amount, undo the payment on the bill and record it again."
                        : "This transaction records received income. To change the amount, undo it on the income page and confirm it again.");
            }
        }
        LocalDate fallbackDate = t.getTransactionDate();
        applyValidated(user, t, request, fallbackDate);
        return TransactionResponse.from(t, link);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        Transaction t = require(userId, id);
        t.softDelete(clock.instant());
        events.publishEvent(new TransactionDeletedEvent(userId, id));
    }

    /**
     * Records a transaction on behalf of the bills/income modules (source RECURRING). Inputs are
     * already validated by the caller except for the account, which is checked here.
     */
    @Transactional
    public Transaction recordFromSchedule(UUID userId, String description, BigDecimal amount, String currency,
            TransactionDirection direction, LocalDate date, UUID accountId, UUID categoryId) {
        if (accountId != null) {
            FinancialAccount account = accounts.requireAssignable(userId, accountId);
            if (!account.getCurrency().equals(currency)) {
                throw ApiException.validation("The account's currency (" + account.getCurrency()
                        + ") doesn't match this amount's currency (" + currency + ")");
            }
        }
        UUID category = categoryId;
        if (category != null) {
            try {
                Category c = categories.requireAssignable(userId, categoryId);
                category = CategoryService.allowedFor(c.getKind(), direction.name()) ? c.getId() : null;
            } catch (ApiException archivedOrMissing) {
                category = null;
            }
        }
        Transaction t = new Transaction(userId, TransactionSource.RECURRING);
        t.apply(accountId, null, category, description, amount, currency, direction, date, TransactionStatus.POSTED,
                null, null);
        return transactions.save(t);
    }

    /** Soft-deletes a transaction the bills/income modules created, when the user undoes that action. */
    @Transactional
    public void deleteFromSchedule(UUID userId, UUID transactionId) {
        transactions.findActive(transactionId, userId).ifPresent(t -> t.softDelete(clock.instant()));
    }

    private Transaction require(UUID userId, UUID id) {
        return transactions.findActive(id, userId).orElseThrow(ApiException::notFound);
    }

    private void applyValidated(User user, Transaction t, TransactionRequest r, LocalDate defaultDate) {
        UUID userId = user.getId();
        TransactionDirection direction = r.direction() == null ? TransactionDirection.DEBIT : r.direction();
        LocalDate today = dates.today(user.getTimezone());
        LocalDate date = r.transactionDate() == null ? defaultDate : r.transactionDate();
        if (date.isBefore(EARLIEST_DATE) || date.isAfter(today.plusYears(1))) {
            throw ApiException.validation("Date must be between 2000-01-01 and one year from today");
        }

        FinancialAccount account = null;
        if (r.accountId() != null) {
            account = Objects.equals(r.accountId(), t.getAccountId())
                    ? accounts.requireOwned(userId, r.accountId())
                    : accounts.requireAssignable(userId, r.accountId());
        }
        String currency = r.currency() != null ? r.currency()
                : account != null ? account.getCurrency() : user.getDefaultCurrency();
        if (!Currencies.isSupported(currency)) {
            throw ApiException.validation("Unsupported currency");
        }
        if (account != null && !account.getCurrency().equals(currency)) {
            throw ApiException.validation("Currency must match the account's currency (" + account.getCurrency() + ")");
        }

        UUID transferAccountId = null;
        UUID categoryId = r.categoryId();
        if (direction == TransactionDirection.TRANSFER) {
            if (account == null || r.transferAccountId() == null) {
                throw ApiException.validation("A transfer needs a from account and a to account");
            }
            if (r.accountId().equals(r.transferAccountId())) {
                throw ApiException.validation("Choose two different accounts for a transfer");
            }
            FinancialAccount to = Objects.equals(r.transferAccountId(), t.getTransferAccountId())
                    ? accounts.requireOwned(userId, r.transferAccountId())
                    : accounts.requireAssignable(userId, r.transferAccountId());
            if (!to.getCurrency().equals(account.getCurrency())) {
                throw ApiException.validation("Transfers between different currencies aren't supported yet");
            }
            if (categoryId != null) {
                throw ApiException.validation("Transfers don't have a category");
            }
            transferAccountId = to.getId();
        } else if (r.transferAccountId() != null) {
            throw ApiException.validation("Only transfers have a destination account");
        }

        if (categoryId != null) {
            // Keeping an existing (possibly since-archived) category is fine; newly chosen ones must be active.
            Category c = categoryId.equals(t.getCategoryId())
                    ? categories.requireVisible(userId, categoryId)
                    : categories.requireAssignable(userId, categoryId);
            if (!CategoryService.allowedFor(c.getKind(), direction.name())) {
                throw ApiException.validation("Expenses need an expense category");
            }
        }

        TransactionStatus status = r.status() == null ? TransactionStatus.POSTED : r.status();
        PaymentMethod method = direction == TransactionDirection.TRANSFER ? null : r.paymentMethod();
        t.apply(account == null ? null : account.getId(), transferAccountId, categoryId, r.description(),
                MoneyMath.parse(r.amount().strip()), currency, direction, date, status, method, r.notes());
    }

    private static Specification<Transaction> spec(UUID userId, TransactionFilter f) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("ownerUserId"), userId));
            p.add(cb.isNull(root.get("deletedAt")));
            if (f.from() != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("transactionDate"), f.from()));
            }
            if (f.to() != null) {
                p.add(cb.lessThanOrEqualTo(root.get("transactionDate"), f.to()));
            }
            if (f.accountId() != null) {
                p.add(cb.or(cb.equal(root.get("accountId"), f.accountId()),
                        cb.equal(root.get("transferAccountId"), f.accountId())));
            }
            if (f.categoryId() != null) {
                p.add(cb.equal(root.get("categoryId"), f.categoryId()));
            }
            if (Boolean.TRUE.equals(f.uncategorized())) {
                p.add(cb.isNull(root.get("categoryId")));
                p.add(cb.notEqual(root.get("direction"), TransactionDirection.TRANSFER));
            }
            if (f.direction() != null) {
                p.add(cb.equal(root.get("direction"), f.direction()));
            }
            if (f.q() != null && !f.q().isBlank()) {
                String needle = f.q().strip().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                if (needle.length() > 100) {
                    needle = needle.substring(0, 100);
                }
                p.add(cb.like(cb.lower(root.get("description")), "%" + needle + "%", '\\'));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    private List<TransactionResponse> decorate(List<Transaction> list) {
        Map<UUID, TransactionLink> links = linksFor(list.stream().map(Transaction::getId).toList());
        return list.stream().map(t -> TransactionResponse.from(t, links.get(t.getId()))).toList();
    }

    private Map<UUID, TransactionLink> linksFor(Collection<UUID> ids) {
        Map<UUID, TransactionLink> all = new HashMap<>();
        if (ids.isEmpty()) {
            return all;
        }
        linkLookups.forEach(l -> all.putAll(l.linksFor(ids)));
        return all;
    }
}
