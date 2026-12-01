package com.DryFruitHouse.dto;

import com.DryFruitHouse.enums.AddressType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class AddressForm {

    private Long addressId;

    @NotNull(message = "Address type is required")
    private AddressType addressType = AddressType.HOME;

    @NotBlank(message = "Receiver name is required")
    @Size(max = 50, message = "Receiver name must be at most 50 characters")
    private String receiverName;

    @NotBlank(message = "Phone number is required")
    @Pattern(regexp = "^\\d{10}$", message = "Phone number must be exactly 10 digits")
    private String phone;

    @NotBlank(message = "Address line 1 is required")
    @Size(max = 255, message = "Address line 1 must be at most 255 characters")
    private String addressLine1;

    @Size(max = 150, message = "Address line 2 must be at most 150 characters")
    private String addressLine2;

    @NotBlank(message = "City is required")
    @Size(max = 50, message = "City must be at most 50 characters")
    private String city;

    @NotBlank(message = "State is required")
    @Size(max = 50, message = "State must be at most 50 characters")
    private String state;

    @NotBlank(message = "Country is required")
    @Size(max = 50, message = "Country must be at most 50 characters")
    private String country = "India";

    @NotBlank(message = "Postal code is required")
    @Size(max = 10, message = "Postal code must be at most 10 characters")
    private String postalCode;
}
