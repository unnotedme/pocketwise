package com.pocketwise.account.entity;

public enum AccountType {
    CHEQUING(true, false),
    SAVINGS(false, false),
    CREDIT_CARD(false, true),
    LINE_OF_CREDIT(false, true),
    CASH(true, false),
    INVESTMENT(false, false),
    OTHER(false, false);

    private final boolean includeInAvailableByDefault;
    private final boolean liability;

    AccountType(boolean includeInAvailableByDefault, boolean liability) {
        this.includeInAvailableByDefault = includeInAvailableByDefault;
        this.liability = liability;
    }

    /** Everyday-spending accounts count toward available-to-spend unless the user says otherwise. */
    public boolean includeInAvailableByDefault() {
        return includeInAvailableByDefault;
    }

    /** Balances are signed: money owed on a liability is a negative balance. */
    public boolean isLiability() {
        return liability;
    }
}
