package com.DryFruitHouse.service;

import java.util.List;
import java.util.Map;

import com.DryFruitHouse.dto.CategoryForm;
import com.DryFruitHouse.entity.Category;

public interface CategoryService {

    List<Category> getAllCategories();

    List<Category> getActiveCategories();

    Category getCategoryById(Long categoryId);

    Map<Long, Long> getProductCountsByCategory(List<Category> categories);

    Category createCategory(CategoryForm form);

    Category updateCategory(Long categoryId, CategoryForm form);

    void deleteCategory(Long categoryId);
}
