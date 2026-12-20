package com.pocketwise.common.web;

import jakarta.servlet.http.HttpServletRequest;

/** Request metadata. With server.forward-headers-strategy=framework, getRemoteAddr honours trusted proxies. */
public final class ClientInfo {

    public static final String CLIENT_TYPE_HEADER = "X-Client-Type";

    private ClientInfo() {}

    public static String ip(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

    public static String userAgent(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        if (ua == null) {
            return null;
        }
        return ua.length() > 255 ? ua.substring(0, 255) : ua;
    }

    public static boolean isMobile(HttpServletRequest request) {
        return "mobile".equalsIgnoreCase(request.getHeader(CLIENT_TYPE_HEADER));
    }
}
