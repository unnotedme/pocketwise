package com.pocketwise.account.dto;

import com.pocketwise.account.entity.AccountType;
import com.pocketwise.common.money.MoneyAmount;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
        @NotBlank @Size(max = 80) String name,
        @NotNull AccountType type,
        @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @Size(max = 80) String institutionName,
        @Pattern(regexp = AccountRules.MASK, message = "must be the last 4 digits only") String mask,
        @NotNull @MoneyAmount(positive = false) String currentBalance,
        Boolean includeInAvailable) {}
