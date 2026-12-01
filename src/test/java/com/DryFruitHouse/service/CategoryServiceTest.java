package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.DryFruitHouse.dto.CategoryForm;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private CategoryServiceImpl categoryService;

    @Test
    void createCategorySavesTrimmedUniqueCategory() {
        CategoryForm form = new CategoryForm();
        form.setCategoryName("  Dry Fruits  ");
        form.setDescription("Premium nuts");
        form.setIsActive(true);

        when(categoryRepository.findByCategoryNameIgnoreCase("Dry Fruits")).thenReturn(Optional.empty());
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> {
            Category c = inv.getArgument(0);
            c.setCategoryId(1L);
            return c;
        });

        Category saved = categoryService.createCategory(form);

        assertThat(saved.getCategoryId()).isEqualTo(1L);
        assertThat(saved.getCategoryName()).isEqualTo("Dry Fruits");
        assertThat(saved.getIsActive()).isTrue();
    }

    @Test
    void createDuplicateCategoryThrowsException() {
        CategoryForm form = new CategoryForm();
        form.setCategoryName("Almonds");

        Category existing = new Category("Almonds", null, null);
        existing.setCategoryId(2L);

        when(categoryRepository.findByCategoryNameIgnoreCase("Almonds")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> categoryService.createCategory(form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");

        verify(categoryRepository, never()).save(any());
    }

    @Test
    void updateCategoryAllowsKeepingSameName() {
        Category existing = new Category("Cashews", "Old desc", null);
        existing.setCategoryId(3L);

        CategoryForm form = new CategoryForm();
        form.setCategoryName("Cashews");
        form.setDescription("Updated desc");
        form.setIsActive(true);

        when(categoryRepository.findById(3L)).thenReturn(Optional.of(existing));
        when(categoryRepository.findByCategoryNameIgnoreCase("Cashews")).thenReturn(Optional.of(existing));
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        Category updated = categoryService.updateCategory(3L, form);
        assertThat(updated.getDescription()).isEqualTo("Updated desc");
    }

    @Test
    void deleteCategoryBlockedWhenProductsExist() {
        Category category = new Category("Nuts", null, null);
        category.setCategoryId(4L);

        when(categoryRepository.findById(4L)).thenReturn(Optional.of(category));
        when(productRepository.countByCategoryCategoryId(4L)).thenReturn(3L);

        assertThatThrownBy(() -> categoryService.deleteCategory(4L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("3 product(s)");

        verify(categoryRepository, never()).delete(any());
    }

    @Test
    void deleteCategorySucceedsWhenEmpty() {
        Category category = new Category("EmptyCat", null, null);
        category.setCategoryId(5L);

        when(categoryRepository.findById(5L)).thenReturn(Optional.of(category));
        when(productRepository.countByCategoryCategoryId(5L)).thenReturn(0L);

        categoryService.deleteCategory(5L);

        verify(categoryRepository).delete(category);
    }

    @Test
    void getCategoryByIdMissingThrowsNotFound() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.getCategoryById(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
