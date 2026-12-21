package com.pocketwise.account.controller;

import com.pocketwise.account.dto.AccountResponse;
import com.pocketwise.account.dto.CreateAccountRequest;
import com.pocketwise.account.dto.SetBalanceRequest;
import com.pocketwise.account.dto.UpdateAccountRequest;
import com.pocketwise.account.service.AccountService;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts")
public class AccountController {

    private final AccountService service;

    public AccountController(AccountService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Accounts with current balances (derived for manual accounts, from the bank for linked ones)")
    public List<AccountResponse> list() {
        return service.list(CurrentUser.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a manual account with its current balance")
    public AccountResponse create(@Valid @RequestBody CreateAccountRequest body) {
        return service.create(CurrentUser.id(), body);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Rename, change type, include/exclude from available-to-spend, archive or restore")
    public AccountResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateAccountRequest body) {
        return service.update(CurrentUser.id(), id, body);
    }

    @PutMapping("/{id}/balance")
    @Operation(summary = "Restate the current balance (e.g. after checking the bank)")
    public AccountResponse setBalance(@PathVariable UUID id, @Valid @RequestBody SetBalanceRequest body) {
        return service.setBalance(CurrentUser.id(), id, body.currentBalance());
    }
}
