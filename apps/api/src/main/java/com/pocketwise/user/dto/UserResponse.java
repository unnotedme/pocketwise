package com.pocketwise.user.dto;

import com.pocketwise.user.entity.BudgetingMode;
import com.pocketwise.user.entity.User;
import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String email,
        String displayName,
        boolean emailVerified,
        String defaultCurrency,
        String timezone,
        String locale,
        BudgetingMode budgetingMode,
        boolean onboardingCompleted,
        Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.isEmailVerified(),
                user.getDefaultCurrency(), user.getTimezone(), user.getLocale(), user.getBudgetingMode(),
                user.getOnboardingCompletedAt() != null, user.getCreatedAt());
    }
}
