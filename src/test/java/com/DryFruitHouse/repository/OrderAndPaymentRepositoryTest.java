package com.DryFruitHouse.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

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
import com.DryFruitHouse.enums.PaymentMode;
import com.DryFruitHouse.enums.PaymentStatus;
import com.DryFruitHouse.enums.UserRole;

import jakarta.persistence.EntityManager;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class OrderAndPaymentRepositoryTest {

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

    @Autowired
    private EntityManager entityManager;

    @Test
    void saveAndFetchOrderWithItemsAndLinkedPayment() {
        User user = userRepository.saveAndFlush(new User(
                "Vikram Desai",
                "vikram.order@example.com",
                null,
                "9012345678",
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "firebase-uid-order-1",
                true,
                true
        ));
        Address address = addressRepository.saveAndFlush(new Address(
                AddressType.HOME, "Vikram Desai", "Mumbai", "Andheri West", "Link Road",
                "9012345678", "Maharashtra", "India", "400053", true, user
        ));
        Category category = categoryRepository.saveAndFlush(new Category("Walnuts", "Kashmiri walnuts", "walnut.jpg"));
        Product walnut = productRepository.saveAndFlush(new Product(
                "Kashmiri Walnuts", "Shelled halves",
                new BigDecimal("250.00"), new BigDecimal("420.00"), 15, "walnuts.jpg", category
        ));

        Order order = new Order(new BigDecimal("840.00"), OrderStatus.CONFIRMED, user);
        order.setAddress(address);
        order.getOrderItems().add(new OrderItem(order, walnut, 2, new BigDecimal("420.00"), new BigDecimal("840.00")));

        order = orderRepository.saveAndFlush(order);

        Payment payment = new Payment(
                PaymentMode.UPI,
                PaymentStatus.SUCCESS,
                new BigDecimal("840.00"),
                "pay_test_12345",
                "RAZORPAY",
                order
        );
        payment.setRazorpayOrderId("order_rzp_12345");
        payment.setRazorpaySignature("sig_test_abc");

        payment = paymentRepository.saveAndFlush(payment);
        entityManager.clear();

        Optional<Order> fetchedOrder = orderRepository.findByOrderIdAndUserIdWithDetails(order.getOrderId(), user.getUserId());
        assertThat(fetchedOrder).isPresent();
        assertThat(fetchedOrder.get().getOrderItems()).hasSize(1);
        assertThat(fetchedOrder.get().getAddress().getCity()).isEqualTo("Mumbai");

        List<Order> confirmedOrders = orderRepository.findByOrderStatus(OrderStatus.CONFIRMED);
        assertThat(confirmedOrders).extracting(Order::getOrderId).contains(order.getOrderId());

        assertThat(paymentRepository.findByOrderOrderId(order.getOrderId())).isPresent();
        assertThat(paymentRepository.findByRazorpayOrderId("order_rzp_12345")).isPresent();
        assertThat(paymentRepository.findByRazorpayPaymentId("pay_test_12345")).isPresent();
        assertThat(paymentRepository.findByOrderUserUserId(user.getUserId())).hasSize(1);
        assertThat(payment.getPaymentId()).isNotNull();
        assertThat(payment.getRazorpaySignature()).isEqualTo("sig_test_abc");
    }
}
