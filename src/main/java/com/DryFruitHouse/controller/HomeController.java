package com.DryFruitHouse.controller;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.DryFruitHouse.service.CategoryService;
import com.DryFruitHouse.service.ProductService;

import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class HomeController {

    private static final int FEATURED_PRODUCTS_LIMIT = 8;

    private final DataSource dataSource;
    private final CategoryService categoryService;
    private final ProductService productService;

    @GetMapping({"/", "/home"})
    public String home(Model model) {
        model.addAttribute("categories", categoryService.getActiveCategories());
        model.addAttribute("featuredProducts", productService.getFeaturedProducts(FEATURED_PRODUCTS_LIMIT));
        return "home";
    }

    @GetMapping("/health")
    @ResponseBody
    public String health() {
        String connectedDatabase = getConnectedDatabaseName();
        if (connectedDatabase == null) {
            return "ERROR - Database connection failed";
        }
        return "OK - Connected to database: " + connectedDatabase;
    }

    private String getConnectedDatabaseName() {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT current_database()")) {

            if (resultSet.next()) {
                return resultSet.getString(1);
            }
        } catch (SQLException ex) {
            return null;
        }
        return null;
    }
}
