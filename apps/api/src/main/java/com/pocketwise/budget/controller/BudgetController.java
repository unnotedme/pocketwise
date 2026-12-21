package com.pocketwise.budget.controller;

import com.pocketwise.budget.dto.BudgetDtos.BudgetRequest;
import com.pocketwise.budget.dto.BudgetDtos.BudgetResponse;
import com.pocketwise.budget.service.BudgetService;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.YearMonth;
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
@RequestMapping("/api/v1/budgets")
@Tag(name = "Budgets")
public class BudgetController {

    private final BudgetService service;

    public BudgetController(BudgetService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Personal and household budgets with progress for a month (YYYY-MM, default this month)")
    public List<BudgetResponse> list(@RequestParam(required = false) YearMonth month) {
        return service.list(CurrentUser.id(), month);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a monthly budget (overall or for one expense category)")
    public BudgetResponse create(@Valid @RequestBody BudgetRequest body) {
        return service.create(CurrentUser.id(), body);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change a budget (household budgets: any member)")
    public BudgetResponse update(@PathVariable UUID id, @Valid @RequestBody BudgetRequest body) {
        return service.update(CurrentUser.id(), id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a budget")
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }
}
