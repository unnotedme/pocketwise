package com.pocketwise.bank.service;

import com.pocketwise.bank.provider.ProviderModels.CategoryHint;
import com.pocketwise.transaction.entity.TransactionDirection;
import java.util.UUID;

/**
 * Provider category hint → one of our default (system) categories, respecting the category rules:
 * money out takes an expense category; money in takes an income category, or an expense category as a refund.
 */
final class BankCategoryMapper {

    private BankCategoryMapper() {}

    static UUID categoryFor(CategoryHint hint, TransactionDirection direction) {
        if (hint == null || hint == CategoryHint.TRANSFER) {
            return null;
        }
        Integer code = switch (hint) {
            case HOUSING -> 101;
            case UTILITIES -> 102;
            case GROCERIES -> 103;
            case DINING -> 104;
            case TRANSPORTATION -> 105;
            case PHONE_INTERNET -> 106;
            case INSURANCE -> 107;
            case HEALTH -> 108;
            case SUBSCRIPTIONS -> 109;
            case SHOPPING -> 110;
            case ENTERTAINMENT -> 111;
            case CHILDCARE -> 112;
            case DEBT_PAYMENT -> 113;
            case GIFTS -> 114;
            case OTHER -> 115;
            case SALARY -> 201;
            case GOVERNMENT -> 203;
            case REFUND -> 204;
            case OTHER_INCOME -> 205;
            case TRANSFER -> null;
        };
        if (code == null) {
            return null;
        }
        boolean income = code >= 200;
        if (direction == TransactionDirection.DEBIT && income) {
            return null; // an income category can't describe money going out
        }
        if (direction == TransactionDirection.CREDIT && !income && hint == CategoryHint.OTHER) {
            return null;
        }
        return UUID.fromString(String.format("00000000-0000-4000-8000-000000000%d", code));
    }
}
