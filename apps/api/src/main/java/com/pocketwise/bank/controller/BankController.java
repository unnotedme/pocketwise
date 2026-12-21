package com.pocketwise.bank.controller;

import com.pocketwise.bank.dto.BankDtos.BankStatusResponse;
import com.pocketwise.bank.dto.BankDtos.ConnectRequest;
import com.pocketwise.bank.dto.BankDtos.ConnectionResponse;
import com.pocketwise.bank.dto.BankDtos.LinkTokenRequest;
import com.pocketwise.bank.dto.BankDtos.LinkTokenResponse;
import com.pocketwise.bank.dto.BankDtos.SyncResponse;
import com.pocketwise.bank.service.BankConnectionService;
import com.pocketwise.common.web.ClientInfo;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/bank")
@Tag(name = "Bank connections")
public class BankController {

    private final BankConnectionService service;

    public BankController(BankConnectionService service) {
        this.service = service;
    }

    @GetMapping("/status")
    @Operation(summary = "Whether bank linking is available, and through which provider")
    public BankStatusResponse status() {
        return service.status(CurrentUser.id());
    }

    @PostMapping("/link-token")
    @Operation(summary = "Start the provider's sign-in UI (with connectionId: repair an existing connection)")
    public LinkTokenResponse linkToken(@RequestBody(required = false) LinkTokenRequest body) {
        return service.linkToken(CurrentUser.id(), body == null ? null : body.connectionId());
    }

    @GetMapping("/connections")
    public List<ConnectionResponse> list() {
        return service.list(CurrentUser.id());
    }

    @PostMapping("/connections")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Exchange the provider's one-time public token and import accounts")
    public ConnectionResponse connect(@Valid @RequestBody ConnectRequest body, HttpServletRequest request) {
        return service.connect(CurrentUser.id(), body.publicToken(), ClientInfo.ip(request));
    }

    @PostMapping("/connections/{id}/sync")
    public SyncResponse sync(@PathVariable UUID id) {
        return service.syncNow(CurrentUser.id(), id);
    }

    @PostMapping("/connections/{id}/reconnect")
    @Operation(summary = "Call after the user finished the provider's update-mode sign-in")
    public ConnectionResponse reconnect(@PathVariable UUID id, HttpServletRequest request) {
        return service.reconnected(CurrentUser.id(), id, ClientInfo.ip(request));
    }

    @DeleteMapping("/connections/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Disconnect: revoke access and forget the token. Accounts stay as manual accounts")
    public void disconnect(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean deleteImported,
            HttpServletRequest request) {
        service.disconnect(CurrentUser.id(), id, deleteImported, ClientInfo.ip(request));
    }

    @PostMapping("/connections/{id}/mock/{action}")
    @Operation(summary = "Development mock only: new-activity or require-login (404 with a real provider)")
    public SyncResponse mock(@PathVariable UUID id, @PathVariable String action) {
        return service.mockAction(CurrentUser.id(), id, action);
    }
}
