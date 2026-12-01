package com.DryFruitHouse.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.enums.OrderStatus;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByUserUserId(Long userId);

    List<Order> findByOrderStatus(OrderStatus orderStatus);

    Optional<Order> findByOrderIdAndUserUserId(Long orderId, Long userId);

    boolean existsByAddressAddressId(Long addressId);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.orderItems oi LEFT JOIN FETCH oi.product LEFT JOIN FETCH o.address LEFT JOIN FETCH o.user LEFT JOIN FETCH o.payment WHERE o.orderId = :orderId")
    Optional<Order> findByIdWithDetails(@Param("orderId") Long orderId);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.orderItems oi LEFT JOIN FETCH oi.product LEFT JOIN FETCH o.address LEFT JOIN FETCH o.user LEFT JOIN FETCH o.payment WHERE o.orderId = :orderId AND o.user.userId = :userId")
    Optional<Order> findByOrderIdAndUserIdWithDetails(@Param("orderId") Long orderId, @Param("userId") Long userId);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.orderItems oi LEFT JOIN FETCH oi.product LEFT JOIN FETCH o.address LEFT JOIN FETCH o.payment WHERE o.user.userId = :userId ORDER BY o.orderDate DESC, o.orderId DESC")
    List<Order> findByUserIdWithDetails(@Param("userId") Long userId);

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.orderItems oi LEFT JOIN FETCH oi.product LEFT JOIN FETCH o.address LEFT JOIN FETCH o.user LEFT JOIN FETCH o.payment ORDER BY o.orderDate DESC, o.orderId DESC")
    List<Order> findAllWithDetails();

    @Query("SELECT DISTINCT o FROM Order o LEFT JOIN FETCH o.orderItems oi LEFT JOIN FETCH oi.product LEFT JOIN FETCH o.address LEFT JOIN FETCH o.user LEFT JOIN FETCH o.payment WHERE o.orderStatus = :orderStatus ORDER BY o.orderDate DESC, o.orderId DESC")
    List<Order> findByOrderStatusWithDetails(@Param("orderStatus") OrderStatus orderStatus);
}
