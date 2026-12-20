package com.pocketwise.auth.service;

import com.pocketwise.user.entity.User;

/** Result of a successful authentication: access token + raw refresh token (never persisted raw). */
public record Session(User user, String accessToken, long expiresInSeconds, String refreshToken) {}
