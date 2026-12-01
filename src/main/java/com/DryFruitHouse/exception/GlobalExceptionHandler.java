package com.DryFruitHouse.exception;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpServletRequest;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public String handleNotFound(
            ResourceNotFoundException ex,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        return resolveRedirectTarget(request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public String handleTypeMismatch(
            MethodArgumentTypeMismatchException ex,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("errorMessage", "Invalid ID format in request.");
        return resolveRedirectTarget(request);
    }

    private String resolveRedirectTarget(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri != null && uri.startsWith("/admin/categories")) {
            return "redirect:/admin/categories";
        }
        if (uri != null && uri.startsWith("/admin/products")) {
            return "redirect:/admin/products";
        }
        if (uri != null && uri.startsWith("/addresses")) {
            return "redirect:/addresses";
        }
        if (uri != null && uri.startsWith("/profile")) {
            return "redirect:/";
        }
        if (uri != null && uri.startsWith("/payments")) {
            return "redirect:/orders";
        }
        if (uri != null && uri.startsWith("/admin/orders")) {
            return "redirect:/admin/orders";
        }
        if (uri != null && uri.startsWith("/orders")) {
            return "redirect:/orders";
        }
        if (uri != null && uri.startsWith("/checkout")) {
            return "redirect:/checkout";
        }
        if (uri != null && uri.startsWith("/cart/add")) {
            return "redirect:/products";
        }
        if (uri != null && uri.startsWith("/cart")) {
            return "redirect:/cart";
        }
        return "redirect:/products";
    }
}
