package com.DryFruitHouse.service;

import java.util.List;

import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.AddressForm;
import com.DryFruitHouse.entity.Address;

public interface AddressService {

    List<Address> getAddressesForCurrentUser(Authentication authentication);

    Address getOwnedAddress(Long addressId, Authentication authentication);

    Address createAddress(AddressForm form, Authentication authentication);

    Address updateAddress(Long addressId, AddressForm form, Authentication authentication);

    void deleteAddress(Long addressId, Authentication authentication);
}
