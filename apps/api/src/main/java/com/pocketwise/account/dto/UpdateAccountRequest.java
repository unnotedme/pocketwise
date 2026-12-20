package com.pocketwise.account.dto;

import com.pocketwise.account.entity.AccountType;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Partial update. Currency can't change once created. Empty institution/mask strings clear them. */
public record UpdateAccountRequest(
        @Size(min = 1, max = 80) String name,
        AccountType type,
        @Size(max = 80) String institutionName,
        @Pattern(regexp = "^$|" + AccountRules.MASK, message = "must be the last 4 digits only") String mask,
        Boolean includeInAvailable,
        Boolean archived) {}
