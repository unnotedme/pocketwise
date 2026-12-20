package com.pocketwise.income.controller;

import com.pocketwise.income.dto.IncomeOccurrenceResponse;
import com.pocketwise.income.dto.IncomeSourceRequest;
import com.pocketwise.income.dto.IncomeSourceResponse;
import com.pocketwise.income.dto.ReceiveIncomeRequest;
import com.pocketwise.income.service.IncomeService;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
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
@RequestMapping("/api/v1")
@Tag(name = "Income")
public class IncomeController {

    private final IncomeService service;

    public IncomeController(IncomeService service) {
        this.service = service;
    }

    @GetMapping("/income-sources")
    @Operation(summary = "Income sources with their next expected payday")
    public List<IncomeSourceResponse> list() {
        return service.list(CurrentUser.id());
    }

    @PostMapping("/income-sources")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add an income source and its pay schedule")
    public IncomeSourceResponse create(@Valid @RequestBody IncomeSourceRequest body) {
        return service.create(CurrentUser.id(), body);
    }

    @PutMapping("/income-sources/{id}")
    @Operation(summary = "Update an income source (future unconfirmed paydays follow the new schedule)")
    public IncomeSourceResponse update(@PathVariable UUID id, @Valid @RequestBody IncomeSourceRequest body) {
        return service.update(CurrentUser.id(), id, body);
    }

    @DeleteMapping("/income-sources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an income source (received paydays are kept as history)")
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }

    @GetMapping("/income-occurrences")
    @Operation(summary = "Scheduled paydays in a date range (at most 400 days)")
    public List<IncomeOccurrenceResponse> occurrences(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.occurrences(CurrentUser.id(), from, to);
    }

    @PostMapping("/income-occurrences/{id}/receive")
    @Operation(summary = "Confirm a payday arrived (records an income transaction by default)")
    public IncomeOccurrenceResponse receive(@PathVariable UUID id, @Valid @RequestBody(required = false) ReceiveIncomeRequest body) {
        return service.receive(CurrentUser.id(), id, body == null ? new ReceiveIncomeRequest(null, null, null, null) : body);
    }

    @PostMapping("/income-occurrences/{id}/miss")
    @Operation(summary = "Mark a payday as not received")
    public IncomeOccurrenceResponse miss(@PathVariable UUID id) {
        return service.markMissed(CurrentUser.id(), id);
    }

    @PostMapping("/income-occurrences/{id}/reset")
    @Operation(summary = "Undo: back to expected (removes the transaction recorded on confirmation)")
    public IncomeOccurrenceResponse reset(@PathVariable UUID id) {
        return service.reset(CurrentUser.id(), id);
    }
}
