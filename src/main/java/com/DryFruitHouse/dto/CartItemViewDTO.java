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
public class CartItemViewDTO {

    private Long cartItemId;
    private Long productId;
    private String productName;
    private String productImage;
    private BigDecimal weight;
    private BigDecimal unitPrice;
    private Integer quantity;
    private BigDecimal subtotal;
    private Integer availableStock;
    private boolean available;
    private String stockWarning;
}
