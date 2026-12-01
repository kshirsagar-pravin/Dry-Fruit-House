package com.DryFruitHouse.service;

import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.PaymentCheckoutDTO;
import com.DryFruitHouse.dto.PaymentResultDTO;

public interface PaymentService {

    PaymentCheckoutDTO initiatePayment(Long orderId, Authentication authentication);

    PaymentCheckoutDTO getPendingPaymentCheckout(Long orderId, Authentication authentication);

    PaymentResultDTO verifyPayment(
            Long orderId,
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature,
            Authentication authentication);

    PaymentResultDTO markPaymentFailed(Long orderId, String razorpayOrderId, Authentication authentication);

    PaymentResultDTO getPaymentResult(Long orderId, Authentication authentication);

    void handleWebhook(String rawPayload, String webhookSignature);
}
