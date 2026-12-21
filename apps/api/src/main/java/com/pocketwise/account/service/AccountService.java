package com.pocketwise.account.service;

import com.pocketwise.account.dto.AccountResponse;
import com.pocketwise.account.dto.CreateAccountRequest;
import com.pocketwise.account.dto.UpdateAccountRequest;
import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.account.repository.FinancialAccountRepository;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service("financialAccountService")
public class AccountService {

    private final FinancialAccountRepository accounts;
    private final UserService users;
    private final UserDates dates;
    private final Clock clock;

    public AccountService(FinancialAccountRepository accounts, UserService users, UserDates dates, Clock clock) {
        this.accounts = accounts;
        this.users = users;
        this.dates = dates;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> list(UUID userId) {
        Map<UUID, BigDecimal> balances = balances(userId);
        return accounts.findAllForOwner(userId).stream()
                .map(a -> AccountResponse.from(a, balances.getOrDefault(a.getId(), a.getOpeningBalance())))
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> balances(UUID userId) {
        return accounts.balances(userId).stream()
                .collect(Collectors.toMap(FinancialAccountRepository.BalanceRow::getId,
                        r -> MoneyMath.normalize(r.getBalance())));
    }

    @Transactional
    public AccountResponse create(UUID userId, CreateAccountRequest request) {
        User user = users.requireActive(userId);
        String currency = request.currency() == null ? user.getDefaultCurrency() : request.currency();
        if (!Currencies.isSupported(currency)) {
            throw ApiException.validation("Unsupported currency");
        }
        FinancialAccount account = new FinancialAccount(userId, request.name(), request.type(), currency);
        account.setInstitution(request.institutionName(), request.mask());
        if (request.includeInAvailable() != null) {
            account.setIncludeInAvailable(request.includeInAvailable());
        }
        account.setBalance(MoneyMath.parse(request.currentBalance().strip()), dates.today(user.getTimezone()),
                clock.instant());
        accounts.save(account);
        return AccountResponse.from(account, account.getOpeningBalance());
    }

    @Transactional
    public AccountResponse update(UUID userId, UUID accountId, UpdateAccountRequest request) {
        FinancialAccount account = requireOwned(userId, accountId);
        if (request.name() != null) {
            if (request.name().isBlank()) {
                throw ApiException.validation("Name can't be blank");
            }
            account.rename(request.name());
        }
        if (request.type() != null) {
            account.setType(request.type());
        }
        if (request.institutionName() != null || request.mask() != null) {
            account.setInstitution(
                    request.institutionName() != null ? request.institutionName() : account.getInstitutionName(),
                    request.mask() != null ? request.mask() : account.getMask());
        }
        if (request.includeInAvailable() != null) {
            account.setIncludeInAvailable(request.includeInAvailable());
        }
        if (Boolean.TRUE.equals(request.archived())) {
            account.archive(clock.instant());
        } else if (Boolean.FALSE.equals(request.archived())) {
            account.unarchive();
        }
        accounts.flush();
        return AccountResponse.from(account, balances(userId).get(accountId));
    }

    @Transactional
    public AccountResponse setBalance(UUID userId, UUID accountId, String balance) {
        User user = users.requireActive(userId);
        FinancialAccount account = requireOwned(userId, accountId);
        if (account.isLinked()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "This balance comes from your bank and updates each time it syncs.");
        }
        account.setBalance(MoneyMath.parse(balance.strip()), dates.today(user.getTimezone()), clock.instant());
        return AccountResponse.from(account, account.getOpeningBalance());
    }

    @Transactional(readOnly = true)
    public FinancialAccount requireOwned(UUID userId, UUID accountId) {
        return accounts.findByIdAndOwnerUserId(accountId, userId).orElseThrow(ApiException::notFound);
    }

    /** For linking new records: must be the user's own, active account. Reported as a field problem. */
    @Transactional(readOnly = true)
    public FinancialAccount requireAssignable(UUID userId, UUID accountId) {
        FinancialAccount account = accounts.findByIdAndOwnerUserId(accountId, userId)
                .orElseThrow(() -> ApiException.validation("Account not found"));
        if (account.isArchived()) {
            throw ApiException.validation("This account is archived");
        }
        return account;
    }
}
