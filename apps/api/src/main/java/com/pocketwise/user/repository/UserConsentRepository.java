package com.pocketwise.user.repository;

import com.pocketwise.user.entity.UserConsent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserConsentRepository extends JpaRepository<UserConsent, UUID> {

    List<UserConsent> findByUserIdOrderByRecordedAtDesc(UUID userId);
}
