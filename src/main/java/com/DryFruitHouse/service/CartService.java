package com.DryFruitHouse.service;

import java.util.Map;

import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.CartViewDTO;

public interface CartService {

    CartViewDTO getCartView(Authentication authentication);

    void addToCart(Authentication authentication, Long productId, Integer quantity);

    void updateQuantity(Authentication authentication, Long cartItemId, Integer quantity);

    void increaseQuantity(Authentication authentication, Long cartItemId);

    void decreaseQuantity(Authentication authentication, Long cartItemId);

    void removeCartItem(Authentication authentication, Long cartItemId);

    void clearCart(Authentication authentication);

    int getCartItemCount(Authentication authentication);

    Map<Long, Integer> getCartProductQuantities(Authentication authentication);
}
