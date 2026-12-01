package com.DryFruitHouse.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Product;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CatalogRepositoryTest {

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Test
    void categoryAndProductQueriesRespectActiveAndSearchFilters() {
        Category nuts = new Category("Nuts", "Fresh whole nuts", "nuts.jpg");
        Category inactiveCat = new Category("Seasonal", "Seasonal packs", "seasonal.jpg");
        inactiveCat.setIsActive(false);

        nuts = categoryRepository.saveAndFlush(nuts);
        categoryRepository.saveAndFlush(inactiveCat);

        assertThat(categoryRepository.findByCategoryName("Nuts")).isPresent();
        assertThat(categoryRepository.findByIsActiveTrue())
                .extracting(Category::getCategoryName)
                .contains("Nuts")
                .doesNotContain("Seasonal");

        Product almonds = new Product(
                "California Almonds", "Crunchy raw almonds",
                new BigDecimal("500.00"), new BigDecimal("650.00"), 40, "almonds.jpg", nuts
        );
        Product inactiveAlmonds = new Product(
                "Roasted Almonds Old", "Discontinued pack",
                new BigDecimal("250.00"), new BigDecimal("350.00"), 10, "old.jpg", nuts
        );
        inactiveAlmonds.setIsActive(false);

        productRepository.saveAndFlush(almonds);
        productRepository.saveAndFlush(inactiveAlmonds);

        assertThat(productRepository.findByProductName("California Almonds")).isPresent();
        assertThat(productRepository.findByCategoryCategoryId(nuts.getCategoryId())).hasSize(2);

        List<Product> activeProducts = productRepository.findByIsActiveTrue();
        assertThat(activeProducts).extracting(Product::getProductName)
                .contains("California Almonds")
                .doesNotContain("Roasted Almonds Old");

        List<Product> searchResults = productRepository.findByIsActiveTrueAndProductNameContainingIgnoreCase("almond");
        assertThat(searchResults).extracting(Product::getProductName)
                .containsExactly("California Almonds");
    }
}
