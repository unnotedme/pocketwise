package com.pocketwise.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pocketwise.user.dto.UserResponse;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuthResponse(String accessToken, String tokenType, long expiresIn, String refreshToken, UserResponse user) {}
