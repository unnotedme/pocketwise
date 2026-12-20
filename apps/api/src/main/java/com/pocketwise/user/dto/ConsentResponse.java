package com.pocketwise.user.dto;

import com.pocketwise.user.entity.ConsentType;
import com.pocketwise.user.entity.UserConsent;
import java.time.Instant;

public record ConsentResponse(ConsentType type, boolean granted, String version, Instant recordedAt) {

    public static ConsentResponse from(UserConsent c) {
        return new ConsentResponse(c.getConsentType(), c.isGranted(), c.getVersion(), c.getRecordedAt());
    }
}
