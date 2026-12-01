package com.DryFruitHouse.dto;

import java.math.BigDecimal;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PaymentCheckoutDTO {

    private Long orderId;
    private String razorpayKeyId;
    private String razorpayOrderId;
    private long amountInPaise;
    private BigDecimal amountInInr;
    private String currency;
    private String customerName;
    private String customerEmail;
    private String customerPhone;
}
