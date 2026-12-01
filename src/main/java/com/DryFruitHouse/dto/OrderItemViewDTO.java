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
public class OrderItemViewDTO {

    private Long productId;
    private String productName;
    private String productImage;
    private BigDecimal weight;
    private Integer quantity;
    private BigDecimal unitPrice;
    private BigDecimal subtotal;
}
