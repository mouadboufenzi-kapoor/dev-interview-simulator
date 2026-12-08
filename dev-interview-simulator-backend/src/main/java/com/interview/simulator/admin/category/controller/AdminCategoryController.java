package com.interview.simulator.admin.category.controller;

import com.interview.simulator.admin.category.dto.AdminCategoryRequest;
import com.interview.simulator.admin.category.dto.AdminCategoryResponse;
import com.interview.simulator.admin.category.service.AdminCategoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/admin/categories")
public class AdminCategoryController {

    private final AdminCategoryService adminCategoryService;

    public AdminCategoryController(AdminCategoryService adminCategoryService) {
        this.adminCategoryService = adminCategoryService;
    }

    @GetMapping
    public List<AdminCategoryResponse> getAllCategories() {
        return adminCategoryService.getAllCategories();
    }

    @PostMapping
    public ResponseEntity<AdminCategoryResponse> create(
            @Valid @RequestBody AdminCategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminCategoryService.create(request));
    }

    @PutMapping("/{id}")
    public AdminCategoryResponse update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody AdminCategoryRequest request) {
        return adminCategoryService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable @Positive Long id) {
        adminCategoryService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
