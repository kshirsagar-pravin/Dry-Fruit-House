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

import com.DryFruitHouse.dto.PaymentCheckoutDTO;
import com.DryFruitHouse.dto.PaymentResultDTO;
import com.DryFruitHouse.service.PaymentService;

import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping("/initiate/{orderId}")
    public String initiatePayment(
            @PathVariable("orderId") Long orderId,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            paymentService.initiatePayment(orderId, authentication);
            return "redirect:/payments/checkout/" + orderId;
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/orders/" + orderId;
        }
    }

    @GetMapping("/checkout/{orderId}")
    public String showPaymentCheckout(
            @PathVariable("orderId") Long orderId,
            Authentication authentication,
            Model model,
            RedirectAttributes redirectAttributes) {

        try {
            PaymentCheckoutDTO checkout = paymentService.getPendingPaymentCheckout(orderId, authentication);
            model.addAttribute("paymentCheckout", checkout);
            return "payment/checkout";
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/orders/" + orderId;
        }
    }

    @PostMapping("/verify")
    public String verifyPayment(
            @RequestParam("orderId") Long orderId,
            @RequestParam(value = "razorpay_order_id", required = false) String razorpayOrderId,
            @RequestParam(value = "razorpay_payment_id", required = false) String razorpayPaymentId,
            @RequestParam(value = "razorpay_signature", required = false) String razorpaySignature,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            PaymentResultDTO result = paymentService.verifyPayment(
                    orderId, razorpayOrderId, razorpayPaymentId, razorpaySignature, authentication);

            if ("SUCCESS".equals(result.getOutcome())) {
                redirectAttributes.addFlashAttribute("successMessage", result.getMessage());
            } else {
                redirectAttributes.addFlashAttribute("errorMessage", result.getMessage());
            }
            return "redirect:/payments/result/" + orderId;
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/payments/result/" + orderId;
        }
    }

    @PostMapping("/failure")
    public String markPaymentFailed(
            @RequestParam("orderId") Long orderId,
            @RequestParam(value = "razorpay_order_id", required = false) String razorpayOrderId,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            PaymentResultDTO result = paymentService.markPaymentFailed(orderId, razorpayOrderId, authentication);
            redirectAttributes.addFlashAttribute("errorMessage", result.getMessage());
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/payments/result/" + orderId;
    }

    @GetMapping("/result/{orderId}")
    public String showPaymentResult(
            @PathVariable("orderId") Long orderId,
            Authentication authentication,
            Model model) {

        PaymentResultDTO result = paymentService.getPaymentResult(orderId, authentication);
        model.addAttribute("paymentResult", result);
        return "payment/result";
    }
}
