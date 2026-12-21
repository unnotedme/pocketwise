package com.pocketwise.bill.controller;

import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.bill.dto.BillRequest;
import com.pocketwise.bill.dto.BillResponse;
import com.pocketwise.bill.dto.PayBillRequest;
import com.pocketwise.bill.dto.UpdateOccurrenceRequest;
import com.pocketwise.bill.service.BillService;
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
import org.springframework.web.bind.annotation.PatchMapping;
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
@Tag(name = "Bills")
public class BillController {

    private final BillService service;

    public BillController(BillService service) {
        this.service = service;
    }

    @GetMapping("/bills")
    @Operation(summary = "Bills with their next due date (scope=HOUSEHOLD: every member's shared bills)")
    public List<BillResponse> list(@RequestParam(defaultValue = "MINE") Scope scope) {
        return service.list(CurrentUser.id(), scope == Scope.HOUSEHOLD);
    }

    public enum Scope {
        MINE,
        HOUSEHOLD
    }

    @PostMapping("/bills")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a bill and its schedule")
    public BillResponse create(@Valid @RequestBody BillRequest body) {
        return service.create(CurrentUser.id(), body);
    }

    @PutMapping("/bills/{id}")
    @Operation(summary = "Update a bill (future unpaid due dates follow the new schedule and amount)")
    public BillResponse update(@PathVariable UUID id, @Valid @RequestBody BillRequest body) {
        return service.update(CurrentUser.id(), id, body);
    }

    @PostMapping("/bills/{id}/cancel")
    @Operation(summary = "Stop a bill (no more future due dates)")
    public BillResponse cancel(@PathVariable UUID id) {
        return service.setActive(CurrentUser.id(), id, false);
    }

    @PostMapping("/bills/{id}/reactivate")
    @Operation(summary = "Resume a cancelled bill")
    public BillResponse reactivate(@PathVariable UUID id) {
        return service.setActive(CurrentUser.id(), id, true);
    }

    @DeleteMapping("/bills/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a bill (paid due dates are kept as history)")
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }

    @GetMapping("/bill-occurrences")
    @Operation(summary = "Due dates in a range (at most 400 days), with derived status and payments. MINE: bills you "
            + "own or are responsible for; HOUSEHOLD: all shared bills")
    public List<BillOccurrenceResponse> occurrences(@RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(defaultValue = "MINE") Scope scope) {
        return service.occurrences(CurrentUser.id(), from, to, scope == Scope.HOUSEHOLD);
    }

    @PatchMapping("/bill-occurrences/{id}")
    @Operation(summary = "Change one due date's amount (variable bills)")
    public BillOccurrenceResponse changeAmount(@PathVariable UUID id, @Valid @RequestBody UpdateOccurrenceRequest body) {
        return service.changeAmount(CurrentUser.id(), id, body.amount());
    }

    @PostMapping("/bill-occurrences/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record a full or partial payment (records an expense transaction by default). "
            + "Any household member may pay a shared bill.")
    public BillOccurrenceResponse pay(@PathVariable UUID id, @Valid @RequestBody(required = false) PayBillRequest body) {
        return service.pay(CurrentUser.id(), id, body == null ? new PayBillRequest(null, null, null, null) : body);
    }

    @DeleteMapping("/bill-payments/{id}")
    @Operation(summary = "Undo a payment (removes the transaction recorded with it)")
    public BillOccurrenceResponse deletePayment(@PathVariable UUID id) {
        return service.deletePayment(CurrentUser.id(), id);
    }

    @PostMapping("/bill-occurrences/{id}/skip")
    @Operation(summary = "Skip this due date (e.g. a month with no charge)")
    public BillOccurrenceResponse skip(@PathVariable UUID id) {
        return service.skip(CurrentUser.id(), id, true);
    }

    @PostMapping("/bill-occurrences/{id}/unskip")
    @Operation(summary = "Undo a skip")
    public BillOccurrenceResponse unskip(@PathVariable UUID id) {
        return service.skip(CurrentUser.id(), id, false);
    }
}
