package com.DryFruitHouse.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.DryFruitHouse.entity.Category;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    Optional<Category> findByCategoryName(String categoryName);

    Optional<Category> findByCategoryNameIgnoreCase(String categoryName);

    List<Category> findByIsActiveTrue();

    List<Category> findByIsActiveTrueOrderByCategoryNameAsc();

    List<Category> findAllByOrderByCategoryIdAsc();
}
