package com.DryFruitHouse.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import com.DryFruitHouse.service.CategoryService;
import com.DryFruitHouse.service.OrderService;
import com.DryFruitHouse.service.ProductService;

import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final CategoryService categoryService;
    private final ProductService productService;
    private final OrderService orderService;

    @GetMapping({"", "/", "/dashboard"})
    public String dashboard(Model model) {
        model.addAttribute("categoryCount", categoryService.getAllCategories().size());
        model.addAttribute("productCount", productService.getAllProducts().size());
        model.addAttribute("orderCount", orderService.getTotalOrderCount());
        return "admin/dashboard";
    }
}
