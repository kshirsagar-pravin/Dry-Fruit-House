package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.DryFruitHouse.dto.ProductForm;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private ProductServiceImpl productService;

    @Test
    void filterAndSearchDelegatesToAppropriateRepositoryQuery() {
        Category cat = new Category("Almonds", null, null);
        cat.setCategoryId(1L);
        Product almond = new Product("California Almond", "Fresh", new BigDecimal("500"), new BigDecimal("600"), 10, "a.jpg", cat);

        when(productRepository.findActiveWithCategory()).thenReturn(List.of(almond));
        when(productRepository.findActiveByCategoryIdWithCategory(1L)).thenReturn(List.of(almond));
        when(productRepository.searchActiveWithCategory("Almond")).thenReturn(List.of(almond));
        when(productRepository.searchActiveByCategoryWithCategory(1L, "Almond")).thenReturn(List.of(almond));

        assertThat(productService.getActiveProductsByCategoryAndKeyword(null, null)).hasSize(1);
        assertThat(productService.getActiveProductsByCategoryAndKeyword(1L, "  ")).hasSize(1);
        assertThat(productService.getActiveProductsByCategoryAndKeyword(null, " Almond ")).hasSize(1);
        assertThat(productService.getActiveProductsByCategoryAndKeyword(1L, "Almond")).hasSize(1);
    }

    @Test
    void getActiveProductByIdRejectsInactiveProduct() {
        Category cat = new Category("Nuts", null, null);
        cat.setIsActive(true);
        Product inactive = new Product("Old Pack", null, new BigDecimal("250"), new BigDecimal("300"), 5, "old.jpg", cat);
        inactive.setProductId(7L);
        inactive.setIsActive(false);

        when(productRepository.findByIdWithCategory(7L)).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> productService.getActiveProductById(7L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createProductValidatesInputAndSaves() {
        Category cat = new Category("Cashews", null, null);
        cat.setCategoryId(2L);

        ProductForm form = new ProductForm();
        form.setProductName("  W240 Cashew ");
        form.setWeight(new BigDecimal("500.00"));
        form.setPrice(new BigDecimal("720.00"));
        form.setStockQuantity(25);
        form.setProductImage("/images/cashew.jpg");
        form.setCategoryId(2L);

        when(productRepository.findByProductName("W240 Cashew")).thenReturn(Optional.empty());
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(cat));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            p.setProductId(10L);
            return p;
        });

        Product saved = productService.createProduct(form);
        assertThat(saved.getProductId()).isEqualTo(10L);
        assertThat(saved.getProductName()).isEqualTo("W240 Cashew");
        assertThat(saved.getCategory().getCategoryId()).isEqualTo(2L);
    }

    @Test
    void createProductRejectsNegativePrice() {
        ProductForm form = new ProductForm();
        form.setProductName("Test");
        form.setWeight(new BigDecimal("100"));
        form.setPrice(new BigDecimal("-5"));
        form.setStockQuantity(1);
        form.setProductImage("a.jpg");
        form.setCategoryId(1L);

        assertThatThrownBy(() -> productService.createProduct(form))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void updateProductAllowsRenamingToNewUniqueName() {
        Category cat = new Category("Nuts", null, null);
        cat.setCategoryId(1L);

        Product existing = new Product("Old Name", "Desc", new BigDecimal("250"), new BigDecimal("400"), 10, "a.jpg", cat);
        existing.setProductId(5L);

        ProductForm form = new ProductForm();
        form.setProductName("New Unique Name");
        form.setWeight(new BigDecimal("500"));
        form.setPrice(new BigDecimal("750"));
        form.setStockQuantity(20);
        form.setProductImage("b.jpg");
        form.setCategoryId(1L);
        form.setIsActive(true);

        when(productRepository.findByIdWithCategory(5L)).thenReturn(Optional.of(existing));
        when(productRepository.findByProductName("New Unique Name")).thenReturn(Optional.empty());
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(cat));
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        Product updated = productService.updateProduct(5L, form);
        assertThat(updated.getProductName()).isEqualTo("New Unique Name");
        assertThat(updated.getPrice()).isEqualByComparingTo("750");
    }

    @Test
    void deleteProductBlockedWhenReferencedInCartOrOrder() {
        Product product = new Product("Pista", null, new BigDecimal("250"), new BigDecimal("500"), 10, "p.jpg", null);
        product.setProductId(8L);

        when(productRepository.findByIdWithCategory(8L)).thenReturn(Optional.of(product));
        when(productRepository.isReferencedInCarts(8L)).thenReturn(false);
        when(productRepository.isReferencedInOrders(8L)).thenReturn(true);

        assertThatThrownBy(() -> productService.deleteProduct(8L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("referenced in customer carts or orders");

        verify(productRepository, never()).delete(any());
    }

    @Test
    void deleteProductSucceedsWhenUnreferenced() {
        Product product = new Product("Pista", null, new BigDecimal("250"), new BigDecimal("500"), 10, "p.jpg", null);
        product.setProductId(9L);

        when(productRepository.findByIdWithCategory(9L)).thenReturn(Optional.of(product));
        when(productRepository.isReferencedInCarts(9L)).thenReturn(false);
        when(productRepository.isReferencedInOrders(9L)).thenReturn(false);

        productService.deleteProduct(9L);

        verify(productRepository).delete(product);
    }

    @Test
    void sortProductsOrdersByPriceAscendingAndDescending() {
        Category cat = new Category("Nuts", null, null);
        cat.setCategoryId(1L);

        Product mid = new Product("Mid Almond", "Fresh", new BigDecimal("500"), new BigDecimal("550.00"), 10, "a.jpg", cat);
        mid.setProductId(1L);
        Product low = new Product("Low Raisin", "Fresh", new BigDecimal("250"), new BigDecimal("220.00"), 10, "b.jpg", cat);
        low.setProductId(2L);
        Product high = new Product("High Pista", "Fresh", new BigDecimal("500"), new BigDecimal("990.00"), 10, "c.jpg", cat);
        high.setProductId(3L);

        when(productRepository.findActiveWithCategory()).thenReturn(List.of(mid, low, high));

        List<Product> asc = productService.getActiveProductsByCategoryAndKeyword(null, null, "price_asc");
        assertThat(asc).extracting(Product::getProductName)
                .containsExactly("Low Raisin", "Mid Almond", "High Pista");

        List<Product> desc = productService.getActiveProductsByCategoryAndKeyword(null, null, "price_desc");
        assertThat(desc).extracting(Product::getProductName)
                .containsExactly("High Pista", "Mid Almond", "Low Raisin");
    }
}
