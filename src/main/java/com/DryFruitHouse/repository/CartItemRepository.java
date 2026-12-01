package com.DryFruitHouse.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.DryFruitHouse.entity.CartItem;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    List<CartItem> findByCartCartIdOrderByCartItemIdAsc(Long cartId);

    Optional<CartItem> findByCartCartIdAndProductProductId(Long cartId, Long productId);

    Optional<CartItem> findByCartItemIdAndCartUserUserId(Long cartItemId, Long userId);
}
