package com.pocketwise.user.dto;

import jakarta.validation.constraints.Size;

/**
 * {@code password}: required when the account has one. {@code confirmation}: "DELETE", required instead when the
 * account signs in only with Google or Apple (there is no password to check).
 */
public record DeleteAccountRequest(@Size(max = 200) String password, @Size(max = 20) String confirmation) {}
