package com.DryFruitHouse.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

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
public class PaymentResultDTO {

    private Long orderId;
    private OrderStatus orderStatus;
    private PaymentStatus paymentStatus;
    private PaymentMode paymentMode;
    private BigDecimal amount;
    private String currency;
    private String razorpayOrderId;
    private String razorpayPaymentId;
    private LocalDateTime paymentDate;
    private String outcome;
    private String message;
    private boolean retryAllowed;
}
