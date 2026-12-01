package com.DryFruitHouse.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.dto.ProductForm;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    @Override
    @Transactional(readOnly = true)
    public List<Product> getAllProducts() {
        return productRepository.findAllWithCategory();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Product> getActiveProducts() {
        return productRepository.findActiveWithCategory();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Product> getFeaturedProducts(int limit) {
        List<Product> activeProducts = productRepository.findActiveWithCategory();
        if (limit <= 0 || activeProducts.size() <= limit) {
            return activeProducts;
        }
        return new ArrayList<>(activeProducts.subList(0, limit));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Product> getActiveProductsByCategoryAndKeyword(Long categoryId, String keyword) {
        String trimmedKeyword = (keyword != null) ? keyword.trim() : "";
        boolean hasCategory = categoryId != null && categoryId > 0;
        boolean hasKeyword = !trimmedKeyword.isEmpty();

        if (hasCategory && hasKeyword) {
            return productRepository.searchActiveByCategoryWithCategory(categoryId, trimmedKeyword);
        }
        if (hasCategory) {
            return productRepository.findActiveByCategoryIdWithCategory(categoryId);
        }
        if (hasKeyword) {
            return productRepository.searchActiveWithCategory(trimmedKeyword);
        }
        return productRepository.findActiveWithCategory();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Product> getActiveProductsByCategoryAndKeyword(Long categoryId, String keyword, String sort) {
        List<Product> products = new ArrayList<>(getActiveProductsByCategoryAndKeyword(categoryId, keyword));
        if ("price_asc".equals(sort)) {
            products.sort(Comparator.comparing(Product::getPrice)
                    .thenComparing(Product::getProductId, Comparator.nullsLast(Comparator.reverseOrder())));
        } else if ("price_desc".equals(sort)) {
            products.sort(Comparator.comparing(Product::getPrice, Comparator.reverseOrder())
                    .thenComparing(Product::getProductId, Comparator.nullsLast(Comparator.reverseOrder())));
        }
        return products;
    }

    @Override
    @Transactional(readOnly = true)
    public Product getProductById(Long productId) {
        if (productId == null || productId <= 0) {
            throw new ResourceNotFoundException("Product not found.");
        }
        return productRepository.findByIdWithCategory(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with ID: " + productId));
    }

    @Override
    @Transactional(readOnly = true)
    public Product getActiveProductById(Long productId) {
        Product product = getProductById(productId);
        boolean productActive = Boolean.TRUE.equals(product.getIsActive());
        boolean categoryActive = product.getCategory() == null || Boolean.TRUE.equals(product.getCategory().getIsActive());

        if (!productActive || !categoryActive) {
            throw new ResourceNotFoundException("This product is currently unavailable.");
        }
        return product;
    }

    @Override
    @Transactional
    public Product createProduct(ProductForm form) {
        validateProductForm(form);

        String trimmedName = form.getProductName().trim();
        Optional<Product> duplicate = productRepository.findByProductName(trimmedName);
        if (duplicate.isPresent()) {
            throw new IllegalArgumentException("A product named '" + trimmedName + "' already exists.");
        }

        Category category = resolveCategory(form.getCategoryId());

        Product product = new Product();
        applyFormToEntity(form, product, category, trimmedName);
        return productRepository.save(product);
    }

    @Override
    @Transactional
    public Product updateProduct(Long productId, ProductForm form) {
        Product existingProduct = getProductById(productId);
        validateProductForm(form);

        String trimmedName = form.getProductName().trim();
        Optional<Product> duplicate = productRepository.findByProductName(trimmedName);
        if (duplicate.isPresent() && !duplicate.get().getProductId().equals(productId)) {
            throw new IllegalArgumentException("Another product named '" + trimmedName + "' already exists.");
        }

        Category category = resolveCategory(form.getCategoryId());
        applyFormToEntity(form, existingProduct, category, trimmedName);
        return productRepository.save(existingProduct);
    }

    @Override
    @Transactional
    public void deleteProduct(Long productId) {
        Product product = getProductById(productId);

        if (productRepository.isReferencedInCarts(productId) || productRepository.isReferencedInOrders(productId)) {
            throw new IllegalStateException(
                    "Cannot delete product '" + product.getProductName()
                            + "' because it is referenced in customer carts or orders. "
                            + "Please mark it inactive instead.");
        }

        productRepository.delete(product);
    }

    private void validateProductForm(ProductForm form) {
        if (form == null || form.getProductName() == null || form.getProductName().isBlank()) {
            throw new IllegalArgumentException("Product name is required.");
        }
        if (form.getWeight() == null || form.getWeight().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Weight must be greater than 0.");
        }
        if (form.getPrice() == null || form.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Price must be greater than 0.");
        }
        if (form.getStockQuantity() == null || form.getStockQuantity() < 0) {
            throw new IllegalArgumentException("Stock quantity cannot be negative.");
        }
        if (form.getProductImage() == null || form.getProductImage().isBlank()) {
            throw new IllegalArgumentException("Product image URL or path is required.");
        }
        if (form.getCategoryId() == null || form.getCategoryId() <= 0) {
            throw new IllegalArgumentException("Please select a valid category.");
        }
    }

    private Category resolveCategory(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new IllegalArgumentException("Selected category does not exist."));
    }

    private void applyFormToEntity(ProductForm form, Product product, Category category, String trimmedName) {
        product.setProductName(trimmedName);
        product.setDescription(trimToNull(form.getDescription()));
        product.setWeight(form.getWeight());
        product.setPrice(form.getPrice());
        product.setStockQuantity(form.getStockQuantity());
        product.setProductImage(form.getProductImage().trim());
        product.setCategory(category);
        product.setIsActive(form.getIsActive() != null ? form.getIsActive() : Boolean.TRUE);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
