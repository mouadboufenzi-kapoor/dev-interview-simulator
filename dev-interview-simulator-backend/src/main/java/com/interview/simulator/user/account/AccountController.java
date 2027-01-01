package com.interview.simulator.user.account;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/account")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public AccountResponse account() {
        return accountService.account();
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(@RequestBody(required = false) AccountDeletionRequest request) {
        accountService.delete(request);
        return ResponseEntity.noContent().build();
    }
}
