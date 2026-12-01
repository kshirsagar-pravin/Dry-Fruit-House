package com.DryFruitHouse.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.service.OrderService;

import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final OrderService orderService;

    @GetMapping
    public String listAllOrders(
            @RequestParam(value = "status", required = false) OrderStatus status,
            Model model) {

        model.addAttribute("orders", orderService.getAllOrders(status));
        model.addAttribute("selectedStatus", status);
        model.addAttribute("allStatuses", OrderStatus.values());
        return "admin/order-list";
    }

    @GetMapping("/{orderId}")
    public String viewOrderDetails(@PathVariable("orderId") Long orderId, Model model) {
        model.addAttribute("order", orderService.getAdminOrderDetails(orderId));
        return "admin/order-detail";
    }

    @PostMapping("/{orderId}/status")
    public String updateOrderStatus(
            @PathVariable("orderId") Long orderId,
            @RequestParam(value = "orderStatus", required = false) OrderStatus orderStatus,
            @RequestParam(value = "returnTo", required = false) String returnTo,
            RedirectAttributes redirectAttributes) {

        try {
            orderService.updateOrderStatus(orderId, orderStatus);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Order #" + orderId + " status updated to " + orderStatus + ".");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }

        if ("list".equals(returnTo)) {
            return "redirect:/admin/orders";
        }
        return "redirect:/admin/orders/" + orderId;
    }
}
