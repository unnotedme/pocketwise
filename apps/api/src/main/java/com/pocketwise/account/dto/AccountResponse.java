package com.pocketwise.account.dto;

import com.pocketwise.account.entity.AccountType;
import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.common.money.MoneyMath;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * {@code currentBalance} is signed: a negative balance on a credit card is money owed. {@code connectionId} is set
 * for accounts linked to a bank; their balance is the bank's as of {@code balanceStatedAt} (the last sync), and
 * {@code availableBalance} is what the bank says can be spent (null when it doesn't say).
 */
public record AccountResponse(UUID id, String name, AccountType type, boolean liability, String currency,
        String institutionName, String mask, String currentBalance, Instant balanceStatedAt,
        boolean includeInAvailable, boolean archived, UUID connectionId, String availableBalance) {

    public static AccountResponse from(FinancialAccount a, BigDecimal balance) {
        return new AccountResponse(a.getId(), a.getName(), a.getType(), a.getType().isLiability(), a.getCurrency(),
                a.getInstitutionName(), a.getMask(), MoneyMath.format(balance), a.getBalanceRecordedAt(),
                a.isIncludeInAvailable(), a.isArchived(), a.getConnectionId(),
                a.getAvailableBalance() == null ? null : MoneyMath.format(a.getAvailableBalance()));
    }
}
