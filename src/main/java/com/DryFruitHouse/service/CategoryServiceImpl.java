package com.DryFruitHouse.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.dto.CategoryForm;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    @Override
    @Transactional(readOnly = true)
    public List<Category> getAllCategories() {
        return categoryRepository.findAllByOrderByCategoryIdAsc();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Category> getActiveCategories() {
        return categoryRepository.findByIsActiveTrueOrderByCategoryNameAsc();
    }

    @Override
    @Transactional(readOnly = true)
    public Category getCategoryById(Long categoryId) {
        if (categoryId == null || categoryId <= 0) {
            throw new ResourceNotFoundException("Category not found.");
        }
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found with ID: " + categoryId));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> getProductCountsByCategory(List<Category> categories) {
        Map<Long, Long> counts = new LinkedHashMap<>();
        if (categories == null) {
            return counts;
        }
        for (Category category : categories) {
            long count = productRepository.countByCategoryCategoryId(category.getCategoryId());
            counts.put(category.getCategoryId(), count);
        }
        return counts;
    }

    @Override
    @Transactional
    public Category createCategory(CategoryForm form) {
        if (form == null || form.getCategoryName() == null || form.getCategoryName().isBlank()) {
            throw new IllegalArgumentException("Category name is required.");
        }

        String trimmedName = form.getCategoryName().trim();
        Optional<Category> existing = categoryRepository.findByCategoryNameIgnoreCase(trimmedName);
        if (existing.isPresent()) {
            throw new IllegalArgumentException("A category named '" + trimmedName + "' already exists.");
        }

        Category category = new Category();
        category.setCategoryName(trimmedName);
        category.setDescription(trimToNull(form.getDescription()));
        category.setCategoryImage(trimToNull(form.getCategoryImage()));
        category.setIsActive(form.getIsActive() != null ? form.getIsActive() : Boolean.TRUE);
        return categoryRepository.save(category);
    }

    @Override
    @Transactional
    public Category updateCategory(Long categoryId, CategoryForm form) {
        Category existingCategory = getCategoryById(categoryId);

        if (form == null || form.getCategoryName() == null || form.getCategoryName().isBlank()) {
            throw new IllegalArgumentException("Category name is required.");
        }

        String trimmedName = form.getCategoryName().trim();
        Optional<Category> duplicate = categoryRepository.findByCategoryNameIgnoreCase(trimmedName);
        if (duplicate.isPresent() && !duplicate.get().getCategoryId().equals(categoryId)) {
            throw new IllegalArgumentException("Another category named '" + trimmedName + "' already exists.");
        }

        existingCategory.setCategoryName(trimmedName);
        existingCategory.setDescription(trimToNull(form.getDescription()));
        existingCategory.setCategoryImage(trimToNull(form.getCategoryImage()));
        existingCategory.setIsActive(form.getIsActive() != null ? form.getIsActive() : Boolean.TRUE);
        return categoryRepository.save(existingCategory);
    }

    @Override
    @Transactional
    public void deleteCategory(Long categoryId) {
        Category category = getCategoryById(categoryId);

        long productCount = productRepository.countByCategoryCategoryId(category.getCategoryId());
        if (productCount > 0) {
            throw new IllegalStateException(
                    "Cannot delete category '" + category.getCategoryName()
                            + "' because " + productCount + " product(s) are assigned to it. "
                            + "Please reassign or remove those products first, or mark the category inactive.");
        }

        categoryRepository.delete(category);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
