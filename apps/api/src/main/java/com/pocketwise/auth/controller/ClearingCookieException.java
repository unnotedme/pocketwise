package com.pocketwise.auth.controller;

import com.pocketwise.common.error.ApiException;

/** An auth failure whose response must also clear the refresh cookie. */
public class ClearingCookieException extends ApiException {

    private final String setCookie;

    public ClearingCookieException(ApiException cause, String setCookie) {
        super(cause.code(), cause.getMessage());
        this.setCookie = setCookie;
    }

    public String setCookie() {
        return setCookie;
    }
}
