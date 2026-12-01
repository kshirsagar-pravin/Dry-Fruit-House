package com.DryFruitHouse.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.service.CategoryService;
import com.DryFruitHouse.service.ProductService;

import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;
    private final CategoryService categoryService;

    @GetMapping("/products")
    public String listProducts(
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String sort,
            Model model) {

        String trimmedKeyword = (keyword != null) ? keyword.trim() : "";
        String normalizedSort = normalizeSort(sort);
        Category selectedCategory = null;
        if (categoryId != null && categoryId > 0) {
            selectedCategory = categoryService.getCategoryById(categoryId);
            if (!Boolean.TRUE.equals(selectedCategory.getIsActive())) {
                throw new ResourceNotFoundException("Selected category is currently unavailable.");
            }
        }

        model.addAttribute("categories", categoryService.getActiveCategories());
        model.addAttribute("products",
                productService.getActiveProductsByCategoryAndKeyword(categoryId, trimmedKeyword, normalizedSort));
        model.addAttribute("selectedCategoryId", categoryId);
        model.addAttribute("selectedCategory", selectedCategory);
        model.addAttribute("keyword", trimmedKeyword);
        model.addAttribute("sort", normalizedSort);
        return "product/list";
    }

    private String normalizeSort(String sort) {
        if ("price_asc".equals(sort) || "price_desc".equals(sort)) {
            return sort;
        }
        return "";
    }

    @GetMapping("/products/{id}")
    public String productDetail(@PathVariable("id") Long productId, Model model) {
        Product product = productService.getActiveProductById(productId);
        model.addAttribute("product", product);
        return "product/detail";
    }

    @GetMapping("/categories")
    public String listCategoriesRedirect() {
        return "redirect:/products";
    }

    @GetMapping("/categories/{id}")
    public String categoryProductsRedirect(@PathVariable("id") Long categoryId) {
        return "redirect:/products?categoryId=" + categoryId;
    }
}
