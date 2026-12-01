package com.DryFruitHouse.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import com.DryFruitHouse.service.OrderService;

import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @GetMapping
    public String listOrders(Authentication authentication, Model model) {
        model.addAttribute("orders", orderService.getCustomerOrders(authentication));
        return "order/list";
    }

    @GetMapping("/{orderId}")
    public String viewOrderDetails(
            @PathVariable("orderId") Long orderId,
            Authentication authentication,
            Model model) {

        model.addAttribute("order", orderService.getCustomerOrderDetails(orderId, authentication));
        return "order/detail";
    }
}
