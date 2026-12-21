package com.pocketwise.notification.channel;

import java.net.URI;
import java.util.List;

/**
 * Browser push endpoints are URLs the client gives us and the server later POSTs to. Only the browsers' own push
 * services are allowed, so a subscription can't point the server at an internal or arbitrary host.
 */
public final class PushEndpoints {

    private static final List<String> EXACT = List.of("fcm.googleapis.com", "updates.push.services.mozilla.com",
            "push.services.mozilla.com", "web.push.apple.com");
    private static final List<String> SUFFIXES = List.of(".push.apple.com", ".notify.windows.com");

    private PushEndpoints() {}

    public static boolean allowed(String endpoint) {
        try {
            URI uri = URI.create(endpoint.strip());
            if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || uri.getHost() == null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return false;
            }
            String host = uri.getHost().toLowerCase();
            return EXACT.contains(host) || SUFFIXES.stream().anyMatch(host::endsWith);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
