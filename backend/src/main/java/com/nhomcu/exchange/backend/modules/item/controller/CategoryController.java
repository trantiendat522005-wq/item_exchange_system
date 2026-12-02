package com.nhomcu.exchange.backend.modules.item.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nhomcu.exchange.backend.common.ApiResponse;
import com.nhomcu.exchange.backend.modules.item.model.Category;
import com.nhomcu.exchange.backend.modules.item.repository.CategoryRepository;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryRepository categoryRepository;

    public CategoryController(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    /** Lấy danh mục còn hoạt động để người dùng chọn khi đăng tin. */
    @GetMapping
    public ResponseEntity<ApiResponse<List<Category>>> getActiveCategories() {
        return ResponseEntity.ok(ApiResponse.success(
                categoryRepository.findByIsActiveTrueOrderByCategoryNameAsc(),
                "Lấy danh mục thành công."
        ));
    }
}
