package com.nhomcu.exchange.backend.modules.item.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nhomcu.exchange.backend.modules.item.model.Category;
import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Integer> {

    List<Category> findByIsActiveTrueOrderByCategoryNameAsc();
}