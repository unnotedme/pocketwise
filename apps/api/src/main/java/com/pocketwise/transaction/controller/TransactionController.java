package com.pocketwise.transaction.controller;

import com.pocketwise.common.web.PageResponse;
import com.pocketwise.security.CurrentUser;
import com.pocketwise.transaction.dto.TransactionFilter;
import com.pocketwise.transaction.dto.TransactionRequest;
import com.pocketwise.transaction.dto.TransactionResponse;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Transactions")
public class TransactionController {

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List transactions, newest first, with optional filters (scope=HOUSEHOLD: shared ones)")
    public PageResponse<TransactionResponse> list(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) TransactionDirection direction,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean uncategorized,
            @RequestParam(defaultValue = "MINE") TransactionFilter.Scope scope,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.list(CurrentUser.id(),
                new TransactionFilter(from, to, accountId, categoryId, direction, q, uncategorized, scope), page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one transaction (yours, or a household member's shared one)")
    public TransactionResponse get(@PathVariable UUID id) {
        return service.get(CurrentUser.id(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a transaction (quick add needs only amount and description)")
    public TransactionResponse create(@Valid @RequestBody TransactionRequest body) {
        return service.create(CurrentUser.id(), body);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a transaction's details")
    public TransactionResponse update(@PathVariable UUID id, @Valid @RequestBody TransactionRequest body) {
        return service.update(CurrentUser.id(), id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a transaction (also undoes a linked bill payment or income confirmation)")
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }
}
