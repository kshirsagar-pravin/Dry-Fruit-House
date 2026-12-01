package com.DryFruitHouse.controller;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.DryFruitHouse.dto.CategoryForm;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.service.CategoryService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/admin/categories")
@RequiredArgsConstructor
public class AdminCategoryController {

    private final CategoryService categoryService;

    @GetMapping
    public String listCategories(Model model) {
        List<Category> categories = categoryService.getAllCategories();
        model.addAttribute("categories", categories);
        model.addAttribute("productCounts", categoryService.getProductCountsByCategory(categories));
        return "admin/category-list";
    }

    @GetMapping("/new")
    public String showCreateForm(Model model) {
        model.addAttribute("categoryForm", new CategoryForm());
        model.addAttribute("isEdit", false);
        return "admin/category-form";
    }

    @PostMapping("/new")
    public String createCategory(
            @Valid @ModelAttribute("categoryForm") CategoryForm categoryForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {

        if (bindingResult.hasErrors()) {
            model.addAttribute("isEdit", false);
            return "admin/category-form";
        }

        try {
            categoryService.createCategory(categoryForm);
            redirectAttributes.addFlashAttribute("successMessage", "Category created successfully.");
            return "redirect:/admin/categories";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("isEdit", false);
            return "admin/category-form";
        }
    }

    @GetMapping("/edit/{id}")
    public String showEditForm(@PathVariable("id") Long categoryId, Model model) {
        Category category = categoryService.getCategoryById(categoryId);

        CategoryForm form = new CategoryForm();
        form.setCategoryId(category.getCategoryId());
        form.setCategoryName(category.getCategoryName());
        form.setDescription(category.getDescription());
        form.setCategoryImage(category.getCategoryImage());
        form.setIsActive(category.getIsActive());

        model.addAttribute("categoryForm", form);
        model.addAttribute("isEdit", true);
        return "admin/category-form";
    }

    @PostMapping("/edit/{id}")
    public String updateCategory(
            @PathVariable("id") Long categoryId,
            @Valid @ModelAttribute("categoryForm") CategoryForm categoryForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {

        categoryForm.setCategoryId(categoryId);
        if (bindingResult.hasErrors()) {
            model.addAttribute("isEdit", true);
            return "admin/category-form";
        }

        try {
            categoryService.updateCategory(categoryId, categoryForm);
            redirectAttributes.addFlashAttribute("successMessage", "Category updated successfully.");
            return "redirect:/admin/categories";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("isEdit", true);
            return "admin/category-form";
        }
    }

    @PostMapping("/delete/{id}")
    public String deleteCategory(
            @PathVariable("id") Long categoryId,
            RedirectAttributes redirectAttributes) {

        try {
            categoryService.deleteCategory(categoryId);
            redirectAttributes.addFlashAttribute("successMessage", "Category deleted successfully.");
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/categories";
    }
}
