package com.DryFruitHouse.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.DryFruitHouse.dto.CartViewDTO;
import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.service.AddressService;
import com.DryFruitHouse.service.CartService;
import com.DryFruitHouse.service.OrderService;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/checkout")
@RequiredArgsConstructor
public class CheckoutController {

    private static final String SESSION_CHECKOUT_TOKEN = "checkoutSubmitToken";

    private final CartService cartService;
    private final AddressService addressService;
    private final OrderService orderService;

    @GetMapping
    public String showCheckoutPage(
            Authentication authentication,
            HttpSession session,
            Model model,
            RedirectAttributes redirectAttributes) {

        CartViewDTO cart = cartService.getCartView(authentication);
        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Your cart is empty. Add items before checking out.");
            return "redirect:/cart";
        }

        List<Address> addresses = addressService.getAddressesForCurrentUser(authentication);
        Long selectedAddressId = resolveDefaultAddressId(addresses);

        String checkoutToken = UUID.randomUUID().toString();
        session.setAttribute(SESSION_CHECKOUT_TOKEN, checkoutToken);

        model.addAttribute("cart", cart);
        model.addAttribute("addresses", addresses);
        model.addAttribute("selectedAddressId", selectedAddressId);
        model.addAttribute("checkoutToken", checkoutToken);
        return "order/checkout";
    }

    @PostMapping("/confirm")
    public String confirmOrder(
            @RequestParam(value = "addressId", required = false) Long addressId,
            @RequestParam(value = "checkoutToken", required = false) String submittedToken,
            HttpSession session,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        String sessionToken = (String) session.getAttribute(SESSION_CHECKOUT_TOKEN);
        if (sessionToken != null && !sessionToken.equals(submittedToken)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Checkout session expired or does not match. Please review your order.");
            return "redirect:/checkout";
        }
        if (sessionToken == null && submittedToken != null) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "This order has already been submitted.");
            return "redirect:/orders";
        }

        try {
            Order order = orderService.placeOrderFromCart(authentication, addressId);
            session.removeAttribute(SESSION_CHECKOUT_TOKEN);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Order #" + order.getOrderId() + " placed successfully!");
            return "redirect:/orders/" + order.getOrderId();
        } catch (IllegalArgumentException | ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/checkout";
        }
    }

    private Long resolveDefaultAddressId(List<Address> addresses) {
        if (addresses == null || addresses.isEmpty()) {
            return null;
        }
        for (Address address : addresses) {
            if (Boolean.TRUE.equals(address.getIsDefault())) {
                return address.getAddressId();
            }
        }
        return addresses.get(0).getAddressId();
    }
}
