package com.interview.simulator.user.account;

import java.time.LocalDate;
import java.util.List;

public record AccountResponse(
        String username,
        String email,
        String pictureUrl,
        String signInMethod,
        LocalDate memberSince,
        long completedSimulations,
        List<AccountProfile> profiles) {

    public record AccountProfile(String code, String name, boolean active) {
    }
}
