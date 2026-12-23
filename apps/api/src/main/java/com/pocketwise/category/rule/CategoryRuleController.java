package com.pocketwise.category.rule;

import com.pocketwise.category.rule.CategoryRuleDtos.CategoryRuleRequest;
import com.pocketwise.category.rule.CategoryRuleDtos.CategoryRuleResponse;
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
@RequestMapping("/api/v1/category-rules")
@Tag(name = "Category rules")
public class CategoryRuleController {

    private final CategoryRuleService service;

    public CategoryRuleController(CategoryRuleService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Your category rules")
    public List<CategoryRuleResponse> list() {
        return service.list(CurrentUser.id());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a rule; optionally categorize matching uncategorized transactions now")
    public CategoryRuleResponse create(@Valid @RequestBody CategoryRuleRequest body) {
        return service.create(CurrentUser.id(), body);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change a rule's text or category")
    public CategoryRuleResponse update(@PathVariable UUID id, @Valid @RequestBody CategoryRuleRequest body) {
        return service.update(CurrentUser.id(), id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a rule (transactions it categorized keep their category)")
    public void delete(@PathVariable UUID id) {
        service.delete(CurrentUser.id(), id);
    }
}
