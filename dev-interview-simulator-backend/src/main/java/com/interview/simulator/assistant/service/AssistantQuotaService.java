package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.usage.GuestAssistantUsage;
import com.interview.simulator.assistant.usage.GuestAssistantUsageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AssistantQuotaService {

    private static final Logger log = LoggerFactory.getLogger(AssistantQuotaService.class);

    public static final String KIND_DEBRIEF = "DEBRIEF";
    public static final String KIND_CHAT = "CHAT";
    static final String DEFAULT_HASH_SECRET = "dev-only-change-me";

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final GuestAssistantUsageRepository repository;
    private final String hashSecret;
    private final Limits debriefLimits;
    private final Limits chatLimits;

    public AssistantQuotaService(
            GuestAssistantUsageRepository repository,
            @Value("${assistant.quota.hash-secret:dev-only-change-me}") String hashSecret,
            Environment environment,
            @Value("${assistant.quota.debrief.guest-limit:3}") int debriefGuestLimit,
            @Value("${assistant.quota.debrief.guest-window:PT24H}") Duration debriefGuestWindow,
            @Value("${assistant.quota.debrief.ip-limit:10}") int debriefIpLimit,
            @Value("${assistant.quota.debrief.ip-window:PT24H}") Duration debriefIpWindow,
            @Value("${assistant.quota.debrief.ip-only-limit:3}") int debriefIpOnlyLimit,
            @Value("${assistant.quota.debrief.ip-only-window:PT24H}") Duration debriefIpOnlyWindow,
            @Value("${assistant.quota.debrief.user-limit:20}") int debriefUserLimit,
            @Value("${assistant.quota.debrief.user-window:PT24H}") Duration debriefUserWindow,
            @Value("${assistant.quota.chat.guest-limit:10}") int chatGuestLimit,
            @Value("${assistant.quota.chat.guest-window:PT24H}") Duration chatGuestWindow,
            @Value("${assistant.quota.chat.ip-limit:30}") int chatIpLimit,
            @Value("${assistant.quota.chat.ip-window:PT24H}") Duration chatIpWindow,
            @Value("${assistant.quota.chat.ip-only-limit:10}") int chatIpOnlyLimit,
            @Value("${assistant.quota.chat.ip-only-window:PT24H}") Duration chatIpOnlyWindow,
            @Value("${assistant.quota.chat.user-limit:40}") int chatUserLimit,
            @Value("${assistant.quota.chat.user-window:PT24H}") Duration chatUserWindow) {
        this.repository = repository;
        this.hashSecret = hashSecret;
        this.debriefLimits = new Limits(
                KIND_DEBRIEF, debriefGuestLimit, debriefGuestWindow, debriefIpLimit, debriefIpWindow,
                debriefIpOnlyLimit, debriefIpOnlyWindow, debriefUserLimit, debriefUserWindow);
        this.chatLimits = new Limits(
                KIND_CHAT, chatGuestLimit, chatGuestWindow, chatIpLimit, chatIpWindow,
                chatIpOnlyLimit, chatIpOnlyWindow, chatUserLimit, chatUserWindow);
        warnIfDefaultSecretInProd(environment, hashSecret);
    }

    private void warnIfDefaultSecretInProd(Environment environment, String secret) {
        if (environment == null) {
            return;
        }
        boolean prodProfile = false;
        for (String profile : environment.getActiveProfiles()) {
            if ("prod".equalsIgnoreCase(profile)) {
                prodProfile = true;
            }
        }
        if (prodProfile && DEFAULT_HASH_SECRET.equals(secret)) {
            log.warn("assistant.quota.hash-secret is still the default value while the prod profile is active. "
                    + "Set ASSISTANT_QUOTA_HASH_SECRET to a secret value.");
        }
    }

    @Transactional(readOnly = true)
    public QuotaStatus checkDebrief(String guestId, String clientAddress, Long userId) {
        return check(debriefLimits, guestId, clientAddress, userId);
    }

    @Transactional(readOnly = true)
    public QuotaStatus checkChat(String guestId, String clientAddress, Long userId) {
        return check(chatLimits, guestId, clientAddress, userId);
    }

    @Transactional
    public void recordDebrief(String guestId, String clientAddress, Long userId, Long simulationId) {
        record(debriefLimits, guestId, clientAddress, userId, simulationId);
    }

    @Transactional
    public void recordChat(String guestId, String clientAddress, Long userId) {
        record(chatLimits, guestId, clientAddress, userId, null);
    }

    private QuotaStatus check(Limits limits, String guestId, String clientAddress, Long userId) {
        LocalDateTime now = LocalDateTime.now();
        if (userId != null) {
            long count = repository.countByKindAndUserIdAndCreatedAtGreaterThanEqual(
                    limits.kind(), userId, now.minus(limits.userWindow()));
            return count >= limits.userLimit() ? QuotaStatus.USER_LIMIT : QuotaStatus.ALLOWED;
        }
        String ipHash = hashOrNull(clientAddress);
        String normalizedGuestId = normalizeGuestId(guestId);
        if (normalizedGuestId != null) {
            long guestCount = repository.countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(
                    limits.kind(), hash(normalizedGuestId), now.minus(limits.guestWindow()));
            if (guestCount >= limits.guestLimit()) {
                return QuotaStatus.GUEST_LIMIT;
            }
            if (ipHash != null) {
                long ipCount = repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(
                        limits.kind(), ipHash, now.minus(limits.ipWindow()));
                if (ipCount >= limits.ipLimit()) {
                    return QuotaStatus.GUEST_LIMIT;
                }
            }
            return QuotaStatus.ALLOWED;
        }
        if (ipHash != null) {
            long ipCount = repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(
                    limits.kind(), ipHash, now.minus(limits.ipOnlyWindow()));
            if (ipCount >= limits.ipOnlyLimit()) {
                return QuotaStatus.GUEST_LIMIT;
            }
        }
        return QuotaStatus.ALLOWED;
    }

    private void record(
            Limits limits,
            String guestId,
            String clientAddress,
            Long userId,
            Long simulationId) {
        String normalizedGuestId = normalizeGuestId(guestId);
        String guestIdHash = normalizedGuestId != null ? hash(normalizedGuestId) : null;
        repository.save(new GuestAssistantUsage(
                limits.kind(), guestIdHash, hashOrNull(clientAddress), simulationId, userId));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String normalizeGuestId(String guestId) {
        if (!hasText(guestId)) {
            return null;
        }
        String trimmed = guestId.trim();
        if (!UUID_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        try {
            return UUID.fromString(trimmed).toString();
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private String hashOrNull(String value) {
        return hasText(value) ? hash(value.trim()) : null;
    }

    private String hash(String value) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(hashSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] digest = mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("Algorithme de hachage indisponible.", exception);
        }
    }

    public enum QuotaStatus {
        ALLOWED,
        GUEST_LIMIT,
        USER_LIMIT
    }

    private record Limits(
            String kind,
            int guestLimit,
            Duration guestWindow,
            int ipLimit,
            Duration ipWindow,
            int ipOnlyLimit,
            Duration ipOnlyWindow,
            int userLimit,
            Duration userWindow) {
    }
}
