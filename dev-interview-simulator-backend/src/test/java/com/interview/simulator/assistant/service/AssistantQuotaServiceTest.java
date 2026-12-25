package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.service.AssistantQuotaService.QuotaStatus;
import com.interview.simulator.assistant.usage.GuestAssistantUsage;
import com.interview.simulator.assistant.usage.GuestAssistantUsageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.env.Environment;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AssistantQuotaServiceTest {

    private static final String GUEST_ID = "11111111-1111-1111-1111-111111111111";
    private static final String OTHER_GUEST_ID = "22222222-2222-2222-2222-222222222222";
    private static final String IP = "203.0.113.7";
    private static final String SECRET = "test-secret";

    private GuestAssistantUsageRepository repository;
    private AssistantQuotaService service;

    @BeforeEach
    void setUp() {
        repository = mock(GuestAssistantUsageRepository.class);
        service = newService(repository, SECRET);
    }

    private AssistantQuotaService newService(GuestAssistantUsageRepository repo, String secret) {
        Environment environment = mock(Environment.class);
        given(environment.getActiveProfiles()).willReturn(new String[0]);
        return new AssistantQuotaService(
                repo, secret, environment,
                3, Duration.ofDays(30), 10, Duration.ofHours(24), 3, Duration.ofHours(24),
                20, Duration.ofHours(24),
                10, Duration.ofHours(24), 30, Duration.ofHours(24), 10, Duration.ofHours(24),
                40, Duration.ofHours(24));
    }

    @Test
    void debriefGuestAllowedBelowLimitAndBlockedAtLimit() {
        given(repository.countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_DEBRIEF), any(), any(LocalDateTime.class)))
                .willReturn(2L, 3L);
        given(repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(any(), any(), any()))
                .willReturn(0L);

        assertEquals(QuotaStatus.ALLOWED, service.checkDebrief(GUEST_ID, IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkDebrief(GUEST_ID, IP, null));
    }

    @Test
    void debriefIpLimitAppliesAcrossDifferentGuestIds() {
        given(repository.countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(any(), any(), any()))
                .willReturn(0L);
        given(repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_DEBRIEF), any(), any(LocalDateTime.class)))
                .willReturn(10L);

        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkDebrief(GUEST_ID, IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkDebrief(OTHER_GUEST_ID, IP, null));
    }

    @Test
    void debriefWithoutGuestIdUsesIpOnlyLimit() {
        given(repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_DEBRIEF), any(), any(LocalDateTime.class)))
                .willReturn(2L, 3L);

        assertEquals(QuotaStatus.ALLOWED, service.checkDebrief(null, IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkDebrief("   ", IP, null));
    }

    @Test
    void invalidGuestIdIsTreatedAsAbsent() {
        given(repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_DEBRIEF), any(), any(LocalDateTime.class)))
                .willReturn(2L, 3L);

        assertEquals(QuotaStatus.ALLOWED, service.checkDebrief("guest-1", IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkDebrief("not-a-uuid", IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkDebrief("1-1-1-1-1", IP, null));
        verify(repository, never()).countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(
                any(), any(), any());

        service.recordChat("guest-1", IP, null);
        ArgumentCaptor<GuestAssistantUsage> captor = ArgumentCaptor.forClass(GuestAssistantUsage.class);
        verify(repository).save(captor.capture());
        assertNull(captor.getValue().getGuestIdHash());
        assertNotNull(captor.getValue().getIpHash());
    }

    @Test
    void debriefConnectedUserBlockedAtDailyLimit() {
        given(repository.countByKindAndUserIdAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_DEBRIEF), eq(7L), any(LocalDateTime.class)))
                .willReturn(19L, 20L);

        assertEquals(QuotaStatus.ALLOWED, service.checkDebrief(GUEST_ID, IP, 7L));
        assertEquals(QuotaStatus.USER_LIMIT, service.checkDebrief(GUEST_ID, IP, 7L));
    }

    @Test
    void chatGuestBlockedAtTenMessages() {
        given(repository.countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_CHAT), any(), any(LocalDateTime.class)))
                .willReturn(9L, 10L);
        given(repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(any(), any(), any()))
                .willReturn(0L);

        assertEquals(QuotaStatus.ALLOWED, service.checkChat(GUEST_ID, IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkChat(GUEST_ID, IP, null));
    }

    @Test
    void chatIpLimitAppliesAcrossDifferentGuestIds() {
        given(repository.countByKindAndGuestIdHashAndCreatedAtGreaterThanEqual(any(), any(), any()))
                .willReturn(0L);
        given(repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_CHAT), any(), any(LocalDateTime.class)))
                .willReturn(30L);

        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkChat(GUEST_ID, IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkChat(OTHER_GUEST_ID, IP, null));
    }

    @Test
    void chatWithoutGuestIdUsesIpOnlyLimit() {
        given(repository.countByKindAndIpHashAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_CHAT), any(), any(LocalDateTime.class)))
                .willReturn(9L, 10L);

        assertEquals(QuotaStatus.ALLOWED, service.checkChat(null, IP, null));
        assertEquals(QuotaStatus.GUEST_LIMIT, service.checkChat(null, IP, null));
    }

    @Test
    void chatConnectedUserBlockedAtFortyMessages() {
        given(repository.countByKindAndUserIdAndCreatedAtGreaterThanEqual(
                eq(AssistantQuotaService.KIND_CHAT), eq(7L), any(LocalDateTime.class)))
                .willReturn(39L, 40L);

        assertEquals(QuotaStatus.ALLOWED, service.checkChat(GUEST_ID, IP, 7L));
        assertEquals(QuotaStatus.USER_LIMIT, service.checkChat(GUEST_ID, IP, 7L));
    }

    @Test
    void recordStoresHashedIdentifiersAndKind() {
        service.recordDebrief(GUEST_ID, IP, null, 42L);

        ArgumentCaptor<GuestAssistantUsage> captor = ArgumentCaptor.forClass(GuestAssistantUsage.class);
        verify(repository).save(captor.capture());
        GuestAssistantUsage saved = captor.getValue();
        assertEquals(AssistantQuotaService.KIND_DEBRIEF, saved.getKind());
        assertEquals(64, saved.getGuestIdHash().length());
        assertNotEquals(GUEST_ID, saved.getGuestIdHash());
        assertFalse(saved.getGuestIdHash().contains(GUEST_ID));
        assertEquals(64, saved.getIpHash().length());
        assertNotEquals(IP, saved.getIpHash());
        assertFalse(saved.getIpHash().contains(IP));
        assertEquals(42L, saved.getSimulationId());
        assertEquals(null, saved.getUserId());

        service.recordChat(GUEST_ID, IP, 7L);

        verify(repository, times(2)).save(captor.capture());
        GuestAssistantUsage chatUsage = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertEquals(AssistantQuotaService.KIND_CHAT, chatUsage.getKind());
        assertEquals(7L, chatUsage.getUserId());
        assertEquals(null, chatUsage.getSimulationId());
        assertNotNull(chatUsage.getGuestIdHash());
    }

    @Test
    void sameInputWithTwoDifferentSecretsGivesTwoDifferentHashes() {
        GuestAssistantUsageRepository firstRepository = mock(GuestAssistantUsageRepository.class);
        GuestAssistantUsageRepository secondRepository = mock(GuestAssistantUsageRepository.class);
        AssistantQuotaService first = newService(firstRepository, "secret-a");
        AssistantQuotaService second = newService(secondRepository, "secret-b");

        first.recordDebrief(GUEST_ID, IP, null, 1L);
        second.recordDebrief(GUEST_ID, IP, null, 1L);

        ArgumentCaptor<GuestAssistantUsage> firstCaptor = ArgumentCaptor.forClass(GuestAssistantUsage.class);
        ArgumentCaptor<GuestAssistantUsage> secondCaptor = ArgumentCaptor.forClass(GuestAssistantUsage.class);
        verify(firstRepository).save(firstCaptor.capture());
        verify(secondRepository).save(secondCaptor.capture());
        assertNotEquals(firstCaptor.getValue().getGuestIdHash(), secondCaptor.getValue().getGuestIdHash());
        assertNotEquals(firstCaptor.getValue().getIpHash(), secondCaptor.getValue().getIpHash());
    }
}
