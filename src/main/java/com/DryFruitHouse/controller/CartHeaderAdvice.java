package com.DryFruitHouse.controller;

import java.util.Collections;
import java.util.Map;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.DryFruitHouse.service.CartService;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

@ControllerAdvice(basePackages = "com.DryFruitHouse.controller")
@RequiredArgsConstructor
public class CartHeaderAdvice {

    private final CartService cartService;

    @ModelAttribute("currentPath")
    public String populateCurrentPath(HttpServletRequest request) {
        return request != null ? request.getRequestURI() : "";
    }

    @ModelAttribute("cartItemCount")
    public int populateCartItemCount(Authentication authentication) {
        if (!isAuthenticatedCustomer(authentication)) {
            return 0;
        }
        return cartService.getCartItemCount(authentication);
    }

    @ModelAttribute("cartProductQuantities")
    public Map<Long, Integer> populateCartProductQuantities(Authentication authentication) {
        if (!isAuthenticatedCustomer(authentication)) {
            return Collections.emptyMap();
        }
        return cartService.getCartProductQuantities(authentication);
    }

    private boolean isAuthenticatedCustomer(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return false;
        }

        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if ("ROLE_CUSTOMER".equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
