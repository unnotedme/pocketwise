package com.pocketwise.auth.repository;

import com.pocketwise.auth.entity.TokenPurpose;
import com.pocketwise.auth.entity.UserToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserTokenRepository extends JpaRepository<UserToken, UUID> {

    Optional<UserToken> findByTokenHashAndPurpose(String tokenHash, TokenPurpose purpose);

    /** Invalidates outstanding tokens so only the most recent link works. */
    @Modifying
    @Query("update UserToken t set t.usedAt = :now where t.userId = :userId and t.purpose = :purpose and t.usedAt is null")
    int invalidateOutstanding(UUID userId, TokenPurpose purpose, Instant now);
}
