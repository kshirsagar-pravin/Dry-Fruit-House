package com.DryFruitHouse.cart;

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

import com.DryFruitHouse.entity.Cart;
import com.DryFruitHouse.entity.CartItem;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.CartRepository;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.ProductRepository;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CartIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CartRepository cartRepository;

    private User createCustomer(String name, String email, String uid) {
        return userRepository.saveAndFlush(new User(
                name, email, null, null, UserRole.CUSTOMER, AuthProvider.GOOGLE, uid, true, true));
    }

    private Product createProduct(String name, String price, int stock) {
        Category cat = categoryRepository.saveAndFlush(new Category("Cat-" + name, null, null));
        return productRepository.saveAndFlush(new Product(
                name, "Fresh pack", new BigDecimal("500.00"), new BigDecimal(price), stock, "/images/p.jpg", cat));
    }

    @Test
    void anonymousAndAdminUsersCannotAccessCartEndpoints() throws Exception {
        mockMvc.perform(get("/cart"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(post("/cart/add/1").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(post("/cart/update/1").param("quantity", "2").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(post("/cart/remove/1").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(post("/cart/clear").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        // ADMIN blocked from customer cart
        mockMvc.perform(get("/cart").with(user("admin@dfh.com").roles("ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/cart/add/1").with(user("admin@dfh.com").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCartLifecycleAndTamperingAndCsrfProtectionWorkEndToEnd() throws Exception {
        User alice = createCustomer("Alice", "alice.cart@gmail.com", "uid-alice-cart");
        CustomUserDetails alicePrincipal = new CustomUserDetails(alice);
        Product almond = createProduct("California Almonds", "600.00", 8);

        // Catalog & detail pages render Add to Cart form
        MvcResult catalogPage = mockMvc.perform(get("/products").with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(catalogPage.getResponse().getContentAsString()).contains("/cart/add/" + almond.getProductId());

        MvcResult detailPage = mockMvc.perform(get("/products/" + almond.getProductId()).with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(detailPage.getResponse().getContentAsString()).contains("Add to Cart");

        // CSRF enforced
        mockMvc.perform(post("/cart/add/" + almond.getProductId()).with(user(alicePrincipal)))
                .andExpect(status().isForbidden());

        // Add default quantity 1, with tampered price/userId params (must be ignored!)
        mockMvc.perform(post("/cart/add/" + almond.getProductId())
                        .with(user(alicePrincipal))
                        .with(csrf())
                        .param("unitPrice", "1.00")
                        .param("userId", "99999")
                        .param("returnTo", "products"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products"))
                .andExpect(flash().attributeExists("successMessage"));

        // Add 2 more from detail page -> merges into quantity 3
        mockMvc.perform(post("/cart/add/" + almond.getProductId())
                        .with(user(alicePrincipal))
                        .with(csrf())
                        .param("quantity", "2")
                        .param("returnTo", "detail"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products/" + almond.getProductId()));

        Cart aliceCart = cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow();
        assertThat(aliceCart.getCartItems()).hasSize(1);
        CartItem item = aliceCart.getCartItems().get(0);
        assertThat(item.getQuantity()).isEqualTo(3);
        assertThat(item.getUnitPrice()).isEqualByComparingTo("600.00");
        assertThat(item.getSubtotal()).isEqualByComparingTo("1800.00");

        // Stock in DB must remain unchanged (8)
        assertThat(productRepository.findById(almond.getProductId()).orElseThrow().getStockQuantity()).isEqualTo(8);

        // View cart page shows item, total, and navbar cart count
        MvcResult cartView = mockMvc.perform(get("/cart").with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        String cartHtml = cartView.getResponse().getContentAsString();
        assertThat(cartHtml).contains("California Almonds").contains("1800.00");

        // Increase -> 4, Decrease -> 3, Update -> 5
        mockMvc.perform(post("/cart/increase/" + item.getCartItemId()).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/cart"));
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow()
                .getCartItems().get(0).getQuantity()).isEqualTo(4);

        mockMvc.perform(post("/cart/decrease/" + item.getCartItemId()).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/cart"));
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow()
                .getCartItems().get(0).getQuantity()).isEqualTo(3);

        mockMvc.perform(post("/cart/update/" + item.getCartItemId())
                        .with(user(alicePrincipal)).with(csrf()).param("quantity", "5"))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/cart"));
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow()
                .getCartItems().get(0).getSubtotal()).isEqualByComparingTo("3000.00");

        // Exceeding stock rejected cleanly
        mockMvc.perform(post("/cart/update/" + item.getCartItemId())
                        .with(user(alicePrincipal)).with(csrf()).param("quantity", "99"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart"))
                .andExpect(flash().attributeExists("errorMessage"));
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow()
                .getCartItems().get(0).getQuantity()).isEqualTo(5);

        // Remove item -> cart preserved, items empty
        mockMvc.perform(post("/cart/remove/" + item.getCartItemId()).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/cart"));
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow().getCartItems()).isEmpty();

        // Add again and Clear Cart
        mockMvc.perform(post("/cart/add/" + almond.getProductId()).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/cart/clear").with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/cart"));
        Cart cleared = cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow();
        assertThat(cleared.getCartId()).isNotNull();
        assertThat(cleared.getCartItems()).isEmpty();
    }

    @Test
    void customerCannotManipulateAnotherCustomersCartItem() throws Exception {
        User alice = createCustomer("Alice", "alice.idor@gmail.com", "uid-alice-idor");
        User bob = createCustomer("Bob", "bob.idor@gmail.com", "uid-bob-idor");
        CustomUserDetails alicePrincipal = new CustomUserDetails(alice);
        CustomUserDetails bobPrincipal = new CustomUserDetails(bob);
        Product cashew = createProduct("W320 Cashew", "550.00", 10);

        mockMvc.perform(post("/cart/add/" + cashew.getProductId()).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection());

        Long aliceItemId = cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow()
                .getCartItems().get(0).getCartItemId();

        mockMvc.perform(post("/cart/update/" + aliceItemId)
                        .with(user(bobPrincipal)).with(csrf()).param("quantity", "3"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/cart/increase/" + aliceItemId)
                        .with(user(bobPrincipal)).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/cart/decrease/" + aliceItemId)
                        .with(user(bobPrincipal)).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/cart/remove/" + aliceItemId)
                        .with(user(bobPrincipal)).with(csrf()))
                .andExpect(status().isForbidden());

        // Alice's item remains untouched
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow()
                .getCartItems().get(0).getQuantity()).isEqualTo(1);
    }

    @Test
    void addingFromFilteredCatalogPreservesFiltersAndShowsInCartIndicator() throws Exception {
        User alice = createCustomer("Alice", "alice.filtercart@gmail.com", "uid-alice-filtercart");
        CustomUserDetails alicePrincipal = new CustomUserDetails(alice);
        Product almond = createProduct("Mamra Filter Almond", "790.00", 5);
        Long catId = almond.getCategory().getCategoryId();

        mockMvc.perform(post("/cart/add/" + almond.getProductId())
                        .with(user(alicePrincipal))
                        .with(csrf())
                        .param("returnTo", "products")
                        .param("categoryId", catId.toString())
                        .param("keyword", "Mamra")
                        .param("sort", "price_asc"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/products?categoryId=" + catId + "&keyword=Mamra&sort=price_asc"))
                .andExpect(flash().attribute("cartAddedSuccess", true))
                .andExpect(flash().attributeExists("successMessage"));

        MvcResult refreshed = mockMvc.perform(get("/products")
                        .param("categoryId", catId.toString())
                        .param("keyword", "Mamra")
                        .param("sort", "price_asc")
                        .with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        String html = refreshed.getResponse().getContentAsString();
        assertThat(html).contains("in cart").contains("ADD +1");
    }
}
