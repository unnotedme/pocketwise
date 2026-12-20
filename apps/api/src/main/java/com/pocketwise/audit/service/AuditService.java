package com.pocketwise.audit.service;

import com.pocketwise.audit.entity.AuditLog;
import com.pocketwise.audit.repository.AuditLogRepository;
import com.pocketwise.common.crypto.SecureTokens;
import com.pocketwise.config.PocketwiseProperties;
import java.time.Clock;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private final AuditLogRepository repository;
    private final PocketwiseProperties properties;
    private final Clock clock;

    public AuditService(AuditLogRepository repository, PocketwiseProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Records an audit event in its own transaction so it survives a rollback of the caller
     * (e.g. failed login attempts are still recorded).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditAction action, UUID actorUserId, String entityType, UUID entityId,
            Map<String, String> metadata, String ip) {
        repository.save(new AuditLog(actorUserId, action.name(), entityType, entityId, toJson(metadata),
                ip == null ? null : hashIp(ip), clock.instant()));
    }

    public void record(AuditAction action, UUID actorUserId, String ip) {
        record(action, actorUserId, "user", actorUserId, Map.of(), ip);
    }

    String hashIp(String ip) {
        return SecureTokens.sha256Hex(properties.auditIpSalt() + ":" + ip);
    }

    /** Minimal JSON writer for flat string maps (keys/values escaped). */
    static String toJson(Map<String, String> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "{}";
        }
        return new TreeMap<>(metadata).entrySet().stream()
                .map(e -> "\"" + escape(e.getKey()) + "\":\"" + escape(e.getValue()) + "\"")
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
