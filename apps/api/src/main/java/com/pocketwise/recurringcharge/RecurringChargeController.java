package com.pocketwise.recurringcharge;

import com.pocketwise.recurringcharge.RecurringChargeService.SuggestionResponse;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/recurring-suggestions")
@Tag(name = "Recurring charges")
public class RecurringChargeController {

    private final RecurringChargeService service;

    public RecurringChargeController(RecurringChargeService service) {
        this.service = service;
    }

    public record DismissRequest(@NotBlank @Size(max = 100) String merchantKey) {}

    @GetMapping
    @Operation(summary = "Repeating charges that look like bills you haven't set up yet")
    public List<SuggestionResponse> list() {
        return service.suggestions(CurrentUser.id());
    }

    @PostMapping("/dismissals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "\"Not a bill\": stop suggesting this merchant")
    public void dismiss(@Valid @RequestBody DismissRequest body) {
        service.dismiss(CurrentUser.id(), body.merchantKey());
    }

    @DeleteMapping("/dismissals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Undo \"Not a bill\"")
    public void restore(@Valid @RequestBody DismissRequest body) {
        service.restore(CurrentUser.id(), body.merchantKey());
    }
}
