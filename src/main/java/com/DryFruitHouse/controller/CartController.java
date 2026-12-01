package com.DryFruitHouse.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import com.DryFruitHouse.service.CartService;

import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @GetMapping
    public String viewCart(Authentication authentication, Model model) {
        model.addAttribute("cart", cartService.getCartView(authentication));
        return "cart/view";
    }

    @PostMapping("/add/{productId}")
    public String addToCart(
            @PathVariable("productId") Long productId,
            @RequestParam(defaultValue = "1") Integer quantity,
            @RequestParam(required = false) String returnTo,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String sort,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            cartService.addToCart(authentication, productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Product added to your cart.");
            redirectAttributes.addFlashAttribute("cartAddedSuccess", Boolean.TRUE);
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }

        return "redirect:" + resolveSafeReturnUrl(returnTo, productId, categoryId, keyword, sort);
    }

    @PostMapping("/increase/{cartItemId}")
    public String increaseQuantity(
            @PathVariable("cartItemId") Long cartItemId,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            cartService.increaseQuantity(authentication, cartItemId);
            redirectAttributes.addFlashAttribute("successMessage", "Quantity increased in your cart.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/cart";
    }

    @PostMapping("/decrease/{cartItemId}")
    public String decreaseQuantity(
            @PathVariable("cartItemId") Long cartItemId,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            cartService.decreaseQuantity(authentication, cartItemId);
            redirectAttributes.addFlashAttribute("successMessage", "Quantity decreased in your cart.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/cart";
    }

    @PostMapping("/update/{cartItemId}")
    public String updateQuantity(
            @PathVariable("cartItemId") Long cartItemId,
            @RequestParam("quantity") Integer quantity,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            cartService.updateQuantity(authentication, cartItemId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Cart quantity updated.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/cart";
    }

    @PostMapping("/remove/{cartItemId}")
    public String removeItem(
            @PathVariable("cartItemId") Long cartItemId,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        cartService.removeCartItem(authentication, cartItemId);
        redirectAttributes.addFlashAttribute("successMessage", "Item removed from your cart.");
        return "redirect:/cart";
    }

    @PostMapping("/clear")
    public String clearCart(
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        cartService.clearCart(authentication);
        redirectAttributes.addFlashAttribute("successMessage", "Your cart has been cleared.");
        return "redirect:/cart";
    }

    private String resolveSafeReturnUrl(
            String returnTo,
            Long productId,
            Long categoryId,
            String keyword,
            String sort) {
        if ("detail".equals(returnTo) && productId != null && productId > 0) {
            return "/products/" + productId;
        }
        if ("home".equals(returnTo)) {
            return "/";
        }
        if ("cart".equals(returnTo)) {
            return "/cart";
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/products");
        if (categoryId != null && categoryId > 0) {
            builder.queryParam("categoryId", categoryId);
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            builder.queryParam("keyword", keyword.trim());
        }
        if ("price_asc".equals(sort) || "price_desc".equals(sort)) {
            builder.queryParam("sort", sort);
        }
        return builder.build().encode().toUriString();
    }
}
