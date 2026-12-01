package com.DryFruitHouse.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import com.DryFruitHouse.entity.Cart;
import com.DryFruitHouse.entity.CartItem;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;

import jakarta.persistence.EntityManager;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CartRepositoryTest {

    @Autowired
    private CartRepository cartRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void saveFetchAndOrphanRemoveCartItems() {
        User user = userRepository.saveAndFlush(new User(
                "Sneha Joshi",
                "sneha.cart@example.com",
                null,
                "9988776655",
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "firebase-uid-cart-1",
                true,
                true
        ));
        Category category = categoryRepository.saveAndFlush(new Category("Cashews", "Whole cashews", "cashew.jpg"));
        Product cashew = productRepository.saveAndFlush(new Product(
                "W320 Cashew", "Whole W320 grade",
                new BigDecimal("500.00"), new BigDecimal("550.00"), 25, "w320.jpg", category
        ));

        Cart cart = new Cart();
        cart.setUser(user);
        cart.getCartItems().add(new CartItem(cart, cashew, 2, new BigDecimal("550.00"), new BigDecimal("1100.00")));

        cart = cartRepository.saveAndFlush(cart);
        entityManager.clear();

        Optional<Cart> fetched = cartRepository.findByUserIdWithItems(user.getUserId());
        assertThat(fetched).isPresent();
        assertThat(fetched.get().getCartItems()).hasSize(1);
        assertThat(fetched.get().getCartItems().get(0).getProduct().getProductName()).isEqualTo("W320 Cashew");

        // Verify orphanRemoval deletes removed CartItem rows
        fetched.get().getCartItems().clear();
        cartRepository.saveAndFlush(fetched.get());
        entityManager.clear();

        Optional<Cart> afterClear = cartRepository.findByUserIdWithItems(user.getUserId());
        assertThat(afterClear).isPresent();
        assertThat(afterClear.get().getCartItems()).isEmpty();
    }
}
