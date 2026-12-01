package com.DryFruitHouse.service;

import java.util.List;

import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.OrderViewDTO;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.enums.OrderStatus;

public interface OrderService {

    Order placeOrderFromCart(Authentication authentication, Long addressId);

    List<OrderViewDTO> getCustomerOrders(Authentication authentication);

    OrderViewDTO getCustomerOrderDetails(Long orderId, Authentication authentication);

    List<OrderViewDTO> getAllOrders(OrderStatus statusFilter);

    OrderViewDTO getAdminOrderDetails(Long orderId);

    void updateOrderStatus(Long orderId, OrderStatus newStatus);

    List<OrderStatus> getAllowedNextStatuses(OrderStatus currentStatus);

    long getTotalOrderCount();
}
