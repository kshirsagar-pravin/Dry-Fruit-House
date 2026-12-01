package com.DryFruitHouse.order;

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
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.CartRepository;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.ProductRepository;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OrderIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private OrderRepository orderRepository;

    private User createCustomer(String name, String email, String uid) {
        return userRepository.saveAndFlush(new User(
                name, email, null, null, UserRole.CUSTOMER, AuthProvider.GOOGLE, uid, true, true));
    }

    private User createAdmin(String name, String email, String uid) {
        return userRepository.saveAndFlush(new User(
                name, email, null, null, UserRole.ADMIN, AuthProvider.GOOGLE, uid, true, true));
    }

    private Address createAddress(User user, String city) {
        return addressRepository.saveAndFlush(new Address(
                AddressType.HOME, user.getName(), city, "123 Market Street", "Near Clock Tower",
                "9876543210", "Maharashtra", "India", "411001", true, user));
    }

    private Product createProduct(String name, String price, int stock) {
        Category cat = categoryRepository.saveAndFlush(new Category("Cat-" + name, null, null));
        return productRepository.saveAndFlush(new Product(
                name, "Premium pack", new BigDecimal("500.00"), new BigDecimal(price), stock, "/images/p.jpg", cat));
    }

    @Test
    void anonymousAndRoleBoundariesProtectCheckoutOrdersAndAdminRoutes() throws Exception {
        mockMvc.perform(get("/checkout"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(post("/checkout/confirm").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/orders"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/orders/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/admin/orders"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        // ADMIN blocked from customer checkout/orders
        mockMvc.perform(get("/checkout").with(user("admin@dfh.com").roles("ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/orders").with(user("admin@dfh.com").roles("ADMIN")))
                .andExpect(status().isForbidden());

        // CUSTOMER blocked from admin order management
        mockMvc.perform(get("/admin/orders").with(user("cust@dfh.com").roles("CUSTOMER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/orders/1/status").param("orderStatus", "CONFIRMED")
                        .with(user("cust@dfh.com").roles("CUSTOMER")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void fullCheckoutOrderCreationPriceSnapshotAndOwnershipWorkEndToEnd() throws Exception {
        User alice = createCustomer("Alice", "alice.order@gmail.com", "uid-alice-order");
        User bob = createCustomer("Bob", "bob.order@gmail.com", "uid-bob-order");
        CustomUserDetails alicePrincipal = new CustomUserDetails(alice);
        CustomUserDetails bobPrincipal = new CustomUserDetails(bob);

        Address aliceAddr = createAddress(alice, "Pune");
        Address bobAddr = createAddress(bob, "Nagpur");

        Product almond = createProduct("Mamra Almonds", "600.00", 10);
        Product cashew = createProduct("W240 Cashews", "800.00", 6);

        // Add items to Alice's cart: Almonds x2 (1200) + Cashews x1 (800) = 2000
        mockMvc.perform(post("/cart/add/" + almond.getProductId())
                        .with(user(alicePrincipal)).with(csrf()).param("quantity", "2"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/cart/add/" + cashew.getProductId())
                        .with(user(alicePrincipal)).with(csrf()).param("quantity", "1"))
                .andExpect(status().is3xxRedirection());

        // Open checkout page
        MvcResult checkoutResult = mockMvc.perform(get("/checkout").with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        String checkoutHtml = checkoutResult.getResponse().getContentAsString();
        assertThat(checkoutHtml).contains("Mamra Almonds").contains("W240 Cashews").contains("2000.00").contains("Pune");

        MockHttpSession session = (MockHttpSession) checkoutResult.getRequest().getSession(false);
        String checkoutToken = (String) session.getAttribute("checkoutSubmitToken");
        assertThat(checkoutToken).isNotBlank();

        // Missing CSRF rejected
        mockMvc.perform(post("/checkout/confirm")
                        .session(session)
                        .with(user(alicePrincipal))
                        .param("addressId", String.valueOf(aliceAddr.getAddressId()))
                        .param("checkoutToken", checkoutToken))
                .andExpect(status().isForbidden());

        // Bob cannot use Alice's address
        mockMvc.perform(post("/cart/add/" + almond.getProductId())
                        .with(user(bobPrincipal)).with(csrf()).param("quantity", "1"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/checkout/confirm")
                        .with(user(bobPrincipal)).with(csrf())
                        .param("addressId", String.valueOf(aliceAddr.getAddressId())))
                .andExpect(status().isForbidden());
        assertThat(orderRepository.findByUserUserId(bob.getUserId())).isEmpty();

        // Confirm Alice's order with tampered money/user fields (must be ignored!)
        MvcResult confirmResult = mockMvc.perform(post("/checkout/confirm")
                        .session(session)
                        .with(user(alicePrincipal))
                        .with(csrf())
                        .param("addressId", String.valueOf(aliceAddr.getAddressId()))
                        .param("checkoutToken", checkoutToken)
                        .param("totalAmount", "1.00")
                        .param("unitPrice", "1.00")
                        .param("userId", String.valueOf(bob.getUserId())))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"))
                .andReturn();

        List<Order> aliceOrders = orderRepository.findByUserUserId(alice.getUserId());
        assertThat(aliceOrders).hasSize(1);
        Order createdOrder = orderRepository.findByIdWithDetails(aliceOrders.get(0).getOrderId()).orElseThrow();

        assertThat(confirmResult.getResponse().getRedirectedUrl()).isEqualTo("/orders/" + createdOrder.getOrderId());
        assertThat(createdOrder.getOrderStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(createdOrder.getTotalAmount()).isEqualByComparingTo("2000.00");
        assertThat(createdOrder.getOrderItems()).hasSize(2);
        assertThat(createdOrder.getAddress().getAddressId()).isEqualTo(aliceAddr.getAddressId());

        // Cart is cleared, stock unchanged
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow().getCartItems()).isEmpty();
        assertThat(productRepository.findById(almond.getProductId()).orElseThrow().getStockQuantity()).isEqualTo(10);
        assertThat(productRepository.findById(cashew.getProductId()).orElseThrow().getStockQuantity()).isEqualTo(6);

        // Stale duplicate submit rejected
        mockMvc.perform(post("/checkout/confirm")
                        .session(session)
                        .with(user(alicePrincipal))
                        .with(csrf())
                        .param("addressId", String.valueOf(aliceAddr.getAddressId()))
                        .param("checkoutToken", checkoutToken))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders"));
        assertThat(orderRepository.findByUserUserId(alice.getUserId())).hasSize(1);

        // Catalog price changes & product is deactivated later -> order details still show original snapshot prices
        almond.setPrice(new BigDecimal("999.00"));
        almond.setIsActive(false);
        productRepository.saveAndFlush(almond);

        MvcResult listResult = mockMvc.perform(get("/orders").with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(listResult.getResponse().getContentAsString())
                .contains("#" + createdOrder.getOrderId())
                .contains("2000.00")
                .contains("PLACED");

        MvcResult detailResult = mockMvc.perform(get("/orders/" + createdOrder.getOrderId()).with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(detailResult.getResponse().getContentAsString())
                .contains("Mamra Almonds")
                .contains("600.00")
                .contains("1200.00")
                .contains("2000.00")
                .doesNotContain("999.00");

        // Bob cannot view Alice's order details (IDOR check -> 403 Forbidden)
        mockMvc.perform(get("/orders/" + createdOrder.getOrderId()).with(user(bobPrincipal)))
                .andExpect(status().isForbidden());

        // Keep unused variable check happy
        assertThat(bobAddr.getCity()).isEqualTo("Nagpur");
    }

    @Test
    void checkoutValidationRejectsInsufficientStockAndEmptyCartWithoutLosingCart() throws Exception {
        User alice = createCustomer("Alice Stock", "alice.stock@gmail.com", "uid-alice-stock");
        CustomUserDetails alicePrincipal = new CustomUserDetails(alice);
        Address addr = createAddress(alice, "Mumbai");
        Product figs = createProduct("Dried Figs", "450.00", 5);

        // Empty cart redirects from GET /checkout to /cart
        mockMvc.perform(get("/checkout").with(user(alicePrincipal)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cart"))
                .andExpect(flash().attributeExists("errorMessage"));

        // Add 4 figs, then admin reduces stock to 2
        mockMvc.perform(post("/cart/add/" + figs.getProductId())
                        .with(user(alicePrincipal)).with(csrf()).param("quantity", "4"))
                .andExpect(status().is3xxRedirection());

        figs.setStockQuantity(2);
        productRepository.saveAndFlush(figs);

        // Checkout confirmation rejected cleanly; cart stays intact; no order created
        mockMvc.perform(post("/checkout/confirm")
                        .with(user(alicePrincipal)).with(csrf())
                        .param("addressId", String.valueOf(addr.getAddressId())))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/checkout"))
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(orderRepository.findByUserUserId(alice.getUserId())).isEmpty();
        assertThat(cartRepository.findByUserIdWithItems(alice.getUserId()).orElseThrow().getCartItems()).hasSize(1);
    }

    @Test
    void adminOrderManagementListsFiltersAndValidatesStatusTransitions() throws Exception {
        User customer = createCustomer("Customer One", "cust.one@gmail.com", "uid-cust-one");
        User admin = createAdmin("Store Admin", "admin.orders@dryfruithouse.com", "uid-admin-orders");
        CustomUserDetails customerPrincipal = new CustomUserDetails(customer);
        CustomUserDetails adminPrincipal = new CustomUserDetails(admin);

        Address addr = createAddress(customer, "Nashik");
        Product walnuts = createProduct("Kashmiri Walnuts", "750.00", 12);

        mockMvc.perform(post("/cart/add/" + walnuts.getProductId())
                        .with(user(customerPrincipal)).with(csrf()).param("quantity", "2"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/checkout/confirm")
                        .with(user(customerPrincipal)).with(csrf())
                        .param("addressId", String.valueOf(addr.getAddressId())))
                .andExpect(status().is3xxRedirection());

        Long orderId = orderRepository.findByUserUserId(customer.getUserId()).get(0).getOrderId();

        // Admin views list and details
        MvcResult adminList = mockMvc.perform(get("/admin/orders").with(user(adminPrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(adminList.getResponse().getContentAsString()).contains("#" + orderId).contains("1500.00");

        mockMvc.perform(get("/admin/orders/" + orderId).with(user(adminPrincipal)))
                .andExpect(status().isOk());

        // Permitted transition: PLACED -> CONFIRMED -> PACKED -> DELIVERED
        mockMvc.perform(post("/admin/orders/" + orderId + "/status")
                        .with(user(adminPrincipal)).with(csrf())
                        .param("orderStatus", "CONFIRMED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/orders/" + orderId))
                .andExpect(flash().attributeExists("successMessage"));
        assertThat(orderRepository.findById(orderId).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);

        mockMvc.perform(post("/admin/orders/" + orderId + "/status")
                        .with(user(adminPrincipal)).with(csrf())
                        .param("orderStatus", "PACKED"))
                .andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/admin/orders/" + orderId + "/status")
                        .with(user(adminPrincipal)).with(csrf())
                        .param("orderStatus", "DELIVERED"))
                .andExpect(status().is3xxRedirection());

        // Invalid transition: DELIVERED -> PLACED rejected
        mockMvc.perform(post("/admin/orders/" + orderId + "/status")
                        .with(user(adminPrincipal)).with(csrf())
                        .param("orderStatus", "PLACED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/orders/" + orderId))
                .andExpect(flash().attributeExists("errorMessage"));
        assertThat(orderRepository.findById(orderId).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(productRepository.findById(walnuts.getProductId()).orElseThrow().getStockQuantity()).isEqualTo(12);
    }
}
