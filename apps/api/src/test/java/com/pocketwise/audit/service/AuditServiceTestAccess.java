package com.pocketwise.audit.service;

import java.util.Map;

public final class AuditServiceTestAccess {
    private AuditServiceTestAccess() {}

    public static String toJson(Map<String, String> metadata) {
        return AuditService.toJson(metadata);
    }
}
