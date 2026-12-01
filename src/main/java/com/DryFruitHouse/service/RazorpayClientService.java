package com.DryFruitHouse.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONObject;
import org.springframework.stereotype.Service;

import com.DryFruitHouse.config.RazorpayConfig;
import com.razorpay.Order;
import com.razorpay.Payment;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpayClientService {

    private final RazorpayConfig razorpayConfig;

    public boolean isConfigured() {
        return razorpayConfig.isTestModeConfigured();
    }

    public boolean isWebhookConfigured() {
        return razorpayConfig.isWebhookConfigured();
    }

    public String getPublicKeyId() {
        ensureConfigured();
        return razorpayConfig.getKeyId().trim();
    }

    public String createOrder(Long appOrderId, long amountInPaise) {
        ensureConfigured();
        if (amountInPaise <= 0) {
            throw new IllegalArgumentException("Order amount must be greater than zero.");
        }

        try {
            RazorpayClient client = createClient();
            JSONObject orderRequest = new JSONObject();
            orderRequest.put("amount", amountInPaise);
            orderRequest.put("currency", "INR");
            orderRequest.put("receipt", "order_" + appOrderId);

            Order razorpayOrder = client.orders.create(orderRequest);
            String razorpayOrderId = razorpayOrder.get("id");
            if (razorpayOrderId == null || razorpayOrderId.isBlank()) {
                throw new IllegalStateException("Razorpay did not return a valid order ID.");
            }
            return razorpayOrderId;
        } catch (RazorpayException ex) {
            log.error("Failed to create Razorpay order for application order {}: {}", appOrderId, ex.getMessage());
            throw new IllegalStateException("Unable to initiate Razorpay payment right now. Please try again.");
        }
    }

    public boolean verifyPaymentSignature(String razorpayOrderId, String razorpayPaymentId, String razorpaySignature) {
        ensureConfigured();
        if (isBlank(razorpayOrderId) || isBlank(razorpayPaymentId) || isBlank(razorpaySignature)) {
            return false;
        }

        try {
            JSONObject options = new JSONObject();
            options.put("razorpay_order_id", razorpayOrderId);
            options.put("razorpay_payment_id", razorpayPaymentId);
            options.put("razorpay_signature", razorpaySignature);
            return Utils.verifyPaymentSignature(options, razorpayConfig.getKeySecret().trim());
        } catch (RazorpayException ex) {
            log.warn("Razorpay signature verification error for order {}: {}", razorpayOrderId, ex.getMessage());
            return false;
        }
    }

    public RazorpayPaymentDetails fetchPayment(String razorpayPaymentId) {
        ensureConfigured();
        if (isBlank(razorpayPaymentId)) {
            throw new IllegalArgumentException("Razorpay payment ID is required.");
        }

        try {
            RazorpayClient client = createClient();
            Payment payment = client.payments.fetch(razorpayPaymentId);

            return mapPaymentDetails(payment);
        } catch (RazorpayException ex) {
            log.error("Failed to fetch Razorpay payment {}: {}", razorpayPaymentId, ex.getMessage());
            throw new IllegalStateException("Unable to verify payment status with Razorpay right now. Please try again.");
        }
    }

    public List<RazorpayPaymentDetails> fetchPaymentsForOrder(String razorpayOrderId) {
        ensureConfigured();
        if (isBlank(razorpayOrderId)) {
            return Collections.emptyList();
        }

        try {
            RazorpayClient client = createClient();
            List<Payment> payments = client.orders.fetchPayments(razorpayOrderId);
            if (payments == null || payments.isEmpty()) {
                return Collections.emptyList();
            }
            List<RazorpayPaymentDetails> results = new ArrayList<>(payments.size());
            for (Payment payment : payments) {
                results.add(mapPaymentDetails(payment));
            }
            return results;
        } catch (RazorpayException ex) {
            log.warn("Failed to fetch Razorpay payments for order {}: {}", razorpayOrderId, ex.getMessage());
            throw new IllegalStateException("Unable to check Razorpay order payment status right now.");
        }
    }

    private RazorpayPaymentDetails mapPaymentDetails(Payment payment) {
        Object amountObj = payment.get("amount");
        long amountInPaise = amountObj instanceof Number ? ((Number) amountObj).longValue() : -1L;

        return new RazorpayPaymentDetails(
                payment.get("id"),
                payment.get("order_id"),
                payment.get("status"),
                amountInPaise,
                payment.get("currency"),
                payment.get("method")
        );
    }

    public boolean verifyWebhookSignature(String payload, String signature) {
        if (!isWebhookConfigured() || payload == null || isBlank(signature)) {
            return false;
        }
        try {
            return Utils.verifyWebhookSignature(payload, signature, razorpayConfig.getWebhookSecret().trim());
        } catch (RazorpayException ex) {
            log.warn("Razorpay webhook signature verification error: {}", ex.getMessage());
            return false;
        }
    }

    protected RazorpayClient createClient() throws RazorpayException {
        return new RazorpayClient(razorpayConfig.getKeyId().trim(), razorpayConfig.getKeySecret().trim());
    }

    private void ensureConfigured() {
        if (razorpayConfig.isLiveKeyConfigured()) {
            throw new IllegalStateException(
                    "Live Mode Razorpay keys are blocked in Phase 8. Configure Test Mode keys only.");
        }
        if (!razorpayConfig.isTestModeConfigured()) {
            throw new IllegalStateException(
                    "Razorpay Test Mode credentials are not configured. Set RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET.");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    public record RazorpayPaymentDetails(
            String paymentId,
            String razorpayOrderId,
            String status,
            long amountInPaise,
            String currency,
            String method) {
    }
}
