package com.nhomcu.exchange.backend.modules.item.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nhomcu.exchange.backend.modules.item.model.Item;

public interface ItemRepository extends JpaRepository<Item, Long> {
    List<Item> findByStatus(String status);
    List<Item> findByUserId(Long userId);
    List<Item> findByUserIdAndStatus(Long userId, String status);
    long countByStatus(String status);
}