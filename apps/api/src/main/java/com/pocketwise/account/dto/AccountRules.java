package com.pocketwise.account.dto;

public final class AccountRules {
    /** Only ever the last four digits; never a full account or card number. */
    public static final String MASK = "^[0-9]{4}$";

    private AccountRules() {}
}
