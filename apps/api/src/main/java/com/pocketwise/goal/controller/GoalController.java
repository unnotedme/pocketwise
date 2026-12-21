package com.pocketwise.goal.controller;

import com.pocketwise.goal.dto.GoalDtos.ContributionRequest;
import com.pocketwise.goal.dto.GoalDtos.GoalRequest;
import com.pocketwise.goal.dto.GoalDtos.GoalResponse;
import com.pocketwise.goal.service.GoalService;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Savings goals")
public class GoalController {

    private final GoalService service;

    public GoalController(GoalService service) {
        this.service = service;
    }

    @GetMapping("/savings-goals")
    @Operation(summary = "Your personal goals and your household's, with progress")
    public List<GoalResponse> list() {
        return service.list(CurrentUser.id());
    }

    @PostMapping("/savings-goals")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a savings goal")
    public GoalResponse create(@Valid @RequestBody GoalRequest body) {
        return service.create(CurrentUser.id(), body);
    }

    @PutMapping("/savings-goals/{id}")
    @Operation(summary = "Change a goal (household goals: any member)")
    public GoalResponse update(@PathVariable UUID id, @Valid @RequestBody GoalRequest body) {
        return service.update(CurrentUser.id(), id, body);
    }

    @DeleteMapping("/savings-goals/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Archive a goal (its history is kept)")
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }

    @PostMapping("/savings-goals/{id}/contributions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record money put toward a goal (negative for a withdrawal)")
    public GoalResponse contribute(@PathVariable UUID id, @Valid @RequestBody ContributionRequest body) {
        return service.contribute(CurrentUser.id(), id, body);
    }

    @DeleteMapping("/savings-contributions/{id}")
    @Operation(summary = "Remove a contribution you recorded")
    public GoalResponse deleteContribution(@PathVariable UUID id) {
        return service.deleteContribution(CurrentUser.id(), id);
    }
}
