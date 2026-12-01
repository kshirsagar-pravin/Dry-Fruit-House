package com.DryFruitHouse.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.dto.CartItemViewDTO;
import com.DryFruitHouse.dto.CartViewDTO;
import com.DryFruitHouse.entity.Cart;
import com.DryFruitHouse.entity.CartItem;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.CartItemRepository;
import com.DryFruitHouse.repository.CartRepository;
import com.DryFruitHouse.repository.ProductRepository;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final ProfileService profileService;

    @Override
    @Transactional
    public CartViewDTO getCartView(Authentication authentication) {
        User currentUser = profileService.getCurrentUser(authentication);
        Cart cart = getOrCreateCart(currentUser);

        List<CartItemViewDTO> itemViews = new ArrayList<>();
        BigDecimal cartTotal = BigDecimal.ZERO;
        int totalQuantity = 0;
        boolean hasStockWarnings = false;
        boolean cartDirty = false;

        for (CartItem item : cart.getCartItems()) {
            Product product = item.getProduct();
            BigDecimal currentPrice = product.getPrice();
            BigDecimal subtotal = currentPrice.multiply(BigDecimal.valueOf(item.getQuantity()));

            if (item.getUnitPrice().compareTo(currentPrice) != 0
                    || item.getSubtotal().compareTo(subtotal) != 0) {
                item.setUnitPrice(currentPrice);
                item.setSubtotal(subtotal);
                cartDirty = true;
            }

            boolean productActive = Boolean.TRUE.equals(product.getIsActive())
                    && (product.getCategory() == null || Boolean.TRUE.equals(product.getCategory().getIsActive()));
            int availableStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;

            String stockWarning = null;
            if (!productActive) {
                stockWarning = "This product is currently unavailable. Please remove it from your cart.";
                hasStockWarnings = true;
            } else if (availableStock <= 0) {
                stockWarning = "This product is currently out of stock. Please remove it from your cart.";
                hasStockWarnings = true;
            } else if (item.getQuantity() > availableStock) {
                stockWarning = "Only " + availableStock + " unit(s) available in stock (you have "
                        + item.getQuantity() + " in cart). Please reduce quantity.";
                hasStockWarnings = true;
            }

            itemViews.add(new CartItemViewDTO(
                    item.getCartItemId(),
                    product.getProductId(),
                    product.getProductName(),
                    product.getProductImage(),
                    product.getWeight(),
                    currentPrice,
                    item.getQuantity(),
                    subtotal,
                    availableStock,
                    productActive && availableStock > 0,
                    stockWarning
            ));

            cartTotal = cartTotal.add(subtotal);
            totalQuantity += item.getQuantity();
        }

        if (cartDirty) {
            cartRepository.save(cart);
        }

        return new CartViewDTO(itemViews, cartTotal, totalQuantity, hasStockWarnings);
    }

    @Override
    @Transactional
    public void addToCart(Authentication authentication, Long productId, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }
        if (productId == null || productId <= 0) {
            throw new ResourceNotFoundException("Product not found.");
        }

        User currentUser = profileService.getCurrentUser(authentication);
        Product product = productRepository.findByIdWithCategory(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found."));

        validateProductIsOrderable(product);

        Cart cart = getOrCreateCart(currentUser);
        CartItem existingItem = findItemInCart(cart, productId);

        int availableStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
        if (existingItem != null) {
            int updatedQty = existingItem.getQuantity() + quantity;
            if (updatedQty > availableStock) {
                throw new IllegalArgumentException(
                        "Cannot add " + quantity + " more unit(s). Only " + availableStock
                                + " available in stock (you already have " + existingItem.getQuantity() + " in cart).");
            }
            existingItem.setQuantity(updatedQty);
            existingItem.setUnitPrice(product.getPrice());
            existingItem.setSubtotal(product.getPrice().multiply(BigDecimal.valueOf(updatedQty)));
        } else {
            if (quantity > availableStock) {
                throw new IllegalArgumentException(
                        "Requested quantity exceeds available stock (" + availableStock + " available).");
            }
            BigDecimal unitPrice = product.getPrice();
            BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
            CartItem newItem = new CartItem(cart, product, quantity, unitPrice, subtotal);
            cart.getCartItems().add(newItem);
        }

        cartRepository.save(cart);
    }

    @Override
    @Transactional
    public void updateQuantity(Authentication authentication, Long cartItemId, Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be at least 1.");
        }

        User currentUser = profileService.getCurrentUser(authentication);
        CartItem item = getOwnedCartItem(cartItemId, currentUser.getUserId());
        Product product = item.getProduct();

        validateProductIsOrderable(product);

        int availableStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
        if (quantity > availableStock) {
            throw new IllegalArgumentException(
                    "Only " + availableStock + " unit(s) of '" + product.getProductName() + "' available in stock.");
        }

        item.setQuantity(quantity);
        item.setUnitPrice(product.getPrice());
        item.setSubtotal(product.getPrice().multiply(BigDecimal.valueOf(quantity)));
        cartItemRepository.save(item);
    }

    @Override
    @Transactional
    public void increaseQuantity(Authentication authentication, Long cartItemId) {
        User currentUser = profileService.getCurrentUser(authentication);
        CartItem item = getOwnedCartItem(cartItemId, currentUser.getUserId());
        Product product = item.getProduct();

        validateProductIsOrderable(product);

        int nextQuantity = item.getQuantity() + 1;
        int availableStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
        if (nextQuantity > availableStock) {
            throw new IllegalArgumentException(
                    "Cannot increase quantity. Only " + availableStock + " unit(s) available in stock.");
        }

        item.setQuantity(nextQuantity);
        item.setUnitPrice(product.getPrice());
        item.setSubtotal(product.getPrice().multiply(BigDecimal.valueOf(nextQuantity)));
        cartItemRepository.save(item);
    }

    @Override
    @Transactional
    public void decreaseQuantity(Authentication authentication, Long cartItemId) {
        User currentUser = profileService.getCurrentUser(authentication);
        CartItem item = getOwnedCartItem(cartItemId, currentUser.getUserId());

        if (item.getQuantity() <= 1) {
            throw new IllegalArgumentException(
                    "Minimum quantity is 1. Use Remove to delete this item from your cart.");
        }

        int nextQuantity = item.getQuantity() - 1;
        BigDecimal currentPrice = item.getProduct().getPrice();
        item.setQuantity(nextQuantity);
        item.setUnitPrice(currentPrice);
        item.setSubtotal(currentPrice.multiply(BigDecimal.valueOf(nextQuantity)));
        cartItemRepository.save(item);
    }

    @Override
    @Transactional
    public void removeCartItem(Authentication authentication, Long cartItemId) {
        User currentUser = profileService.getCurrentUser(authentication);
        CartItem ownedItem = getOwnedCartItem(cartItemId, currentUser.getUserId());
        Cart cart = ownedItem.getCart();

        Iterator<CartItem> iterator = cart.getCartItems().iterator();
        while (iterator.hasNext()) {
            CartItem item = iterator.next();
            if (item.getCartItemId().equals(ownedItem.getCartItemId())) {
                iterator.remove();
                break;
            }
        }
        cartRepository.save(cart);
    }

    @Override
    @Transactional
    public void clearCart(Authentication authentication) {
        User currentUser = profileService.getCurrentUser(authentication);
        Optional<Cart> existingCart = cartRepository.findByUserIdWithItems(currentUser.getUserId());
        if (existingCart.isPresent()) {
            Cart cart = existingCart.get();
            cart.getCartItems().clear();
            cartRepository.save(cart);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public int getCartItemCount(Authentication authentication) {
        Optional<Cart> cartOpt = findCartSafely(authentication);
        if (cartOpt.isEmpty()) {
            return 0;
        }

        int total = 0;
        for (CartItem item : cartOpt.get().getCartItems()) {
            total += item.getQuantity();
        }
        return total;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Integer> getCartProductQuantities(Authentication authentication) {
        Optional<Cart> cartOpt = findCartSafely(authentication);
        if (cartOpt.isEmpty() || cartOpt.get().getCartItems().isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (CartItem item : cartOpt.get().getCartItems()) {
            if (item.getProduct() != null && item.getProduct().getProductId() != null) {
                quantities.merge(item.getProduct().getProductId(), item.getQuantity(), Integer::sum);
            }
        }
        return Collections.unmodifiableMap(quantities);
    }

    private Optional<Cart> findCartSafely(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }

        User user = findUserSafely(authentication);
        if (user == null) {
            return Optional.empty();
        }

        return cartRepository.findByUserIdWithItems(user.getUserId());
    }

    private Cart getOrCreateCart(User user) {
        Optional<Cart> existing = cartRepository.findByUserIdWithItems(user.getUserId());
        if (existing.isPresent()) {
            return existing.get();
        }
        Cart cart = new Cart();
        cart.setUser(user);
        cart.setCartItems(new ArrayList<>());
        return cartRepository.save(cart);
    }

    private CartItem getOwnedCartItem(Long cartItemId, Long currentUserId) {
        if (cartItemId == null || cartItemId <= 0) {
            throw new ResourceNotFoundException("Cart item not found.");
        }

        CartItem item = cartItemRepository.findById(cartItemId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found."));

        if (!item.getCart().getUser().getUserId().equals(currentUserId)) {
            throw new AccessDeniedException("You do not have permission to access this cart item.");
        }
        return item;
    }

    private CartItem findItemInCart(Cart cart, Long productId) {
        for (CartItem item : cart.getCartItems()) {
            if (item.getProduct() != null && item.getProduct().getProductId().equals(productId)) {
                return item;
            }
        }
        return null;
    }

    private void validateProductIsOrderable(Product product) {
        boolean productActive = Boolean.TRUE.equals(product.getIsActive());
        boolean categoryActive = product.getCategory() == null || Boolean.TRUE.equals(product.getCategory().getIsActive());

        if (!productActive || !categoryActive) {
            throw new IllegalArgumentException("This product is currently unavailable.");
        }
        if (product.getStockQuantity() == null || product.getStockQuantity() <= 0) {
            throw new IllegalArgumentException("This product is currently out of stock.");
        }
    }

    private User findUserSafely(Authentication authentication) {
        Object principal = authentication.getPrincipal();
        if (principal instanceof CustomUserDetails details && details.getUserId() != null) {
            return userRepository.findById(details.getUserId()).orElse(null);
        }
        String username = authentication.getName();
        return userRepository.findByEmail(username)
                .or(() -> userRepository.findByProviderUserId(username))
                .orElse(null);
    }
}
