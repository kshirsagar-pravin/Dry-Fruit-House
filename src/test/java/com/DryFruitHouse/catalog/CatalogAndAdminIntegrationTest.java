package com.DryFruitHouse.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.OrderItem;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.ProductRepository;
import com.DryFruitHouse.repository.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CatalogAndAdminIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Test
    void publicStorefrontCatalogSearchFilterAndDetailWorkAnonymously() throws Exception {
        Category almondsCat = categoryRepository.saveAndFlush(new Category("Almonds", "Whole almonds", "/images/almonds.jpg"));
        Category datesCat = categoryRepository.saveAndFlush(new Category("Dates", "Sweet dates", "/images/dates.jpg"));

        Product mamra = productRepository.saveAndFlush(new Product(
                "Mamra Almonds", "Rich Kashmiri almonds",
                new BigDecimal("500.00"), new BigDecimal("950.00"), 15, "/images/mamra.jpg", almondsCat
        ));
        productRepository.saveAndFlush(new Product(
                "Medjool Dates", "Soft jumbo dates",
                new BigDecimal("250.00"), new BigDecimal("480.00"), 20, "/images/dates.jpg", datesCat
        ));
        Product hidden = new Product(
                "Hidden Almond", "Inactive item",
                new BigDecimal("250.00"), new BigDecimal("300.00"), 5, "/images/hidden.jpg", almondsCat
        );
        hidden.setIsActive(false);
        hidden = productRepository.saveAndFlush(hidden);

        // Homepage shows active categories and active products
        MvcResult home = mockMvc.perform(get("/")).andExpect(status().isOk()).andReturn();
        String homeHtml = home.getResponse().getContentAsString();
        assertThat(homeHtml).contains("Mamra Almonds").contains("Medjool Dates").doesNotContain("Hidden Almond");

        // Catalog search
        MvcResult search = mockMvc.perform(get("/products").param("keyword", "Mamra"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(search.getResponse().getContentAsString())
                .contains("Mamra Almonds")
                .doesNotContain("Medjool Dates");

        // Category filter
        MvcResult filtered = mockMvc.perform(get("/products").param("categoryId", datesCat.getCategoryId().toString()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(filtered.getResponse().getContentAsString())
                .contains("Medjool Dates")
                .doesNotContain("Mamra Almonds");

        // Product details page
        MvcResult detail = mockMvc.perform(get("/products/" + mamra.getProductId()))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(detail.getResponse().getContentAsString())
                .contains("Mamra Almonds")
                .contains("Rich Kashmiri almonds")
                .contains("In Stock");

        // Inactive product detail redirects cleanly
        mockMvc.perform(get("/products/" + hidden.getProductId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products"))
                .andExpect(flash().attributeExists("errorMessage"));

        // Non-existent and malformed product IDs handle gracefully
        mockMvc.perform(get("/products/999999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products"));

        mockMvc.perform(get("/products/not-a-number"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products"));
    }

    @Test
    void adminRoutesBlockAnonymousAndCustomerUsers() throws Exception {
        mockMvc.perform(get("/admin/products"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(get("/admin/categories"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(get("/admin/products").with(user("cust@gmail.com").roles("CUSTOMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/admin/categories").with(user("cust@gmail.com").roles("CUSTOMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/admin/products/new").with(user("cust@gmail.com").roles("CUSTOMER")).with(csrf()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/admin/categories/new").with(user("cust@gmail.com").roles("CUSTOMER")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanManageCategoriesAndProductsSafely() throws Exception {
        // Admin loads dashboard and lists
        mockMvc.perform(get("/admin/dashboard").with(user("admin@dfh.com").roles("ADMIN")))
                .andExpect(status().isOk());

        // Create category
        mockMvc.perform(post("/admin/categories/new")
                        .with(user("admin@dfh.com").roles("ADMIN"))
                        .with(csrf())
                        .param("categoryName", "Pistachios")
                        .param("description", "Roasted & salted")
                        .param("isActive", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/categories"));

        Category createdCategory = categoryRepository.findByCategoryName("Pistachios").orElseThrow();

        // Create product inside category
        mockMvc.perform(post("/admin/products/new")
                        .with(user("admin@dfh.com").roles("ADMIN"))
                        .with(csrf())
                        .param("productName", "Iranian Pistachios")
                        .param("description", "Salted roasted pistachios")
                        .param("weight", "250.00")
                        .param("price", "520.00")
                        .param("stockQuantity", "30")
                        .param("productImage", "/images/pista.jpg")
                        .param("categoryId", createdCategory.getCategoryId().toString())
                        .param("isActive", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/products"));

        Product createdProduct = productRepository.findByProductName("Iranian Pistachios").orElseThrow();

        // Deleting non-empty category is safely blocked
        mockMvc.perform(post("/admin/categories/delete/" + createdCategory.getCategoryId())
                        .with(user("admin@dfh.com").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/categories"))
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(categoryRepository.findById(createdCategory.getCategoryId())).isPresent();

        // Update product
        mockMvc.perform(post("/admin/products/edit/" + createdProduct.getProductId())
                        .with(user("admin@dfh.com").roles("ADMIN"))
                        .with(csrf())
                        .param("productName", "Iranian Pistachios Premium")
                        .param("description", "Updated description")
                        .param("weight", "500.00")
                        .param("price", "990.00")
                        .param("stockQuantity", "18")
                        .param("productImage", "/images/pista-premium.jpg")
                        .param("categoryId", createdCategory.getCategoryId().toString())
                        .param("isActive", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/products"));

        Product updatedProduct = productRepository.findById(createdProduct.getProductId()).orElseThrow();
        assertThat(updatedProduct.getProductName()).isEqualTo("Iranian Pistachios Premium");

        // Deleting product succeeds when unreferenced, then deleting empty category succeeds
        mockMvc.perform(post("/admin/products/delete/" + updatedProduct.getProductId())
                        .with(user("admin@dfh.com").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/products"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(productRepository.findById(updatedProduct.getProductId())).isEmpty();

        mockMvc.perform(post("/admin/categories/delete/" + createdCategory.getCategoryId())
                        .with(user("admin@dfh.com").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/categories"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(categoryRepository.findById(createdCategory.getCategoryId())).isEmpty();
    }

    @Test
    void adminCannotDeleteProductReferencedByOrder() throws Exception {
        User customer = userRepository.saveAndFlush(new User(
                "Order Customer", "order.cust@example.com", null, null,
                UserRole.CUSTOMER, AuthProvider.GOOGLE, "uid-order-ref-1", true, true));
        Address address = addressRepository.saveAndFlush(new Address(
                AddressType.HOME, "Order Customer", "Pune", "MG Road", null,
                "9876543210", "Maharashtra", "India", "411001", true, customer));
        Category category = categoryRepository.saveAndFlush(new Category("Raisins", null, null));
        Product product = productRepository.saveAndFlush(new Product(
                "Golden Raisins", "Sweet raisins",
                new BigDecimal("250.00"), new BigDecimal("220.00"), 10, "/images/raisins.jpg", category));

        Order order = new Order(new BigDecimal("220.00"), OrderStatus.PLACED, customer);
        order.setAddress(address);
        order.getOrderItems().add(new OrderItem(order, product, 1, new BigDecimal("220.00"), new BigDecimal("220.00")));
        orderRepository.saveAndFlush(order);

        mockMvc.perform(post("/admin/products/delete/" + product.getProductId())
                        .with(user("admin@dfh.com").roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/products"))
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(productRepository.findById(product.getProductId())).isPresent();
    }

    @Test
    void searchByDescriptionCombinedFilterSortingAndInactiveCategoryRedirectWork() throws Exception {
        Category nuts = categoryRepository.saveAndFlush(new Category("Kashmiri Nuts", "Mountain harvest", "/images/cat-walnuts.jpg"));
        Category inactiveCat = new Category("Archived Nuts", "Old", null);
        inactiveCat.setIsActive(false);
        inactiveCat = categoryRepository.saveAndFlush(inactiveCat);

        Product budget = productRepository.saveAndFlush(new Product(
                "Snow Walnuts", "Crunchy Kashmiri harvest kernels",
                new BigDecimal("250.00"), new BigDecimal("350.00"), 12, "/images/cat-walnuts.jpg", nuts));
        Product premium = productRepository.saveAndFlush(new Product(
                "Royal Badam", "Organic Kashmiri sweet kernel",
                new BigDecimal("500.00"), new BigDecimal("890.00"), 8, "/images/cat-almonds.jpg", nuts));

        // Searching by description & sorting low-to-high
        MvcResult ascResult = mockMvc.perform(get("/products")
                        .param("categoryId", nuts.getCategoryId().toString())
                        .param("keyword", "Kashmiri")
                        .param("sort", "price_asc"))
                .andExpect(status().isOk())
                .andReturn();
        String ascHtml = ascResult.getResponse().getContentAsString();
        assertThat(ascHtml).contains("Snow Walnuts").contains("Royal Badam").contains("Clear All");
        assertThat(ascHtml.indexOf("Snow Walnuts")).isLessThan(ascHtml.indexOf("Royal Badam"));

        // Sorting high-to-low puts Royal Badam first
        MvcResult descResult = mockMvc.perform(get("/products")
                        .param("categoryId", nuts.getCategoryId().toString())
                        .param("sort", "price_desc"))
                .andExpect(status().isOk())
                .andReturn();
        String descHtml = descResult.getResponse().getContentAsString();
        assertThat(descHtml.indexOf("Royal Badam")).isLessThan(descHtml.indexOf("Snow Walnuts"));

        // Inactive category redirects safely back to /products
        mockMvc.perform(get("/products").param("categoryId", inactiveCat.getCategoryId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products"))
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(budget.getProductId()).isNotNull();
        assertThat(premium.getProductId()).isNotNull();
    }
}
