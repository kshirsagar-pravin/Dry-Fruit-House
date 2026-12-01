package com.DryFruitHouse.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.dto.OrderItemViewDTO;
import com.DryFruitHouse.dto.OrderViewDTO;
import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Cart;
import com.DryFruitHouse.entity.CartItem;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.OrderItem;
import com.DryFruitHouse.entity.Payment;
import com.DryFruitHouse.entity.Product;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.PaymentStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.CartRepository;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private static final Map<OrderStatus, List<OrderStatus>> ALLOWED_TRANSITIONS = createTransitionMap();

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final AddressRepository addressRepository;
    private final ProductRepository productRepository;
    private final ProfileService profileService;

    private static Map<OrderStatus, List<OrderStatus>> createTransitionMap() {
        Map<OrderStatus, List<OrderStatus>> map = new EnumMap<>(OrderStatus.class);
        map.put(OrderStatus.PENDING, List.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED));
        map.put(OrderStatus.PLACED, List.of(OrderStatus.CONFIRMED, OrderStatus.PACKED, OrderStatus.CANCELLED));
        map.put(OrderStatus.CONFIRMED, List.of(OrderStatus.PACKED, OrderStatus.CANCELLED));
        map.put(OrderStatus.PACKED, List.of(OrderStatus.DELIVERED, OrderStatus.CANCELLED));
        map.put(OrderStatus.DELIVERED, List.of(OrderStatus.RETURNED));
        map.put(OrderStatus.CANCELLED, Collections.emptyList());
        map.put(OrderStatus.RETURNED, Collections.emptyList());
        return Collections.unmodifiableMap(map);
    }

    @Override
    @Transactional
    public Order placeOrderFromCart(Authentication authentication, Long addressId) {
        if (addressId == null || addressId <= 0) {
            throw new IllegalArgumentException("Please select a valid delivery address.");
        }

        User currentUser = profileService.getCurrentUser(authentication);
        if (currentUser.getUserRole() != UserRole.CUSTOMER) {
            throw new AccessDeniedException("Only customer accounts can place orders.");
        }

        Address selectedAddress = addressRepository.findById(addressId)
                .orElseThrow(() -> new ResourceNotFoundException("Selected delivery address was not found."));
        if (!selectedAddress.getUser().getUserId().equals(currentUser.getUserId())) {
            throw new AccessDeniedException("You do not have permission to use the selected delivery address.");
        }

        Cart cart = cartRepository.findByUserIdWithItems(currentUser.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("Your cart is empty. Add items before checking out."));

        if (cart.getCartItems() == null || cart.getCartItems().isEmpty()) {
            throw new IllegalArgumentException("Your cart is empty. Add items before checking out.");
        }

        Order order = new Order();
        order.setUser(currentUser);
        order.setAddress(selectedAddress);
        order.setOrderStatus(OrderStatus.PLACED);

        BigDecimal totalAmount = BigDecimal.ZERO;
        List<OrderItem> orderItems = new ArrayList<>();

        for (CartItem cartItem : cart.getCartItems()) {
            Integer requestedQuantity = cartItem.getQuantity();
            if (requestedQuantity == null || requestedQuantity <= 0) {
                throw new IllegalArgumentException("Cart contains an invalid item quantity.");
            }
            if (cartItem.getProduct() == null || cartItem.getProduct().getProductId() == null) {
                throw new ResourceNotFoundException("One or more products in your cart could not be found.");
            }

            Product product = productRepository.findByIdWithCategory(cartItem.getProduct().getProductId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "One or more products in your cart are no longer available."));

            validateProductForCheckout(product, requestedQuantity);

            BigDecimal unitPrice = product.getPrice();
            if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Invalid product price configured for '" + product.getProductName() + "'.");
            }

            BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(requestedQuantity));
            totalAmount = totalAmount.add(subtotal);

            orderItems.add(new OrderItem(order, product, requestedQuantity, unitPrice, subtotal));
        }

        order.setOrderItems(orderItems);
        order.setTotalAmount(totalAmount);

        Order savedOrder = orderRepository.saveAndFlush(order);

        cart.getCartItems().clear();
        cartRepository.save(cart);

        return savedOrder;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderViewDTO> getCustomerOrders(Authentication authentication) {
        User currentUser = profileService.getCurrentUser(authentication);
        List<Order> orders = orderRepository.findByUserIdWithDetails(currentUser.getUserId());
        return mapOrdersToDTOs(orders, false);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderViewDTO getCustomerOrderDetails(Long orderId, Authentication authentication) {
        if (orderId == null || orderId <= 0) {
            throw new ResourceNotFoundException("Order not found.");
        }

        User currentUser = profileService.getCurrentUser(authentication);
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (!order.getUser().getUserId().equals(currentUser.getUserId())) {
            throw new AccessDeniedException("You do not have permission to view this order.");
        }

        return mapOrderToDTO(order, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderViewDTO> getAllOrders(OrderStatus statusFilter) {
        List<Order> orders = (statusFilter == null)
                ? orderRepository.findAllWithDetails()
                : orderRepository.findByOrderStatusWithDetails(statusFilter);
        return mapOrdersToDTOs(orders, true);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderViewDTO getAdminOrderDetails(Long orderId) {
        if (orderId == null || orderId <= 0) {
            throw new ResourceNotFoundException("Order not found.");
        }

        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        return mapOrderToDTO(order, true);
    }

    @Override
    @Transactional
    public void updateOrderStatus(Long orderId, OrderStatus newStatus) {
        if (orderId == null || orderId <= 0) {
            throw new ResourceNotFoundException("Order not found.");
        }
        if (newStatus == null) {
            throw new IllegalArgumentException("Please select a valid order status.");
        }

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        OrderStatus currentStatus = order.getOrderStatus();
        List<OrderStatus> allowedNext = getAllowedNextStatuses(currentStatus);

        if (!allowedNext.contains(newStatus)) {
            throw new IllegalArgumentException(
                    "Cannot change order status from " + currentStatus + " to " + newStatus + ".");
        }

        order.setOrderStatus(newStatus);
        orderRepository.save(order);
    }

    @Override
    public List<OrderStatus> getAllowedNextStatuses(OrderStatus currentStatus) {
        if (currentStatus == null) {
            return Collections.emptyList();
        }
        return ALLOWED_TRANSITIONS.getOrDefault(currentStatus, Collections.emptyList());
    }

    @Override
    @Transactional(readOnly = true)
    public long getTotalOrderCount() {
        return orderRepository.count();
    }

    private void validateProductForCheckout(Product product, int requestedQuantity) {
        boolean productActive = Boolean.TRUE.equals(product.getIsActive());
        boolean categoryActive = product.getCategory() == null
                || Boolean.TRUE.equals(product.getCategory().getIsActive());

        if (!productActive || !categoryActive) {
            throw new IllegalArgumentException(
                    "Product '" + product.getProductName() + "' is currently unavailable. Please remove it from your cart.");
        }

        int availableStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
        if (availableStock <= 0) {
            throw new IllegalArgumentException(
                    "Product '" + product.getProductName() + "' is currently out of stock. Please remove it from your cart.");
        }
        if (requestedQuantity > availableStock) {
            throw new IllegalArgumentException(
                    "Insufficient stock for '" + product.getProductName() + "'. Available: "
                            + availableStock + ", requested: " + requestedQuantity + ".");
        }
    }

    private List<OrderViewDTO> mapOrdersToDTOs(List<Order> orders, boolean includeAdminTransitions) {
        List<OrderViewDTO> views = new ArrayList<>();
        for (Order order : orders) {
            views.add(mapOrderToDTO(order, includeAdminTransitions));
        }
        return views;
    }

    private OrderViewDTO mapOrderToDTO(Order order, boolean includeAdminTransitions) {
        List<OrderItemViewDTO> itemViews = new ArrayList<>();
        int totalQuantity = 0;

        if (order.getOrderItems() != null) {
            for (OrderItem item : order.getOrderItems()) {
                Product product = item.getProduct();
                Long productId = product != null ? product.getProductId() : null;
                String productName = product != null ? product.getProductName() : "Product";
                String productImage = product != null ? product.getProductImage() : null;
                BigDecimal weight = product != null ? product.getWeight() : null;

                itemViews.add(new OrderItemViewDTO(
                        productId,
                        productName,
                        productImage,
                        weight,
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getSubtotal()
                ));

                if (item.getQuantity() != null) {
                    totalQuantity += item.getQuantity();
                }
            }
        }

        Address address = order.getAddress();
        User customer = order.getUser();
        Payment payment = order.getPayment();
        PaymentStatus paymentStatus = payment != null ? payment.getPaymentStatus() : null;
        boolean paymentEligible = order.getOrderStatus() != OrderStatus.CANCELLED
                && order.getOrderStatus() != OrderStatus.RETURNED
                && order.getOrderStatus() != OrderStatus.DELIVERED
                && (paymentStatus == null
                || (paymentStatus != PaymentStatus.SUCCESS && paymentStatus != PaymentStatus.REFUNDED));

        List<OrderStatus> nextStatuses = includeAdminTransitions
                ? getAllowedNextStatuses(order.getOrderStatus())
                : Collections.emptyList();

        return new OrderViewDTO(
                order.getOrderId(),
                order.getOrderDate(),
                order.getOrderStatus(),
                order.getTotalAmount(),
                totalQuantity,
                itemViews.size(),
                customer != null ? customer.getName() : null,
                customer != null ? customer.getEmail() : null,
                address != null ? address.getAddressType() : null,
                address != null ? address.getReceiverName() : null,
                address != null ? address.getPhone() : null,
                address != null ? address.getAddressLine1() : null,
                address != null ? address.getAddressLine2() : null,
                address != null ? address.getCity() : null,
                address != null ? address.getState() : null,
                address != null ? address.getPostalCode() : null,
                address != null ? address.getCountry() : null,
                paymentStatus,
                payment != null ? payment.getPaymentMode() : null,
                payment != null ? payment.getRazorpayPaymentId() : null,
                payment != null ? payment.getPaymentDate() : null,
                paymentEligible,
                itemViews,
                nextStatuses
        );
    }
}
