package com.interview.simulator.assistant.usage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public interface GuestAssistantUsageRepository extends JpaRepository<GuestAssistantUsage, Long> {

    long countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(
            String kind, String guestIdHash, LocalDateTime since);

    long countByKindAndIpHashAndCreatedAtGreaterThanEqual(
            String kind, String ipHash, LocalDateTime since);

    long countByKindAndUserIdAndCreatedAtGreaterThanEqual(
            String kind, Long userId, LocalDateTime since);

    long deleteByCreatedAtBefore(LocalDateTime threshold);
}
