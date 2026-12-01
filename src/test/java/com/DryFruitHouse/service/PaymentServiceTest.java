package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import com.DryFruitHouse.config.RazorpayConfig;
import com.DryFruitHouse.dto.PaymentCheckoutDTO;
import com.DryFruitHouse.dto.PaymentResultDTO;
import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.Payment;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.PaymentMode;
import com.DryFruitHouse.enums.PaymentStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.PaymentRepository;
import com.DryFruitHouse.security.CustomUserDetails;
import com.DryFruitHouse.service.RazorpayClientService.RazorpayPaymentDetails;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProfileService profileService;

    @Mock
    private RazorpayClientService razorpayClientService;

    @InjectMocks
    private PaymentServiceImpl paymentService;

    private User customer(Long id) {
        User u = new User("Customer " + id, "cust" + id + "@gmail.com", null, "9876543210",
                UserRole.CUSTOMER, AuthProvider.GOOGLE, "uid-" + id, true, true);
        u.setUserId(id);
        return u;
    }

    private User admin(Long id) {
        User u = new User("Admin " + id, "admin" + id + "@dryfruithouse.com", null, null,
                UserRole.ADMIN, AuthProvider.GOOGLE, "uid-admin-" + id, true, true);
        u.setUserId(id);
        return u;
    }

    private Authentication authFor(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        return new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
    }

    private Order orderFor(Long orderId, User owner, String amountInr, OrderStatus status) {
        Order o = new Order(new BigDecimal(amountInr), status, owner);
        o.setOrderId(orderId);
        o.setAddress(new Address(AddressType.HOME, owner.getName(), "Pune", "MG Road", null,
                "9876543210", "Maharashtra", "India", "411001", true, owner));
        return o;
    }

    @Test
    void razorpayConfigAndSignatureVerificationWorkSafelyInTestMode() throws Exception {
        RazorpayConfig placeholderConfig = new RazorpayConfig();
        ReflectionTestUtils.setField(placeholderConfig, "keyId", "YOUR_TEST_KEY_ID");
        ReflectionTestUtils.setField(placeholderConfig, "keySecret", "YOUR_TEST_KEY_SECRET");
        assertThat(placeholderConfig.isTestModeConfigured()).isFalse();

        RazorpayClientService unconfiguredGateway = new RazorpayClientService(placeholderConfig);
        assertThatThrownBy(() -> unconfiguredGateway.createOrder(1L, 50000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not configured");

        RazorpayConfig liveConfig = new RazorpayConfig();
        ReflectionTestUtils.setField(liveConfig, "keyId", "rzp_live_123456");
        ReflectionTestUtils.setField(liveConfig, "keySecret", "secret123");
        assertThat(liveConfig.isLiveKeyConfigured()).isTrue();
        assertThat(liveConfig.isTestModeConfigured()).isFalse();
        RazorpayClientService liveGateway = new RazorpayClientService(liveConfig);
        assertThatThrownBy(() -> liveGateway.createOrder(1L, 50000L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Live Mode Razorpay keys are blocked");

        // Verify SDK HMAC signature verification with controlled test secret
        RazorpayConfig testConfig = new RazorpayConfig();
        ReflectionTestUtils.setField(testConfig, "keyId", "rzp_test_sampleKey");
        ReflectionTestUtils.setField(testConfig, "keySecret", "unit_test_secret_123");
        ReflectionTestUtils.setField(testConfig, "webhookSecret", "unit_webhook_secret_456");
        RazorpayClientService gateway = new RazorpayClientService(testConfig);

        String validSig = hmacSha256Hex("order_test_1|pay_test_1", "unit_test_secret_123");
        assertThat(gateway.verifyPaymentSignature("order_test_1", "pay_test_1", validSig)).isTrue();
        assertThat(gateway.verifyPaymentSignature("order_test_1", "pay_test_1", "tampered_sig")).isFalse();

        String webhookPayload = "{\"event\":\"payment.captured\"}";
        String validWebhookSig = hmacSha256Hex(webhookPayload, "unit_webhook_secret_456");
        assertThat(gateway.verifyWebhookSignature(webhookPayload, validWebhookSig)).isTrue();
        assertThat(gateway.verifyWebhookSignature(webhookPayload, "bad_sig")).isFalse();
    }

    @Test
    void initiatePaymentConvertsInrToPaiseCreatesPendingPaymentAndSupportsRetry() {
        User owner = customer(1L);
        Authentication auth = authFor(owner);
        Order order = orderFor(15L, owner, "1250.50", OrderStatus.PLACED);

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(orderRepository.findByIdWithDetails(15L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderOrderId(15L)).thenReturn(Optional.empty());
        when(razorpayClientService.createOrder(15L, 125050L)).thenReturn("order_rzp_init_1");
        when(razorpayClientService.getPublicKeyId()).thenReturn("rzp_test_key");
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentCheckoutDTO checkout = paymentService.initiatePayment(15L, auth);

        assertThat(checkout.getOrderId()).isEqualTo(15L);
        assertThat(checkout.getAmountInPaise()).isEqualTo(125050L);
        assertThat(checkout.getCurrency()).isEqualTo("INR");
        assertThat(checkout.getRazorpayKeyId()).isEqualTo("rzp_test_key");
        assertThat(checkout.getRazorpayOrderId()).isEqualTo("order_rzp_init_1");

        // Retry on FAILED payment reuses the same Payment row and updates to PENDING
        Payment failedPayment = new Payment(PaymentMode.UPI, PaymentStatus.FAILED, new BigDecimal("1250.50"),
                "pay_old", "RAZORPAY", order);
        failedPayment.setRazorpayOrderId("order_rzp_old");
        when(paymentRepository.findByOrderOrderId(15L)).thenReturn(Optional.of(failedPayment));
        when(razorpayClientService.createOrder(15L, 125050L)).thenReturn("order_rzp_retry_2");

        PaymentCheckoutDTO retry = paymentService.initiatePayment(15L, auth);
        assertThat(retry.getRazorpayOrderId()).isEqualTo("order_rzp_retry_2");
        assertThat(failedPayment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(failedPayment.getRazorpayPaymentId()).isNull();
    }

    @Test
    void initiatePaymentRejectsAlreadyPaidCancelledUnownedAndAdminRequests() {
        User owner = customer(1L);
        User other = customer(2L);
        User adminUser = admin(9L);

        Authentication ownerAuth = authFor(owner);
        Authentication otherAuth = authFor(other);
        Authentication adminAuth = authFor(adminUser);

        when(profileService.getCurrentUser(adminAuth)).thenReturn(adminUser);
        assertThatThrownBy(() -> paymentService.initiatePayment(15L, adminAuth))
                .isInstanceOf(AccessDeniedException.class);

        Order order = orderFor(15L, owner, "500.00", OrderStatus.PLACED);
        when(profileService.getCurrentUser(otherAuth)).thenReturn(other);
        when(orderRepository.findByIdWithDetails(15L)).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> paymentService.initiatePayment(15L, otherAuth))
                .isInstanceOf(AccessDeniedException.class);

        when(profileService.getCurrentUser(ownerAuth)).thenReturn(owner);
        Payment paid = new Payment(PaymentMode.UPI, PaymentStatus.SUCCESS, new BigDecimal("500.00"),
                "pay_done", "RAZORPAY", order);
        when(paymentRepository.findByOrderOrderId(15L)).thenReturn(Optional.of(paid));
        assertThatThrownBy(() -> paymentService.initiatePayment(15L, ownerAuth))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already been paid");

        when(paymentRepository.findByOrderOrderId(15L)).thenReturn(Optional.empty());
        order.setOrderStatus(OrderStatus.CANCELLED);
        assertThatThrownBy(() -> paymentService.initiatePayment(15L, ownerAuth))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CANCELLED");
    }

    @Test
    void verifyPaymentMarksCapturedSuccessConfirmsOrderAndHandlesDuplicatesSafely() {
        User owner = customer(1L);
        Authentication auth = authFor(owner);
        Order order = orderFor(20L, owner, "750.00", OrderStatus.PLACED);
        Payment payment = new Payment(PaymentMode.UPI, PaymentStatus.PENDING, new BigDecimal("750.00"),
                null, "RAZORPAY", order);
        payment.setRazorpayOrderId("order_rzp_20");

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(orderRepository.findByIdWithDetails(20L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderOrderId(20L)).thenReturn(Optional.of(payment));
        when(razorpayClientService.verifyPaymentSignature("order_rzp_20", "pay_rzp_20", "sig_valid"))
                .thenReturn(true);
        when(razorpayClientService.fetchPayment("pay_rzp_20")).thenReturn(
                new RazorpayPaymentDetails("pay_rzp_20", "order_rzp_20", "captured", 75000L, "INR", "card"));

        PaymentResultDTO result = paymentService.verifyPayment(20L, "order_rzp_20", "pay_rzp_20", "sig_valid", auth);

        assertThat(result.getOutcome()).isEqualTo("SUCCESS");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getPaymentMode()).isEqualTo(PaymentMode.CREDIT_CARD);
        assertThat(payment.getRazorpayPaymentId()).isEqualTo("pay_rzp_20");
        assertThat(payment.getRazorpaySignature()).isEqualTo("sig_valid");
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);

        // Idempotent repeat of exact same callback does not fail or overwrite
        PaymentResultDTO duplicateResult = paymentService.verifyPayment(
                20L, "order_rzp_20", "pay_rzp_20", "sig_valid", auth);
        assertThat(duplicateResult.getOutcome()).isEqualTo("SUCCESS");

        // Different attempt on already-paid order is rejected
        assertThatThrownBy(() -> paymentService.verifyPayment(
                20L, "order_rzp_other", "pay_other", "sig_other", auth))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already been paid");
    }

    @Test
    void verifyPaymentRejectsInvalidSignatureMismatchesAndNonCapturedStatesWithoutMarkingPaid() {
        User owner = customer(1L);
        Authentication auth = authFor(owner);
        Order order = orderFor(25L, owner, "500.00", OrderStatus.PLACED);
        Payment payment = new Payment(PaymentMode.UPI, PaymentStatus.PENDING, new BigDecimal("500.00"),
                null, "RAZORPAY", order);
        payment.setRazorpayOrderId("order_rzp_25");

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(orderRepository.findByIdWithDetails(25L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderOrderId(25L)).thenReturn(Optional.of(payment));

        // 1. Missing signature / payment ID
        assertThatThrownBy(() -> paymentService.verifyPayment(25L, "order_rzp_25", null, "sig", auth))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> paymentService.verifyPayment(25L, "order_rzp_25", "pay_25", "", auth))
                .isInstanceOf(IllegalArgumentException.class);

        // 2. Mismatched Razorpay Order ID
        assertThatThrownBy(() -> paymentService.verifyPayment(25L, "order_wrong", "pay_25", "sig", auth))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not match");

        // 3. Invalid signature leaves Payment & Order untouched
        when(razorpayClientService.verifyPaymentSignature("order_rzp_25", "pay_25", "bad_sig")).thenReturn(false);
        assertThatThrownBy(() -> paymentService.verifyPayment(25L, "order_rzp_25", "pay_25", "bad_sig", auth))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid payment signature");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PLACED);
        verify(paymentRepository, never()).save(any());

        // 4. Amount mismatch & currency mismatch rejected
        when(razorpayClientService.verifyPaymentSignature("order_rzp_25", "pay_25", "good_sig")).thenReturn(true);
        when(razorpayClientService.fetchPayment("pay_25")).thenReturn(
                new RazorpayPaymentDetails("pay_25", "order_rzp_25", "captured", 100L, "INR", "upi"));
        assertThatThrownBy(() -> paymentService.verifyPayment(25L, "order_rzp_25", "pay_25", "good_sig", auth))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("amount mismatch");

        when(razorpayClientService.fetchPayment("pay_25")).thenReturn(
                new RazorpayPaymentDetails("pay_25", "order_rzp_25", "captured", 50000L, "USD", "upi"));
        assertThatThrownBy(() -> paymentService.verifyPayment(25L, "order_rzp_25", "pay_25", "good_sig", auth))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("currency");

        // 5. Authorized-only (not captured) stays PENDING, order NOT paid
        when(razorpayClientService.fetchPayment("pay_25")).thenReturn(
                new RazorpayPaymentDetails("pay_25", "order_rzp_25", "authorized", 50000L, "INR", "upi"));
        PaymentResultDTO authorizedResult = paymentService.verifyPayment(
                25L, "order_rzp_25", "pay_25", "good_sig", auth);
        assertThat(authorizedResult.getOutcome()).isEqualTo("PENDING");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PLACED);

        // 6. Failed payment in API marks FAILED, leaves order PLACED
        when(razorpayClientService.fetchPayment("pay_25")).thenReturn(
                new RazorpayPaymentDetails("pay_25", "order_rzp_25", "failed", 50000L, "INR", "upi"));
        PaymentResultDTO failedResult = paymentService.verifyPayment(
                25L, "order_rzp_25", "pay_25", "good_sig", auth);
        assertThat(failedResult.getOutcome()).isEqualTo("FAILED");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PLACED);
    }

    @Test
    void webhookVerifiesSignatureUpdatesCapturedIdempotentlyAndProtectsPaidState() {
        User owner = customer(1L);
        Order order = orderFor(30L, owner, "600.00", OrderStatus.PLACED);
        Payment payment = new Payment(PaymentMode.UPI, PaymentStatus.PENDING, new BigDecimal("600.00"),
                null, "RAZORPAY", order);
        payment.setRazorpayOrderId("order_wh_30");

        String capturedPayload = """
                {
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_wh_30",
                        "order_id": "order_wh_30",
                        "amount": 60000,
                        "currency": "INR",
                        "status": "captured",
                        "method": "netbanking"
                      }
                    }
                  }
                }
                """;

        when(razorpayClientService.isWebhookConfigured()).thenReturn(true);
        when(razorpayClientService.verifyWebhookSignature(capturedPayload, "bad_sig")).thenReturn(false);
        assertThatThrownBy(() -> paymentService.handleWebhook(capturedPayload, "bad_sig"))
                .isInstanceOf(AccessDeniedException.class);

        when(razorpayClientService.verifyWebhookSignature(capturedPayload, "valid_sig")).thenReturn(true);
        when(paymentRepository.findByRazorpayOrderId("order_wh_30")).thenReturn(Optional.of(payment));

        paymentService.handleWebhook(capturedPayload, "valid_sig");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getPaymentMode()).isEqualTo(PaymentMode.NET_BANKING);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);

        // Subsequent payment.failed webhook must NOT overwrite SUCCESS
        String failedPayload = """
                {
                  "event": "payment.failed",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_wh_30_fail",
                        "order_id": "order_wh_30",
                        "amount": 60000,
                        "currency": "INR",
                        "status": "failed"
                      }
                    }
                  }
                }
                """;
        when(razorpayClientService.verifyWebhookSignature(failedPayload, "valid_sig")).thenReturn(true);
        paymentService.handleWebhook(failedPayload, "valid_sig");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }

    @Test
    void lateCallbackAndWebhookFromSupersededAttemptDoNotCorruptActiveAttempt() {
        User owner = customer(1L);
        Authentication auth = authFor(owner);
        Order order = orderFor(40L, owner, "500.00", OrderStatus.PLACED);

        // Attempt 1 replaced by Attempt 2
        Payment activePayment = new Payment(PaymentMode.UPI, PaymentStatus.PENDING, new BigDecimal("500.00"),
                null, "RAZORPAY", order);
        activePayment.setRazorpayOrderId("order_attempt_2");

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(orderRepository.findByIdWithDetails(40L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderOrderId(40L)).thenReturn(Optional.of(activePayment));

        // 1. Late unverified/failed callback from Attempt 1 -> Attempt 2 remains PENDING and unchanged
        when(razorpayClientService.verifyPaymentSignature("order_attempt_1", "pay_old_fail", "sig_1"))
                .thenReturn(false);
        assertThatThrownBy(() -> paymentService.verifyPayment(40L, "order_attempt_1", "pay_old_fail", "sig_1", auth))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not match this payment attempt");
        assertThat(activePayment.getRazorpayOrderId()).isEqualTo("order_attempt_2");
        assertThat(activePayment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);

        // 2. Late CAPTURED callback from Attempt 1 -> surfaced explicitly for reconciliation, Attempt 2 NOT corrupted
        when(razorpayClientService.verifyPaymentSignature("order_attempt_1", "pay_old_captured", "sig_valid_1"))
                .thenReturn(true);
        when(razorpayClientService.fetchPayment("pay_old_captured")).thenReturn(
                new RazorpayPaymentDetails("pay_old_captured", "order_attempt_1", "captured", 50000L, "INR", "upi"));

        assertThatThrownBy(() -> paymentService.verifyPayment(
                40L, "order_attempt_1", "pay_old_captured", "sig_valid_1", auth))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("pay_old_captured")
                .hasMessageContaining("reconcile");
        assertThat(activePayment.getRazorpayOrderId()).isEqualTo("order_attempt_2");
        assertThat(activePayment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PLACED);

        // 3. Late payment.captured webhook for superseded Attempt 1 -> does not alter Attempt 2
        String staleWebhookPayload = """
                {
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_old_captured",
                        "order_id": "order_attempt_1",
                        "amount": 50000,
                        "currency": "INR",
                        "status": "captured",
                        "method": "upi"
                      }
                    }
                  }
                }
                """;
        when(razorpayClientService.isWebhookConfigured()).thenReturn(true);
        when(razorpayClientService.verifyWebhookSignature(staleWebhookPayload, "wh_sig")).thenReturn(true);
        when(paymentRepository.findByRazorpayOrderId("order_attempt_1")).thenReturn(Optional.empty());

        paymentService.handleWebhook(staleWebhookPayload, "wh_sig");
        assertThat(activePayment.getRazorpayOrderId()).isEqualTo("order_attempt_2");
        assertThat(activePayment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void browserFailureCallbackNeverOverwritesCapturedOrUncertainPaymentStates() {
        User owner = customer(1L);
        Authentication auth = authFor(owner);
        Order order = orderFor(45L, owner, "500.00", OrderStatus.PLACED);
        Payment payment = new Payment(PaymentMode.UPI, PaymentStatus.PENDING, new BigDecimal("500.00"),
                null, "RAZORPAY", order);
        payment.setRazorpayOrderId("order_rzp_45");

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(orderRepository.findByIdWithDetails(45L)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderOrderId(45L)).thenReturn(Optional.of(payment));

        // 1. Missing or mismatched razorpayOrderId rejected without altering status
        assertThatThrownBy(() -> paymentService.markPaymentFailed(45L, null, auth))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> paymentService.markPaymentFailed(45L, "order_stale_other", auth))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);

        // 2. Uncertain state (no payments at Razorpay yet or API error) -> keeps PENDING, never marks FAILED
        when(razorpayClientService.fetchPaymentsForOrder("order_rzp_45"))
                .thenReturn(Collections.emptyList())
                .thenThrow(new IllegalStateException("API timeout"))
                .thenReturn(List.of(
                        new RazorpayPaymentDetails("pay_fail_45", "order_rzp_45", "failed", 50000L, "INR", "upi")))
                .thenReturn(List.of(
                        new RazorpayPaymentDetails("pay_captured_45", "order_rzp_45", "captured", 50000L, "INR", "card")));

        PaymentResultDTO noGatewayRecord = paymentService.markPaymentFailed(45L, "order_rzp_45", auth);
        assertThat(noGatewayRecord.getOutcome()).isEqualTo("PENDING");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);

        PaymentResultDTO apiUnavailable = paymentService.markPaymentFailed(45L, "order_rzp_45", auth);
        assertThat(apiUnavailable.getOutcome()).isEqualTo("PENDING");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);

        // 3. Verified "failed" in Razorpay -> marks FAILED, leaves order PLACED
        PaymentResultDTO confirmedFailure = paymentService.markPaymentFailed(45L, "order_rzp_45", auth);
        assertThat(confirmedFailure.getOutcome()).isEqualTo("FAILED");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.PLACED);

        // 4. Browser forged failure when Razorpay actually captured payment -> reconciles as SUCCESS, NOT FAILED!
        payment.setPaymentStatus(PaymentStatus.PENDING);
        PaymentResultDTO capturedResult = paymentService.markPaymentFailed(45L, "order_rzp_45", auth);
        assertThat(capturedResult.getOutcome()).isEqualTo("SUCCESS");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(order.getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);

        // 5. Already SUCCESS payment rejects subsequent failure callback
        assertThatThrownBy(() -> paymentService.markPaymentFailed(45L, "order_rzp_45", auth))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already been paid");
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }

    private String hmacSha256Hex(String data, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
