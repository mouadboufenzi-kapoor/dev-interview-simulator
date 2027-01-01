package com.interview.simulator.user.account;

import com.interview.simulator.exception.ApiException;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserRole;
import com.interview.simulator.user.service.UserResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private UserResolver userResolver;
    @Mock
    private AccountStore accountStore;

    private AccountService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new AccountService(userResolver, accountStore);
        user = new User("lea", "lea@example.invalid");
        ReflectionTestUtils.setField(user, "id", 42L);
    }

    @Test
    void guestCannotReadOrDelete() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.empty());
        ApiException read = assertThrows(ApiException.class, service::account);
        ApiException delete = assertThrows(ApiException.class, () -> service.delete(new AccountDeletionRequest("SUPPRIMER")));
        assertEquals(HttpStatus.UNAUTHORIZED, read.getStatus());
        assertEquals(HttpStatus.UNAUTHORIZED, delete.getStatus());
        verify(accountStore, never()).deleteEverything(anyLong());
    }

    @Test
    void sharedGuestAccountIsNeverTreatedAsAnAccount() {
        User guest = new User(UserResolver.GUEST_USERNAME, "dev@example.com");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(guest));
        assertThrows(ApiException.class, () -> service.delete(new AccountDeletionRequest("SUPPRIMER")));
        verify(accountStore, never()).deleteEverything(anyLong());
    }

    @Test
    void wrongConfirmationIsRejected() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        for (AccountDeletionRequest request : new AccountDeletionRequest[] {null, new AccountDeletionRequest(null), new AccountDeletionRequest("oui")}) {
            ApiException error = assertThrows(ApiException.class, () -> service.delete(request));
            assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        }
        verify(accountStore, never()).deleteEverything(anyLong());
    }

    @Test
    void adminAccountIsProtected() {
        user.setRole(UserRole.ADMIN);
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        ApiException error = assertThrows(ApiException.class, () -> service.delete(new AccountDeletionRequest("SUPPRIMER")));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        verify(accountStore, never()).deleteEverything(anyLong());
    }

    @Test
    void confirmedDeletionErasesEverything() {
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        service.delete(new AccountDeletionRequest(" supprimer "));
        verify(accountStore).deleteEverything(42L);
    }

    @Test
    void accountSummaryTellsHowTheUserSignsIn() {
        user.setGoogleSub("google-123");
        when(userResolver.currentAuthenticatedOrNull()).thenReturn(Optional.of(user));
        when(accountStore.completedSimulations(42L)).thenReturn(7L);
        when(accountStore.profiles(42L)).thenReturn(List.of(new AccountResponse.AccountProfile("DEVELOPER", "Développeur", true)));
        AccountResponse response = service.account();
        assertEquals("GOOGLE", response.signInMethod());
        assertEquals(7L, response.completedSimulations());
        assertEquals(1, response.profiles().size());
    }
}
