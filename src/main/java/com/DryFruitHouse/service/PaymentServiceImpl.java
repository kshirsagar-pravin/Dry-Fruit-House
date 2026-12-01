package com.DryFruitHouse.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.dto.PaymentCheckoutDTO;
import com.DryFruitHouse.dto.PaymentResultDTO;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.Payment;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.PaymentMode;
import com.DryFruitHouse.enums.PaymentStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.PaymentRepository;
import com.DryFruitHouse.service.RazorpayClientService.RazorpayPaymentDetails;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentServiceImpl implements PaymentService {

    private static final String CURRENCY_INR = "INR";
    private static final String GATEWAY_RAZORPAY = "RAZORPAY";

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final ProfileService profileService;
    private final RazorpayClientService razorpayClientService;

    @Override
    @Transactional
    public PaymentCheckoutDTO initiatePayment(Long orderId, Authentication authentication) {
        User currentUser = requireCustomer(authentication);
        Order order = getOwnedOrder(orderId, currentUser);

        Optional<Payment> existingOpt = paymentRepository.findByOrderOrderId(order.getOrderId());
        if (existingOpt.isPresent() && existingOpt.get().getPaymentStatus() == PaymentStatus.SUCCESS) {
            throw new IllegalStateException("This order has already been paid.");
        }

        validateOrderPayableStatus(order);

        long amountInPaise = convertInrToPaise(order.getTotalAmount());
        String razorpayOrderId = razorpayClientService.createOrder(order.getOrderId(), amountInPaise);

        Payment payment = existingOpt.orElseGet(Payment::new);
        payment.setOrder(order);
        payment.setPayAmount(order.getTotalAmount());
        payment.setPaymentGateway(GATEWAY_RAZORPAY);
        if (payment.getPaymentMode() == null) {
            payment.setPaymentMode(PaymentMode.UPI);
        }
        payment.setPaymentStatus(PaymentStatus.PENDING);
        payment.setRazorpayOrderId(razorpayOrderId);
        payment.setRazorpayPaymentId(null);
        payment.setRazorpaySignature(null);

        paymentRepository.save(payment);
        order.setPayment(payment);

        return buildCheckoutDto(order, payment, currentUser, amountInPaise);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentCheckoutDTO getPendingPaymentCheckout(Long orderId, Authentication authentication) {
        User currentUser = requireCustomer(authentication);
        Order order = getOwnedOrder(orderId, currentUser);

        Payment payment = paymentRepository.findByOrderOrderId(order.getOrderId())
                .orElseThrow(() -> new IllegalStateException("Please click Pay Now to initiate Razorpay payment."));

        if (payment.getPaymentStatus() == PaymentStatus.SUCCESS) {
            throw new IllegalStateException("This order has already been paid.");
        }
        validateOrderPayableStatus(order);

        if (isBlank(payment.getRazorpayOrderId())) {
            throw new IllegalStateException("No active Razorpay order found. Please initiate payment again.");
        }

        long amountInPaise = convertInrToPaise(order.getTotalAmount());
        return buildCheckoutDto(order, payment, currentUser, amountInPaise);
    }

    @Override
    @Transactional
    public PaymentResultDTO verifyPayment(
            Long orderId,
            String razorpayOrderId,
            String razorpayPaymentId,
            String razorpaySignature,
            Authentication authentication) {

        User currentUser = requireCustomer(authentication);
        Order order = getOwnedOrder(orderId, currentUser);

        Payment payment = paymentRepository.findByOrderOrderId(order.getOrderId())
                .orElseThrow(() -> new IllegalStateException("No payment attempt found for this order."));

        if (payment.getPaymentStatus() == PaymentStatus.SUCCESS) {
            boolean matchesVerifiedPayment = payment.getRazorpayOrderId() != null
                    && payment.getRazorpayOrderId().equals(trimToNull(razorpayOrderId))
                    && payment.getRazorpayPaymentId() != null
                    && payment.getRazorpayPaymentId().equals(trimToNull(razorpayPaymentId));
            if (matchesVerifiedPayment) {
                return buildResultDto(order, payment, "SUCCESS",
                        "Payment is already verified for Order #" + order.getOrderId() + ".");
            }
            throw new IllegalStateException("This order has already been paid.");
        }

        String trimmedOrderId = trimToNull(razorpayOrderId);
        String trimmedPaymentId = trimToNull(razorpayPaymentId);
        String trimmedSignature = trimToNull(razorpaySignature);

        if (trimmedOrderId == null || trimmedPaymentId == null || trimmedSignature == null) {
            throw new IllegalArgumentException("Incomplete payment verification response received.");
        }

        if (payment.getRazorpayOrderId() == null || !payment.getRazorpayOrderId().equals(trimmedOrderId)) {
            handleStaleOrMismatchedAttempt(order, payment, trimmedOrderId, trimmedPaymentId, trimmedSignature);
        }

        // Verify signature strictly against server-stored Razorpay order ID and server Key Secret
        boolean signatureValid = razorpayClientService.verifyPaymentSignature(
                payment.getRazorpayOrderId(), trimmedPaymentId, trimmedSignature);
        if (!signatureValid) {
            throw new IllegalArgumentException("Invalid payment signature. Payment could not be verified.");
        }

        RazorpayPaymentDetails details = razorpayClientService.fetchPayment(trimmedPaymentId);
        if (details == null || isBlank(details.paymentId())) {
            throw new IllegalStateException("Could not confirm payment details from Razorpay.");
        }
        if (!payment.getRazorpayOrderId().equals(details.razorpayOrderId())) {
            throw new IllegalArgumentException("Fetched Razorpay payment does not match this order.");
        }
        if (!CURRENCY_INR.equalsIgnoreCase(details.currency())) {
            throw new IllegalArgumentException("Unsupported payment currency detected.");
        }

        long expectedPaise = convertInrToPaise(order.getTotalAmount());
        if (details.amountInPaise() != expectedPaise) {
            throw new IllegalArgumentException("Payment amount mismatch detected.");
        }

        String status = details.status() != null ? details.status().trim().toLowerCase() : "unknown";
        if ("captured".equals(status)) {
            payment.setRazorpayPaymentId(details.paymentId());
            payment.setRazorpaySignature(trimmedSignature);
            payment.setPaymentMode(resolvePaymentMode(details.method(), payment.getPaymentMode()));
            payment.setPaymentStatus(PaymentStatus.SUCCESS);
            paymentRepository.save(payment);
            order.setPayment(payment);

            if (order.getOrderStatus() == OrderStatus.PLACED || order.getOrderStatus() == OrderStatus.PENDING) {
                order.setOrderStatus(OrderStatus.CONFIRMED);
                orderRepository.save(order);
            }

            return buildResultDto(order, payment, "SUCCESS",
                    "Payment verified successfully for Order #" + order.getOrderId() + ".");
        }

        if ("failed".equals(status)) {
            payment.setRazorpayPaymentId(details.paymentId());
            payment.setPaymentStatus(PaymentStatus.FAILED);
            paymentRepository.save(payment);
            order.setPayment(payment);
            return buildResultDto(order, payment, "FAILED",
                    "Your payment failed. Your order is preserved and you may retry payment.");
        }

        // Authorized (not captured), created, or unknown status must remain PENDING and unpaid
        return buildResultDto(order, payment, "PENDING",
                "Payment is currently pending capture/confirmation (" + status + "). Order has not been marked paid yet.");
    }

    @Override
    @Transactional
    public PaymentResultDTO markPaymentFailed(Long orderId, String razorpayOrderId, Authentication authentication) {
        User currentUser = requireCustomer(authentication);
        Order order = getOwnedOrder(orderId, currentUser);

        Payment payment = paymentRepository.findByOrderOrderId(order.getOrderId())
                .orElseThrow(() -> new IllegalStateException("No payment attempt found for this order."));

        if (payment.getPaymentStatus() == PaymentStatus.SUCCESS) {
            throw new IllegalStateException("This order has already been paid.");
        }

        String trimmedOrderId = trimToNull(razorpayOrderId);
        if (trimmedOrderId == null || payment.getRazorpayOrderId() == null
                || !payment.getRazorpayOrderId().equals(trimmedOrderId)) {
            log.warn("Rejected browser failure callback with missing/mismatched razorpayOrderId={} for Order #{} (active={}).",
                    trimmedOrderId, order.getOrderId(), payment.getRazorpayOrderId());
            throw new IllegalArgumentException("Razorpay order ID does not match the active payment attempt.");
        }

        // Browser failure callbacks are untrusted; confirm actual gateway state before modifying payment status.
        List<RazorpayPaymentDetails> gatewayPayments;
        try {
            gatewayPayments = razorpayClientService.fetchPaymentsForOrder(payment.getRazorpayOrderId());
        } catch (RuntimeException ex) {
            log.warn("Could not confirm failure callback with Razorpay for Order #{} (razorpayOrderId={}): {}",
                    order.getOrderId(), payment.getRazorpayOrderId(), ex.getMessage());
            return buildResultDto(order, payment, "PENDING",
                    "Payment status could not be confirmed yet. Your order remains pending and unpaid.");
        }

        long expectedPaise = convertInrToPaise(order.getTotalAmount());
        RazorpayPaymentDetails capturedPayment = findVerifiedCapturedPayment(
                gatewayPayments, payment.getRazorpayOrderId(), expectedPaise);

        if (capturedPayment != null) {
            log.warn("Browser failure callback received for Order #{}, but Razorpay confirmed captured payment {}. Reconciling as SUCCESS.",
                    order.getOrderId(), capturedPayment.paymentId());
            payment.setRazorpayPaymentId(capturedPayment.paymentId());
            payment.setPaymentMode(resolvePaymentMode(capturedPayment.method(), payment.getPaymentMode()));
            payment.setPaymentStatus(PaymentStatus.SUCCESS);
            paymentRepository.save(payment);
            order.setPayment(payment);

            if (order.getOrderStatus() == OrderStatus.PLACED || order.getOrderStatus() == OrderStatus.PENDING) {
                order.setOrderStatus(OrderStatus.CONFIRMED);
                orderRepository.save(order);
            }

            return buildResultDto(order, payment, "SUCCESS",
                    "Your payment was confirmed by Razorpay for Order #" + order.getOrderId() + ".");
        }

        if (hasPendingOrAuthorizedPayment(gatewayPayments, payment.getRazorpayOrderId())
                || !hasFailedPayment(gatewayPayments, payment.getRazorpayOrderId())) {
            // Either pending/authorized or no failure recorded at Razorpay -> keep PENDING rather than falsely marking FAILED
            return buildResultDto(order, payment, "PENDING",
                    "Payment status is not confirmed as failed. Your order remains pending; you can retry payment anytime.");
        }

        payment.setPaymentStatus(PaymentStatus.FAILED);
        paymentRepository.save(payment);
        order.setPayment(payment);

        return buildResultDto(order, payment, "FAILED",
                "Payment was not completed. Your order is saved and you can retry payment anytime.");
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResultDTO getPaymentResult(Long orderId, Authentication authentication) {
        User currentUser = requireCustomer(authentication);
        Order order = getOwnedOrder(orderId, currentUser);

        Payment payment = paymentRepository.findByOrderOrderId(order.getOrderId()).orElse(null);
        if (payment == null) {
            return new PaymentResultDTO(
                    order.getOrderId(),
                    order.getOrderStatus(),
                    null,
                    null,
                    order.getTotalAmount(),
                    CURRENCY_INR,
                    null,
                    null,
                    null,
                    "UNPAID",
                    "Payment has not been initiated for this order yet.",
                    isRetryAllowed(order, null));
        }

        String outcome = switch (payment.getPaymentStatus()) {
            case SUCCESS -> "SUCCESS";
            case FAILED -> "FAILED";
            case REFUNDED -> "REFUNDED";
            default -> "PENDING";
        };
        String message = switch (payment.getPaymentStatus()) {
            case SUCCESS -> "Payment verified successfully for Order #" + order.getOrderId() + ".";
            case FAILED -> "Payment attempt failed. You can retry payment for this order.";
            case REFUNDED -> "This payment has been refunded.";
            default -> "Payment is pending confirmation.";
        };
        return buildResultDto(order, payment, outcome, message);
    }

    @Override
    @Transactional
    public void handleWebhook(String rawPayload, String webhookSignature) {
        if (!razorpayClientService.isWebhookConfigured()) {
            throw new IllegalStateException("Razorpay webhook secret is not configured.");
        }
        if (!razorpayClientService.verifyWebhookSignature(rawPayload, webhookSignature)) {
            throw new AccessDeniedException("Invalid Razorpay webhook signature.");
        }

        try {
            JSONObject root = new JSONObject(rawPayload);
            String event = root.optString("event", "");
            if (!"payment.captured".equals(event) && !"payment.failed".equals(event)) {
                return;
            }

            JSONObject payload = root.optJSONObject("payload");
            JSONObject paymentWrapper = payload != null ? payload.optJSONObject("payment") : null;
            JSONObject entity = paymentWrapper != null ? paymentWrapper.optJSONObject("entity") : null;
            if (entity == null) {
                return;
            }

            String razorpayOrderId = trimToNull(entity.optString("order_id", null));
            String razorpayPaymentId = trimToNull(entity.optString("id", null));
            String currency = trimToNull(entity.optString("currency", null));
            long amountInPaise = entity.optLong("amount", -1L);
            String method = trimToNull(entity.optString("method", null));

            if (razorpayOrderId == null) {
                return;
            }

            Optional<Payment> paymentOpt = paymentRepository.findByRazorpayOrderId(razorpayOrderId);
            if (paymentOpt.isEmpty()) {
                if ("payment.captured".equals(event)) {
                    log.warn("Late or unrecognized captured payment webhook: event={}, razorpayOrderId={}, razorpayPaymentId={}, amount={} {}. No active matching payment record; manual reconciliation may be required.",
                            event, razorpayOrderId, razorpayPaymentId, amountInPaise, currency);
                } else {
                    log.info("Ignoring {} webhook for unrecognized or superseded razorpayOrderId={}.",
                            event, razorpayOrderId);
                }
                return;
            }

            Payment payment = paymentOpt.get();
            Order order = payment.getOrder();

            if (!CURRENCY_INR.equalsIgnoreCase(currency)
                    || amountInPaise != convertInrToPaise(order.getTotalAmount())) {
                log.warn("Ignoring webhook with mismatched currency/amount for order {}", order.getOrderId());
                return;
            }

            if ("payment.captured".equals(event)) {
                if (payment.getPaymentStatus() == PaymentStatus.SUCCESS) {
                    return;
                }
                if (razorpayPaymentId == null) {
                    return;
                }
                payment.setRazorpayPaymentId(razorpayPaymentId);
                payment.setPaymentMode(resolvePaymentMode(method, payment.getPaymentMode()));
                payment.setPaymentStatus(PaymentStatus.SUCCESS);
                paymentRepository.save(payment);
                order.setPayment(payment);

                if (order.getOrderStatus() == OrderStatus.PLACED || order.getOrderStatus() == OrderStatus.PENDING) {
                    order.setOrderStatus(OrderStatus.CONFIRMED);
                    orderRepository.save(order);
                }
            } else if ("payment.failed".equals(event)) {
                if (payment.getPaymentStatus() == PaymentStatus.SUCCESS) {
                    return;
                }
                if (razorpayPaymentId != null) {
                    payment.setRazorpayPaymentId(razorpayPaymentId);
                }
                payment.setPaymentStatus(PaymentStatus.FAILED);
                paymentRepository.save(payment);
                order.setPayment(payment);
            }
        } catch (JSONException ex) {
            throw new IllegalArgumentException("Malformed webhook payload.");
        }
    }

    private void handleStaleOrMismatchedAttempt(
            Order order,
            Payment activePayment,
            String submittedOrderId,
            String submittedPaymentId,
            String submittedSignature) {

        boolean staleSignatureValid = false;
        try {
            staleSignatureValid = razorpayClientService.verifyPaymentSignature(
                    submittedOrderId, submittedPaymentId, submittedSignature);
        } catch (RuntimeException ex) {
            log.warn("Unable to check signature for stale Razorpay order {} on Order #{}: {}",
                    submittedOrderId, order.getOrderId(), ex.getMessage());
        }

        if (staleSignatureValid) {
            try {
                RazorpayPaymentDetails staleDetails = razorpayClientService.fetchPayment(submittedPaymentId);
                if (staleDetails != null
                        && submittedOrderId.equals(staleDetails.razorpayOrderId())
                        && "captured".equalsIgnoreCase(staleDetails.status())
                        && CURRENCY_INR.equalsIgnoreCase(staleDetails.currency())
                        && staleDetails.amountInPaise() == convertInrToPaise(order.getTotalAmount())) {
                    log.error("Stale captured Razorpay payment detected for Order #{}: submittedRazorpayOrderId={}, submittedPaymentId={}, activeRazorpayOrderId={}. Active attempt state left unchanged for reconciliation.",
                            order.getOrderId(), submittedOrderId, submittedPaymentId, activePayment.getRazorpayOrderId());
                    throw new IllegalStateException(
                            "Payment reference " + submittedPaymentId + " belongs to an earlier payment attempt for Order #"
                                    + order.getOrderId() + " that was captured after a retry started. Please contact support to reconcile before retrying.");
                }
            } catch (IllegalStateException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                log.warn("Unable to inspect stale Razorpay payment {} for Order #{}: {}",
                        submittedPaymentId, order.getOrderId(), ex.getMessage());
            }
        }

        log.warn("Rejected callback with mismatched/stale razorpayOrderId={} for Order #{} (activeRazorpayOrderId={}).",
                submittedOrderId, order.getOrderId(), activePayment.getRazorpayOrderId());
        throw new IllegalArgumentException("Razorpay order ID does not match this payment attempt.");
    }

    private RazorpayPaymentDetails findVerifiedCapturedPayment(
            List<RazorpayPaymentDetails> gatewayPayments,
            String expectedRazorpayOrderId,
            long expectedAmountInPaise) {

        if (gatewayPayments == null) {
            return null;
        }
        for (RazorpayPaymentDetails details : gatewayPayments) {
            if (details != null
                    && expectedRazorpayOrderId.equals(details.razorpayOrderId())
                    && "captured".equalsIgnoreCase(details.status())
                    && CURRENCY_INR.equalsIgnoreCase(details.currency())
                    && details.amountInPaise() == expectedAmountInPaise
                    && !isBlank(details.paymentId())) {
                return details;
            }
        }
        return null;
    }

    private boolean hasPendingOrAuthorizedPayment(
            List<RazorpayPaymentDetails> gatewayPayments,
            String expectedRazorpayOrderId) {

        if (gatewayPayments == null) {
            return false;
        }
        for (RazorpayPaymentDetails details : gatewayPayments) {
            if (details != null && expectedRazorpayOrderId.equals(details.razorpayOrderId())) {
                String st = details.status() != null ? details.status().trim().toLowerCase() : "";
                if ("authorized".equals(st) || "created".equals(st)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasFailedPayment(
            List<RazorpayPaymentDetails> gatewayPayments,
            String expectedRazorpayOrderId) {

        if (gatewayPayments == null) {
            return false;
        }
        for (RazorpayPaymentDetails details : gatewayPayments) {
            if (details != null
                    && expectedRazorpayOrderId.equals(details.razorpayOrderId())
                    && "failed".equalsIgnoreCase(details.status())) {
                return true;
            }
        }
        return false;
    }

    private User requireCustomer(Authentication authentication) {
        User currentUser = profileService.getCurrentUser(authentication);
        if (currentUser.getUserRole() != UserRole.CUSTOMER) {
            throw new AccessDeniedException("Only customer accounts can perform payment operations.");
        }
        return currentUser;
    }

    private Order getOwnedOrder(Long orderId, User currentUser) {
        if (orderId == null || orderId <= 0) {
            throw new ResourceNotFoundException("Order not found.");
        }
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (!order.getUser().getUserId().equals(currentUser.getUserId())) {
            throw new AccessDeniedException("You do not have permission to access payment for this order.");
        }
        return order;
    }

    private void validateOrderPayableStatus(Order order) {
        OrderStatus status = order.getOrderStatus();
        if (status == OrderStatus.CANCELLED || status == OrderStatus.RETURNED || status == OrderStatus.DELIVERED) {
            throw new IllegalStateException("Payment cannot be initiated for an order in status " + status + ".");
        }
    }

    private long convertInrToPaise(BigDecimal amountInInr) {
        if (amountInInr == null || amountInInr.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Invalid order amount.");
        }
        BigDecimal paise = amountInInr.multiply(BigDecimal.valueOf(100));
        try {
            return paise.longValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Order amount cannot be converted cleanly to paise.");
        }
    }

    private PaymentCheckoutDTO buildCheckoutDto(Order order, Payment payment, User customer, long amountInPaise) {
        String phone = order.getAddress() != null && !isBlank(order.getAddress().getPhone())
                ? order.getAddress().getPhone()
                : customer.getPhone();

        return new PaymentCheckoutDTO(
                order.getOrderId(),
                razorpayClientService.getPublicKeyId(),
                payment.getRazorpayOrderId(),
                amountInPaise,
                order.getTotalAmount(),
                CURRENCY_INR,
                customer.getName(),
                customer.getEmail(),
                phone
        );
    }

    private PaymentResultDTO buildResultDto(Order order, Payment payment, String outcome, String message) {
        return new PaymentResultDTO(
                order.getOrderId(),
                order.getOrderStatus(),
                payment.getPaymentStatus(),
                payment.getPaymentMode(),
                payment.getPayAmount(),
                CURRENCY_INR,
                payment.getRazorpayOrderId(),
                payment.getRazorpayPaymentId(),
                payment.getPaymentDate(),
                outcome,
                message,
                isRetryAllowed(order, payment)
        );
    }

    private boolean isRetryAllowed(Order order, Payment payment) {
        if (order.getOrderStatus() == OrderStatus.CANCELLED
                || order.getOrderStatus() == OrderStatus.RETURNED
                || order.getOrderStatus() == OrderStatus.DELIVERED) {
            return false;
        }
        return payment == null
                || (payment.getPaymentStatus() != PaymentStatus.SUCCESS
                && payment.getPaymentStatus() != PaymentStatus.REFUNDED);
    }

    private PaymentMode resolvePaymentMode(String razorpayMethod, PaymentMode fallback) {
        if (isBlank(razorpayMethod)) {
            return fallback != null ? fallback : PaymentMode.UPI;
        }
        String normalized = razorpayMethod.trim().toLowerCase();
        return switch (normalized) {
            case "upi" -> PaymentMode.UPI;
            case "netbanking" -> PaymentMode.NET_BANKING;
            case "debitcard", "debit_card" -> PaymentMode.DEBIT_CARD;
            case "card", "creditcard", "credit_card" -> PaymentMode.CREDIT_CARD;
            default -> fallback != null ? fallback : PaymentMode.UPI;
        };
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
