package com.pocketwise.account.dto;

import com.pocketwise.account.entity.AccountType;
import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.common.money.MoneyMath;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** {@code currentBalance} is signed: a negative balance on a credit card is money owed. */
public record AccountResponse(UUID id, String name, AccountType type, boolean liability, String currency,
        String institutionName, String mask, String currentBalance, Instant balanceStatedAt,
        boolean includeInAvailable, boolean archived) {

    public static AccountResponse from(FinancialAccount a, BigDecimal balance) {
        return new AccountResponse(a.getId(), a.getName(), a.getType(), a.getType().isLiability(), a.getCurrency(),
                a.getInstitutionName(), a.getMask(), MoneyMath.format(balance), a.getBalanceRecordedAt(),
                a.isIncludeInAvailable(), a.isArchived());
    }
}
