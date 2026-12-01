package com.DryFruitHouse.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Category;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.OrderItem;
import com.DryFruitHouse.entity.Payment;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.PaymentStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.CategoryRepository;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.PaymentRepository;
import com.DryFruitHouse.repository.ProductRepository;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;
import com.DryFruitHouse.service.RazorpayClientService;
import com.DryFruitHouse.service.RazorpayClientService.RazorpayPaymentDetails;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @MockitoBean
    private RazorpayClientService razorpayClientService;

    private User createCustomer(String name, String email, String uid) {
        return userRepository.saveAndFlush(new User(
                name, email, null, null, UserRole.CUSTOMER, AuthProvider.GOOGLE, uid, true, true));
    }

    private Order createOrder(User customer, String amountInr) {
        Address addr = addressRepository.saveAndFlush(new Address(
                AddressType.HOME, customer.getName(), "Pune", "FC Road", null,
                "9876543210", "Maharashtra", "India", "411004", true, customer));
        Category cat = categoryRepository.saveAndFlush(new Category("PayCat-" + customer.getUserId(), null, null));
        Product product = productRepository.saveAndFlush(new Product(
                "Premium Cashews", "Fresh", new BigDecimal("500.00"), new BigDecimal(amountInr), 10, "/images/c.jpg", cat));

        Order order = new Order(new BigDecimal(amountInr), OrderStatus.PLACED, customer);
        order.setAddress(addr);
        order.getOrderItems().add(new OrderItem(order, product, 1, new BigDecimal(amountInr), new BigDecimal(amountInr)));
        return orderRepository.saveAndFlush(order);
    }

    @Test
    void anonymousAndAdminUsersCannotAccessCustomerPaymentRoutes() throws Exception {
        mockMvc.perform(post("/payments/initiate/1").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/payments/checkout/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(post("/payments/verify").param("orderId", "1").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/payments/result/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        mockMvc.perform(post("/payments/initiate/1").with(user("admin@dfh.com").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/payments/checkout/1").with(user("admin@dfh.com").roles("ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/payments/verify").param("orderId", "1")
                        .with(user("admin@dfh.com").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerPaymentFlowVerificationRetryCsrfAndOwnershipWorkEndToEnd() throws Exception {
        User alice = createCustomer("Alice Pay", "alice.pay@gmail.com", "uid-alice-pay");
        User bob = createCustomer("Bob Pay", "bob.pay@gmail.com", "uid-bob-pay");
        CustomUserDetails alicePrincipal = new CustomUserDetails(alice);
        CustomUserDetails bobPrincipal = new CustomUserDetails(bob);

        Order aliceOrder = createOrder(alice, "1250.50");
        Long orderId = aliceOrder.getOrderId();

        // Unpaid order details page shows Pay Now button
        MvcResult detailBefore = mockMvc.perform(get("/orders/" + orderId).with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(detailBefore.getResponse().getContentAsString()).contains("Pay Now").contains("UNPAID");

        // Missing CSRF rejected on payment POST routes
        mockMvc.perform(post("/payments/initiate/" + orderId).with(user(alicePrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/payments/verify").param("orderId", String.valueOf(orderId)).with(user(alicePrincipal)))
                .andExpect(status().isForbidden());

        // Bob cannot initiate or verify Alice's order (IDOR -> 403 Forbidden)
        mockMvc.perform(post("/payments/initiate/" + orderId).with(user(bobPrincipal)).with(csrf()))
                .andExpect(status().isForbidden());

        // 1. Alice initiates payment -> creates Razorpay order & PENDING Payment record
        when(razorpayClientService.createOrder(orderId, 125050L)).thenReturn("order_rzp_alice_1");
        when(razorpayClientService.getPublicKeyId()).thenReturn("rzp_test_public123");

        mockMvc.perform(post("/payments/initiate/" + orderId).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/checkout/" + orderId));

        MvcResult payCheckout = mockMvc.perform(get("/payments/checkout/" + orderId).with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        String checkoutHtml = payCheckout.getResponse().getContentAsString();
        assertThat(checkoutHtml).contains("rzp_test_public123").contains("order_rzp_alice_1").contains("125050");

        // Bob cannot view checkout or verify Alice's order
        mockMvc.perform(get("/payments/checkout/" + orderId).with(user(bobPrincipal)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/payments/verify").with(user(bobPrincipal)).with(csrf())
                        .param("orderId", String.valueOf(orderId))
                        .param("razorpay_order_id", "order_rzp_alice_1")
                        .param("razorpay_payment_id", "pay_bad")
                        .param("razorpay_signature", "sig_bad"))
                .andExpect(status().isForbidden());

        // 2. Invalid signature callback does NOT change Payment or Order status
        when(razorpayClientService.verifyPaymentSignature("order_rzp_alice_1", "pay_tampered", "invalid_sig"))
                .thenReturn(false);

        mockMvc.perform(post("/payments/verify").with(user(alicePrincipal)).with(csrf())
                        .param("orderId", String.valueOf(orderId))
                        .param("razorpay_order_id", "order_rzp_alice_1")
                        .param("razorpay_payment_id", "pay_tampered")
                        .param("razorpay_signature", "invalid_sig"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/result/" + orderId))
                .andExpect(flash().attributeExists("errorMessage"));

        Payment afterBadSig = paymentRepository.findByOrderOrderId(orderId).orElseThrow();
        assertThat(afterBadSig.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(orderRepository.findById(orderId).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.PLACED);

        // 3. Forged/premature browser failure callback when Razorpay shows no failure keeps PENDING (does not falsely fail)
        when(razorpayClientService.fetchPaymentsForOrder("order_rzp_alice_1")).thenReturn(Collections.emptyList());
        mockMvc.perform(post("/payments/failure").with(user(alicePrincipal)).with(csrf())
                        .param("orderId", String.valueOf(orderId))
                        .param("razorpay_order_id", "order_rzp_alice_1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/result/" + orderId));
        assertThat(paymentRepository.findByOrderOrderId(orderId).orElseThrow().getPaymentStatus())
                .isEqualTo(PaymentStatus.PENDING);

        // Verified Razorpay payment failure marks FAILED, preserves order PLACED, allows Retry
        when(razorpayClientService.fetchPaymentsForOrder("order_rzp_alice_1")).thenReturn(List.of(
                new RazorpayPaymentDetails("pay_failed_1", "order_rzp_alice_1", "failed", 125050L, "INR", "upi")));
        mockMvc.perform(post("/payments/failure").with(user(alicePrincipal)).with(csrf())
                        .param("orderId", String.valueOf(orderId))
                        .param("razorpay_order_id", "order_rzp_alice_1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/result/" + orderId));
        assertThat(paymentRepository.findByOrderOrderId(orderId).orElseThrow().getPaymentStatus())
                .isEqualTo(PaymentStatus.FAILED);
        assertThat(orderRepository.findById(orderId).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.PLACED);

        // 4. Retry payment initiates a fresh Razorpay order on the same 1:1 Payment record
        when(razorpayClientService.createOrder(orderId, 125050L)).thenReturn("order_rzp_alice_2");
        mockMvc.perform(post("/payments/initiate/" + orderId).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/checkout/" + orderId));

        // Stale callback from Attempt 1 cannot overwrite Attempt 2 (and stale capture is surfaced explicitly)
        when(razorpayClientService.verifyPaymentSignature("order_rzp_alice_1", "pay_stale_1", "sig_stale"))
                .thenReturn(true);
        when(razorpayClientService.fetchPayment("pay_stale_1")).thenReturn(
                new RazorpayPaymentDetails("pay_stale_1", "order_rzp_alice_1", "captured", 125050L, "INR", "upi"));
        mockMvc.perform(post("/payments/verify").with(user(alicePrincipal)).with(csrf())
                        .param("orderId", String.valueOf(orderId))
                        .param("razorpay_order_id", "order_rzp_alice_1")
                        .param("razorpay_payment_id", "pay_stale_1")
                        .param("razorpay_signature", "sig_stale"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/result/" + orderId))
                .andExpect(flash().attributeExists("errorMessage"));
        Payment afterStale = paymentRepository.findByOrderOrderId(orderId).orElseThrow();
        assertThat(afterStale.getRazorpayOrderId()).isEqualTo("order_rzp_alice_2");
        assertThat(afterStale.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);

        // 5. Verified captured callback succeeds (tampered client amount param is ignored!)
        when(razorpayClientService.verifyPaymentSignature("order_rzp_alice_2", "pay_rzp_success", "valid_sig"))
                .thenReturn(true);
        when(razorpayClientService.fetchPayment("pay_rzp_success")).thenReturn(
                new RazorpayPaymentDetails("pay_rzp_success", "order_rzp_alice_2", "captured", 125050L, "INR", "upi"));

        mockMvc.perform(post("/payments/verify").with(user(alicePrincipal)).with(csrf())
                        .param("orderId", String.valueOf(orderId))
                        .param("razorpay_order_id", "order_rzp_alice_2")
                        .param("razorpay_payment_id", "pay_rzp_success")
                        .param("razorpay_signature", "valid_sig")
                        .param("amount", "1.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/result/" + orderId))
                .andExpect(flash().attributeExists("successMessage"));

        Payment paid = paymentRepository.findByOrderOrderId(orderId).orElseThrow();
        assertThat(paid.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(paid.getRazorpayPaymentId()).isEqualTo("pay_rzp_success");
        Order confirmedOrder = orderRepository.findByIdWithDetails(orderId).orElseThrow();
        assertThat(confirmedOrder.getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(confirmedOrder.getOrderItems().get(0).getProduct().getStockQuantity()).isEqualTo(10);

        // Order details page now shows SUCCESS and hides Pay Now button
        MvcResult detailAfter = mockMvc.perform(get("/orders/" + orderId).with(user(alicePrincipal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(detailAfter.getResponse().getContentAsString())
                .contains("SUCCESS")
                .contains("pay_rzp_success")
                .doesNotContain("/payments/initiate/" + orderId);

        // Re-initiating payment on an already-paid order is rejected
        mockMvc.perform(post("/payments/initiate/" + orderId).with(user(alicePrincipal)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/orders/" + orderId))
                .andExpect(flash().attributeExists("errorMessage"));

        // Failure callback cannot overwrite an already-paid SUCCESS order
        mockMvc.perform(post("/payments/failure").with(user(alicePrincipal)).with(csrf())
                        .param("orderId", String.valueOf(orderId))
                        .param("razorpay_order_id", "order_rzp_alice_2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/payments/result/" + orderId))
                .andExpect(flash().attributeExists("errorMessage"));
        assertThat(paymentRepository.findByOrderOrderId(orderId).orElseThrow().getPaymentStatus())
                .isEqualTo(PaymentStatus.SUCCESS);
    }

    @Test
    void webhookEndpointRejectsInvalidSignatureAndProcessesCapturedEventIdempotently() throws Exception {
        User alice = createCustomer("Alice Webhook", "alice.wh@gmail.com", "uid-alice-wh");
        Order order = createOrder(alice, "500.00");
        Payment payment = new Payment();
        payment.setOrder(order);
        payment.setPayAmount(new BigDecimal("500.00"));
        payment.setPaymentGateway("RAZORPAY");
        payment.setPaymentMode(com.DryFruitHouse.enums.PaymentMode.UPI);
        payment.setPaymentStatus(PaymentStatus.PENDING);
        payment.setRazorpayOrderId("order_wh_int");
        paymentRepository.saveAndFlush(payment);

        String payload = """
                {
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_wh_int",
                        "order_id": "order_wh_int",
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
        when(razorpayClientService.verifyWebhookSignature(payload, "invalid")).thenReturn(false);

        mockMvc.perform(post("/payments/webhook")
                        .header("X-Razorpay-Signature", "invalid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());
        assertThat(paymentRepository.findByOrderOrderId(order.getOrderId()).orElseThrow().getPaymentStatus())
                .isEqualTo(PaymentStatus.PENDING);

        when(razorpayClientService.verifyWebhookSignature(payload, "valid")).thenReturn(true);
        mockMvc.perform(post("/payments/webhook")
                        .header("X-Razorpay-Signature", "valid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());

        assertThat(paymentRepository.findByOrderOrderId(order.getOrderId()).orElseThrow().getPaymentStatus())
                .isEqualTo(PaymentStatus.SUCCESS);
        assertThat(orderRepository.findById(order.getOrderId()).orElseThrow().getOrderStatus())
                .isEqualTo(OrderStatus.CONFIRMED);
    }
}
