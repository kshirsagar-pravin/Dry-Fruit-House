package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.CartViewDTO;
import com.DryFruitHouse.entity.Cart;
import com.DryFruitHouse.entity.CartItem;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.CartItemRepository;
import com.DryFruitHouse.repository.CartRepository;
import com.DryFruitHouse.repository.ProductRepository;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    @Mock
    private CartRepository cartRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProfileService profileService;

    @InjectMocks
    private CartServiceImpl cartService;

    private User customer(Long id) {
        User u = new User("Customer " + id, "cust" + id + "@gmail.com", null, null,
                UserRole.CUSTOMER, AuthProvider.GOOGLE, "uid-" + id, true, true);
        u.setUserId(id);
        return u;
    }

    private Authentication authFor(User u) {
        CustomUserDetails details = new CustomUserDetails(u);
        return new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
    }

    private Product activeProduct(Long id, String name, String price, int stock) {
        Category cat = new Category("Nuts", null, null);
        cat.setIsActive(true);
        Product p = new Product(name, "Desc", new BigDecimal("500.00"), new BigDecimal(price), stock, "/images/p.jpg", cat);
        p.setProductId(id);
        p.setIsActive(true);
        return p;
    }

    @Test
    void addToCartCreatesNewCartAndAccumulatesQuantityWithoutDuplicates() {
        User user = customer(1L);
        Authentication auth = authFor(user);
        Product almonds = activeProduct(10L, "Almonds", "600.00", 10);

        java.util.concurrent.atomic.AtomicReference<Cart> storedCart = new java.util.concurrent.atomic.AtomicReference<>();

        when(profileService.getCurrentUser(auth)).thenReturn(user);
        when(productRepository.findByIdWithCategory(10L)).thenReturn(Optional.of(almonds));
        when(cartRepository.findByUserIdWithItems(1L)).thenAnswer(inv -> Optional.ofNullable(storedCart.get()));
        when(cartRepository.save(any(Cart.class))).thenAnswer(inv -> {
            Cart arg = inv.getArgument(0);
            storedCart.set(arg);
            return arg;
        });

        // First add: creates cart & item with qty 2
        cartService.addToCart(auth, 10L, 2);
        Cart cart = storedCart.get();
        assertThat(cart).isNotNull();
        assertThat(cart.getCartItems()).hasSize(1);
        assertThat(cart.getCartItems().get(0).getQuantity()).isEqualTo(2);
        assertThat(cart.getCartItems().get(0).getSubtotal()).isEqualByComparingTo("1200.00");

        // Second add same product: increments qty to 5, still 1 CartItem
        cartService.addToCart(auth, 10L, 3);
        assertThat(cart.getCartItems()).hasSize(1);
        assertThat(cart.getCartItems().get(0).getQuantity()).isEqualTo(5);
        assertThat(cart.getCartItems().get(0).getSubtotal()).isEqualByComparingTo("3000.00");
        assertThat(almonds.getStockQuantity()).isEqualTo(10); // Stock never deducted in cart
    }

    @Test
    void addToCartRejectsInvalidQuantityOutOfStockInactiveAndOverStock() {
        User user = customer(1L);
        Authentication auth = authFor(user);

        assertThatThrownBy(() -> cartService.addToCart(auth, 10L, 0))
                .isInstanceOf(IllegalArgumentException.class);

        Product outOfStock = activeProduct(11L, "Cashew", "500.00", 0);
        when(profileService.getCurrentUser(auth)).thenReturn(user);
        when(productRepository.findByIdWithCategory(11L)).thenReturn(Optional.of(outOfStock));
        assertThatThrownBy(() -> cartService.addToCart(auth, 11L, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("out of stock");

        Product inactive = activeProduct(12L, "Old Figs", "400.00", 5);
        inactive.setIsActive(false);
        when(productRepository.findByIdWithCategory(12L)).thenReturn(Optional.of(inactive));
        assertThatThrownBy(() -> cartService.addToCart(auth, 12L, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unavailable");

        Product lowStock = activeProduct(13L, "Walnuts", "700.00", 3);
        Cart cart = new Cart();
        cart.setUser(user);
        when(productRepository.findByIdWithCategory(13L)).thenReturn(Optional.of(lowStock));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        assertThatThrownBy(() -> cartService.addToCart(auth, 13L, 4))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds available stock");
    }

    @Test
    void getCartViewReflectsCurrentProductPriceAndStockWarnings() {
        User user = customer(1L);
        Authentication auth = authFor(user);
        Product product = activeProduct(10L, "Almonds", "750.00", 2); // price changed & stock dropped to 2

        Cart cart = new Cart();
        cart.setUser(user);
        CartItem item = new CartItem(cart, product, 4, new BigDecimal("600.00"), new BigDecimal("2400.00"));
        item.setCartItemId(50L);
        cart.getCartItems().add(item);

        when(profileService.getCurrentUser(auth)).thenReturn(user);
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        when(cartRepository.save(any(Cart.class))).thenAnswer(inv -> inv.getArgument(0));

        CartViewDTO view = cartService.getCartView(auth);

        assertThat(view.getCartTotal()).isEqualByComparingTo("3000.00");
        assertThat(view.getTotalQuantity()).isEqualTo(4);
        assertThat(view.isHasStockWarnings()).isTrue();
        assertThat(view.getItems().get(0).getStockWarning()).contains("Only 2 unit(s) available");
    }

    @Test
    void increaseDecreaseUpdateRemoveAndClearWorkForOwner() {
        User user = customer(1L);
        Authentication auth = authFor(user);
        Product product = activeProduct(10L, "Almonds", "500.00", 5);

        Cart cart = new Cart();
        cart.setUser(user);
        CartItem item = new CartItem(cart, product, 2, new BigDecimal("500.00"), new BigDecimal("1000.00"));
        item.setCartItemId(20L);
        cart.getCartItems().add(item);

        when(profileService.getCurrentUser(auth)).thenReturn(user);
        when(cartItemRepository.findById(20L)).thenReturn(Optional.of(item));

        cartService.increaseQuantity(auth, 20L);
        assertThat(item.getQuantity()).isEqualTo(3);

        cartService.decreaseQuantity(auth, 20L);
        assertThat(item.getQuantity()).isEqualTo(2);

        cartService.updateQuantity(auth, 20L, 5);
        assertThat(item.getQuantity()).isEqualTo(5);
        assertThat(item.getSubtotal()).isEqualByComparingTo("2500.00");

        // Cannot exceed stock
        assertThatThrownBy(() -> cartService.increaseQuantity(auth, 20L))
                .isInstanceOf(IllegalArgumentException.class);

        // Cannot decrease below 1
        item.setQuantity(1);
        assertThatThrownBy(() -> cartService.decreaseQuantity(auth, 20L))
                .isInstanceOf(IllegalArgumentException.class);

        // Remove item
        cartService.removeCartItem(auth, 20L);
        assertThat(cart.getCartItems()).isEmpty();

        // Clear cart
        cart.getCartItems().add(item);
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));
        cartService.clearCart(auth);
        assertThat(cart.getCartItems()).isEmpty();
    }

    @Test
    void crossCustomerCartItemAccessThrowsAccessDenied() {
        User owner = customer(1L);
        User attacker = customer(2L);
        Authentication attackerAuth = authFor(attacker);

        Cart ownersCart = new Cart();
        ownersCart.setUser(owner);
        CartItem ownersItem = new CartItem(ownersCart, activeProduct(10L, "Almonds", "500.00", 5),
                1, new BigDecimal("500.00"), new BigDecimal("500.00"));
        ownersItem.setCartItemId(99L);

        when(profileService.getCurrentUser(attackerAuth)).thenReturn(attacker);
        when(cartItemRepository.findById(99L)).thenReturn(Optional.of(ownersItem));

        assertThatThrownBy(() -> cartService.updateQuantity(attackerAuth, 99L, 2))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> cartService.removeCartItem(attackerAuth, 99L))
                .isInstanceOf(AccessDeniedException.class);

        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void getCartProductQuantitiesReturnsEmptyForAnonymousAndMappedForCustomer() {
        assertThat(cartService.getCartProductQuantities(null)).isEmpty();

        User user = customer(1L);
        Authentication auth = authFor(user);
        Product almonds = activeProduct(10L, "Almonds", "600.00", 8);
        Product cashews = activeProduct(11L, "Cashews", "700.00", 6);

        Cart cart = new Cart();
        cart.setUser(user);
        cart.getCartItems().add(new CartItem(cart, almonds, 2, new BigDecimal("600.00"), new BigDecimal("1200.00")));
        cart.getCartItems().add(new CartItem(cart, cashews, 3, new BigDecimal("700.00"), new BigDecimal("2100.00")));

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(cartRepository.findByUserIdWithItems(1L)).thenReturn(Optional.of(cart));

        assertThat(cartService.getCartProductQuantities(auth))
                .containsEntry(10L, 2)
                .containsEntry(11L, 3);
    }
}
