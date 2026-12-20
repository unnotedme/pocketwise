package com.pocketwise.category.controller;

import com.pocketwise.category.dto.CategoryResponse;
import com.pocketwise.category.dto.CreateCategoryRequest;
import com.pocketwise.category.dto.UpdateCategoryRequest;
import com.pocketwise.category.service.CategoryService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Categories")
public class CategoryController {

    private final CategoryService service;

    public CategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Default and custom categories (archived ones included and flagged)")
    public List<CategoryResponse> list() {
        return service.list(CurrentUser.id()).stream().map(CategoryResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a custom category")
    public CategoryResponse create(@Valid @RequestBody CreateCategoryRequest body) {
        return CategoryResponse.from(service.create(CurrentUser.id(), body));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Rename, restyle, archive or restore a custom category")
    public CategoryResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateCategoryRequest body) {
        return CategoryResponse.from(service.update(CurrentUser.id(), id, body));
    }
}
