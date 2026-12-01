package com.DryFruitHouse.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.PaymentMode;
import com.DryFruitHouse.enums.PaymentStatus;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OrderViewDTO {

    private Long orderId;
    private LocalDateTime orderDate;
    private OrderStatus orderStatus;
    private BigDecimal totalAmount;
    private int totalQuantity;
    private int distinctItemCount;

    private String customerName;
    private String customerEmail;

    private AddressType addressType;
    private String receiverName;
    private String deliveryPhone;
    private String addressLine1;
    private String addressLine2;
    private String city;
    private String state;
    private String postalCode;
    private String country;

    private PaymentStatus paymentStatus;
    private PaymentMode paymentMode;
    private String razorpayPaymentId;
    private LocalDateTime paymentDate;
    private boolean paymentEligible;

    private List<OrderItemViewDTO> items;
    private List<OrderStatus> allowedNextStatuses;
}
