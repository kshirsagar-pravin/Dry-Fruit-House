package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.OrderViewDTO;
import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Cart;
import com.DryFruitHouse.entity.CartItem;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.OrderItem;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.CartRepository;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.ProductRepository;
import com.DryFruitHouse.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartRepository cartRepository;

    @Mock
    private AddressRepository addressRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProfileService profileService;

    @InjectMocks
    private OrderServiceImpl orderService;

    private User customer(Long id) {
        User u = new User("Customer " + id, "cust" + id + "@gmail.com", null, null,
                UserRole.CUSTOMER, AuthProvider.GOOGLE, "uid-" + id, true, true);
        u.setUserId(id);
        return u;
    }

    private User admin(Long id) {
        User u = new User("Admin " + id, "admin" + id + "@dryfruithouse.com", null, null,
                UserRole.ADMIN, AuthProvider.GOOGLE, "uid-admin-" + id, true, true);
        u.setUserId(id);
        return u;
    }

    private Authentication authFor(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        return new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
    }

    private Product product(Long id, String name, String price, int stock, boolean active, boolean catActive) {
        Category cat = new Category("Nuts-" + id, null, null);
        cat.setIsActive(catActive);
        Product p = new Product(name, "Desc", new BigDecimal("500.00"), new BigDecimal(price), stock, "/images/p.jpg", cat);
        p.setProductId(id);
        p.setIsActive(active);
        return p;
    }

    private Address address(Long id, User owner) throws Exception {
        Address addr = new Address(AddressType.HOME, owner.getName(), "Pune", "MG Road", null,
                "9876543210", "Maharashtra", "India", "411001", true, owner);
        var field = Address.class.getDeclaredField("addressId");
        field.setAccessible(true);
        field.set(addr, id);
        return addr;
    }

    @Test
    void placeOrderFromCartCreatesOrderSnapshotsAndClearsCartWithoutDeductingStock() throws Exception {
        User user = customer(1L);
        Authentication auth = authFor(user);
        Address addr = address(10L, user);

        Product almonds = product(100L, "Almonds", "500.00", 10, true, true);
        Product cashews = product(101L, "Cashews", "800.00", 5, true, true);

        Cart cart = new Cart();
        cart.setUser(user);
        cart.getCartItems().add(new CartItem(cart, almonds, 2, new BigDecimal("450.00"), new BigDecimal("900.00")));
        cart.getCartItems().add(new CartItem(cart, cashews, 1, new BigDecimal("800.00"), new BigDecimal("800.00")));

        when(profileService.getCurrentUser(auth)).thenReturn(user);
        when(addressRepository.findById(10L)).thenReturn(Optional.of(addr));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdWithCategory(100L)).thenReturn(Optional.of(almonds));
        when(productRepository.findByIdWithCategory(101L)).thenReturn(Optional.of(cashews));
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setOrderId(55L);
            return o;
        });

        Order savedOrder = orderService.placeOrderFromCart(auth, 10L);

        assertThat(savedOrder.getOrderId()).isEqualTo(55L);
        assertThat(savedOrder.getOrderStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(savedOrder.getTotalAmount()).isEqualByComparingTo("1800.00");
        assertThat(savedOrder.getAddress()).isSameAs(addr);
        assertThat(savedOrder.getOrderItems()).hasSize(2);
        assertThat(savedOrder.getOrderItems().get(0).getUnitPrice()).isEqualByComparingTo("500.00");
        assertThat(savedOrder.getOrderItems().get(0).getSubtotal()).isEqualByComparingTo("1000.00");
        assertThat(savedOrder.getOrderItems().get(1).getUnitPrice()).isEqualByComparingTo("800.00");
        assertThat(savedOrder.getOrderItems().get(1).getSubtotal()).isEqualByComparingTo("800.00");

        // Cart cleared only after order save
        assertThat(cart.getCartItems()).isEmpty();
        verify(cartRepository).save(cart);

        // Stock must NOT be deducted in Phase 7
        assertThat(almonds.getStockQuantity()).isEqualTo(10);
        assertThat(cashews.getStockQuantity()).isEqualTo(5);
    }

    @Test
    void placeOrderFromCartRejectsEmptyCartAndInvalidOrUnownedAddresses() throws Exception {
        User owner = customer(1L);
        User other = customer(2L);
        Authentication ownerAuth = authFor(owner);

        // Missing/invalid addressId
        assertThatThrownBy(() -> orderService.placeOrderFromCart(ownerAuth, null))
                .isInstanceOf(IllegalArgumentException.class);

        // Non-customer role blocked
        User adminUser = admin(9L);
        Authentication adminAuth = authFor(adminUser);
        when(profileService.getCurrentUser(adminAuth)).thenReturn(adminUser);
        assertThatThrownBy(() -> orderService.placeOrderFromCart(adminAuth, 10L))
                .isInstanceOf(AccessDeniedException.class);

        // Address not found
        when(profileService.getCurrentUser(ownerAuth)).thenReturn(owner);
        when(addressRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> orderService.placeOrderFromCart(ownerAuth, 999L))
                .isInstanceOf(ResourceNotFoundException.class);

        // Another customer's address
        Address otherAddress = address(20L, other);
        when(addressRepository.findById(20L)).thenReturn(Optional.of(otherAddress));
        assertThatThrownBy(() -> orderService.placeOrderFromCart(ownerAuth, 20L))
                .isInstanceOf(AccessDeniedException.class);

        // Empty cart
        Address ownerAddress = address(10L, owner);
        Cart emptyCart = new Cart();
        emptyCart.setUser(owner);
        when(addressRepository.findById(10L)).thenReturn(Optional.of(ownerAddress));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(emptyCart));
        assertThatThrownBy(() -> orderService.placeOrderFromCart(ownerAuth, 10L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("empty");

        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void placeOrderFromCartRejectsInactiveProductInactiveCategoryAndInsufficientStockAndKeepsCartIntact() throws Exception {
        User user = customer(1L);
        Authentication auth = authFor(user);
        Address addr = address(10L, user);

        when(profileService.getCurrentUser(auth)).thenReturn(user);
        when(addressRepository.findById(10L)).thenReturn(Optional.of(addr));

        // 1. Inactive product
        Product inactiveProduct = product(100L, "Old Figs", "400.00", 5, false, true);
        Cart cart1 = new Cart();
        cart1.setUser(user);
        cart1.getCartItems().add(new CartItem(cart1, inactiveProduct, 1, new BigDecimal("400.00"), new BigDecimal("400.00")));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart1));
        when(productRepository.findByIdWithCategory(100L)).thenReturn(Optional.of(inactiveProduct));

        assertThatThrownBy(() -> orderService.placeOrderFromCart(auth, 10L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unavailable");
        assertThat(cart1.getCartItems()).hasSize(1);

        // 2. Inactive category
        Product inactiveCatProduct = product(101L, "Pista", "900.00", 5, true, false);
        Cart cart2 = new Cart();
        cart2.setUser(user);
        cart2.getCartItems().add(new CartItem(cart2, inactiveCatProduct, 1, new BigDecimal("900.00"), new BigDecimal("900.00")));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart2));
        when(productRepository.findByIdWithCategory(101L)).thenReturn(Optional.of(inactiveCatProduct));

        assertThatThrownBy(() -> orderService.placeOrderFromCart(auth, 10L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unavailable");
        assertThat(cart2.getCartItems()).hasSize(1);

        // 3. Insufficient stock
        Product lowStock = product(102L, "Walnuts", "700.00", 2, true, true);
        Cart cart3 = new Cart();
        cart3.setUser(user);
        cart3.getCartItems().add(new CartItem(cart3, lowStock, 4, new BigDecimal("700.00"), new BigDecimal("2800.00")));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart3));
        when(productRepository.findByIdWithCategory(102L)).thenReturn(Optional.of(lowStock));

        assertThatThrownBy(() -> orderService.placeOrderFromCart(auth, 10L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Insufficient stock");
        assertThat(cart3.getCartItems()).hasSize(1);

        verify(orderRepository, never()).saveAndFlush(any());
        verify(cartRepository, never()).save(any());
    }

    @Test
    void placeOrderFromCartDoesNotClearCartWhenOrderSaveFails() throws Exception {
        User user = customer(1L);
        Authentication auth = authFor(user);
        Address addr = address(10L, user);
        Product almonds = product(100L, "Almonds", "500.00", 5, true, true);

        Cart cart = new Cart();
        cart.setUser(user);
        cart.getCartItems().add(new CartItem(cart, almonds, 2, new BigDecimal("500.00"), new BigDecimal("1000.00")));

        when(profileService.getCurrentUser(auth)).thenReturn(user);
        when(addressRepository.findById(10L)).thenReturn(Optional.of(addr));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(productRepository.findByIdWithCategory(100L)).thenReturn(Optional.of(almonds));
        when(orderRepository.saveAndFlush(any(Order.class))).thenThrow(new IllegalStateException("DB error"));

        assertThatThrownBy(() -> orderService.placeOrderFromCart(auth, 10L))
                .isInstanceOf(IllegalStateException.class);

        assertThat(cart.getCartItems()).hasSize(1);
        verify(cartRepository, never()).save(any());
    }

    @Test
    void customerOrderHistoryAndDetailsEnforceOwnershipAndPreserveSnapshotPrices() throws Exception {
        User owner = customer(1L);
        User attacker = customer(2L);
        Address addr = address(10L, owner);
        // Product price later rose from 500 -> 950 and product was deactivated
        Product product = product(100L, "Almonds", "950.00", 5, false, true);

        Order order = new Order(new BigDecimal("1000.00"), OrderStatus.PLACED, owner);
        order.setOrderId(77L);
        order.setOrderDate(LocalDateTime.of(2026, 11, 29, 12, 0));
        order.setAddress(addr);
        order.getOrderItems().add(new OrderItem(order, product, 2, new BigDecimal("500.00"), new BigDecimal("1000.00")));

        Authentication ownerAuth = authFor(owner);
        Authentication attackerAuth = authFor(attacker);

        when(profileService.getCurrentUser(ownerAuth)).thenReturn(owner);
        when(orderRepository.findByUserIdWithDetails(1L)).thenReturn(List.of(order));
        when(orderRepository.findByIdWithDetails(77L)).thenReturn(Optional.of(order));

        List<OrderViewDTO> history = orderService.getCustomerOrders(ownerAuth);
        assertThat(history).hasSize(1);
        assertThat(history.get(0).getTotalAmount()).isEqualByComparingTo("1000.00");

        OrderViewDTO details = orderService.getCustomerOrderDetails(77L, ownerAuth);
        assertThat(details.getTotalAmount()).isEqualByComparingTo("1000.00");
        assertThat(details.getItems().get(0).getUnitPrice()).isEqualByComparingTo("500.00");
        assertThat(details.getItems().get(0).getSubtotal()).isEqualByComparingTo("1000.00");
        assertThat(details.getItems().get(0).getProductName()).isEqualTo("Almonds");

        when(profileService.getCurrentUser(attackerAuth)).thenReturn(attacker);
        assertThatThrownBy(() -> orderService.getCustomerOrderDetails(77L, attackerAuth))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void adminOrderStatusValidationEnforcesTransitionsWithoutChangingStock() {
        Order order = new Order(new BigDecimal("500.00"), OrderStatus.PLACED, customer(1L));
        order.setOrderId(50L);

        when(orderRepository.findById(50L)).thenReturn(Optional.of(order));

        orderService.updateOrderStatus(50L, OrderStatus.CONFIRMED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);

        orderService.updateOrderStatus(50L, OrderStatus.PACKED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PACKED);

        orderService.updateOrderStatus(50L, OrderStatus.DELIVERED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.DELIVERED);

        assertThatThrownBy(() -> orderService.updateOrderStatus(50L, OrderStatus.PLACED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cannot change order status");

        assertThatThrownBy(() -> orderService.updateOrderStatus(50L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
