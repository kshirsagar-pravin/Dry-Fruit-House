package com.DryFruitHouse.service;

import java.util.List;

import com.DryFruitHouse.dto.ProductForm;
import com.DryFruitHouse.entity.Product;

public interface ProductService {

    List<Product> getAllProducts();

    List<Product> getActiveProducts();

    List<Product> getFeaturedProducts(int limit);

    List<Product> getActiveProductsByCategoryAndKeyword(Long categoryId, String keyword);

    List<Product> getActiveProductsByCategoryAndKeyword(Long categoryId, String keyword, String sort);

    Product getProductById(Long productId);

    Product getActiveProductById(Long productId);

    Product createProduct(ProductForm form);

    Product updateProduct(Long productId, ProductForm form);

    void deleteProduct(Long productId);
}
