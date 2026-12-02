package com.nhomcu.exchange.backend.modules.item.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nhomcu.exchange.backend.modules.item.model.ItemImage;

public interface ItemImageRepository extends JpaRepository<ItemImage, Long> {

    Optional<ItemImage> findFirstByItemIdOrderByThumbnailDescDisplayOrderAsc(Long itemId);
    long countByItemId(Long itemId);
}
