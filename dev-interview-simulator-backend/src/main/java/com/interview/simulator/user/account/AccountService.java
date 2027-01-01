package com.interview.simulator.user.account;

import com.interview.simulator.exception.ApiException;
import com.interview.simulator.user.entity.User;
import com.interview.simulator.user.entity.UserRole;
import com.interview.simulator.user.service.UserResolver;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    public static final String CONFIRMATION_WORD = "SUPPRIMER";

    private final UserResolver userResolver;
    private final AccountStore accountStore;

    public AccountService(UserResolver userResolver, AccountStore accountStore) {
        this.userResolver = userResolver;
        this.accountStore = accountStore;
    }

    @Transactional(readOnly = true)
    public AccountResponse account() {
        User user = currentUser();
        return new AccountResponse(
                user.getUsername(),
                user.getEmail(),
                user.getPictureUrl(),
                user.getGoogleSub() != null ? "GOOGLE" : "PASSWORD",
                user.getCreatedAt() == null ? null : user.getCreatedAt().toLocalDate(),
                accountStore.completedSimulations(user.getId()),
                accountStore.profiles(user.getId()));
    }

    @Transactional
    public void delete(AccountDeletionRequest request) {
        User user = currentUser();
        if (request == null || request.confirmation() == null
                || !CONFIRMATION_WORD.equals(request.confirmation().trim().toUpperCase())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Écris SUPPRIMER pour confirmer.");
        }
        if (user.getRole() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Un compte administrateur ne peut pas être supprimé ici.");
        }
        accountStore.deleteEverything(user.getId());
    }

    private User currentUser() {
        return userResolver.currentAuthenticatedOrNull()
                .filter(user -> !UserResolver.GUEST_USERNAME.equals(user.getUsername()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Connecte-toi pour gérer ton compte."));
    }
}
