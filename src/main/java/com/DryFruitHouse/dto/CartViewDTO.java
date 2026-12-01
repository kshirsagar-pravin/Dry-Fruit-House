package com.DryFruitHouse.dto;

import java.math.BigDecimal;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CartViewDTO {

    private List<CartItemViewDTO> items;
    private BigDecimal cartTotal;
    private int totalQuantity;
    private boolean hasStockWarnings;
}
