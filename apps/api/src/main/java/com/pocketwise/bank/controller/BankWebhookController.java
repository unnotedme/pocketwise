package com.pocketwise.bank.controller;

import com.pocketwise.bank.service.BankWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoint for provider webhooks. Authenticity comes from the provider's signature, checked on the raw body. */
@RestController
@Tag(name = "Webhooks")
public class BankWebhookController {

    private final BankWebhookService service;

    public BankWebhookController(BankWebhookService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/webhooks/{provider}")
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Provider webhook (signature-verified, idempotent)")
    public void receive(@PathVariable String provider, @RequestBody String rawBody, HttpServletRequest request) {
        Map<String, String> headers = new HashMap<>();
        for (String name : Collections.list(request.getHeaderNames())) {
            headers.put(name.toLowerCase(), request.getHeader(name));
        }
        service.handle(provider, rawBody, headers);
    }
}
