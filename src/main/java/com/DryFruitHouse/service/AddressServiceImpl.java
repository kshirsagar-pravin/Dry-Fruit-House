package com.DryFruitHouse.service;

import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.dto.AddressForm;
import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.OrderRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AddressServiceImpl implements AddressService {

    private final AddressRepository addressRepository;
    private final OrderRepository orderRepository;
    private final ProfileService profileService;

    @Override
    @Transactional(readOnly = true)
    public List<Address> getAddressesForCurrentUser(Authentication authentication) {
        User currentUser = profileService.getCurrentUser(authentication);
        return addressRepository.findByUserUserIdOrderByAddressIdDesc(currentUser.getUserId());
    }

    @Override
    @Transactional(readOnly = true)
    public Address getOwnedAddress(Long addressId, Authentication authentication) {
        if (addressId == null || addressId <= 0) {
            throw new ResourceNotFoundException("Address not found.");
        }

        User currentUser = profileService.getCurrentUser(authentication);
        Address address = addressRepository.findById(addressId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found."));

        if (!address.getUser().getUserId().equals(currentUser.getUserId())) {
            throw new AccessDeniedException("You do not have permission to access this address.");
        }

        return address;
    }

    @Override
    @Transactional
    public Address createAddress(AddressForm form, Authentication authentication) {
        validateAddressForm(form);
        User currentUser = profileService.getCurrentUser(authentication);

        Address address = new Address();
        applyFormToEntity(form, address);
        address.setUser(currentUser);

        boolean firstAddress = addressRepository.countByUserUserId(currentUser.getUserId()) == 0;
        address.setIsDefault(firstAddress);

        return addressRepository.save(address);
    }

    @Override
    @Transactional
    public Address updateAddress(Long addressId, AddressForm form, Authentication authentication) {
        Address existingAddress = getOwnedAddress(addressId, authentication);
        validateAddressForm(form);

        applyFormToEntity(form, existingAddress);
        return addressRepository.save(existingAddress);
    }

    @Override
    @Transactional
    public void deleteAddress(Long addressId, Authentication authentication) {
        Address existingAddress = getOwnedAddress(addressId, authentication);

        if (orderRepository.existsByAddressAddressId(existingAddress.getAddressId())) {
            throw new IllegalStateException(
                    "Cannot delete this address because it is linked to an existing order.");
        }

        addressRepository.delete(existingAddress);
    }

    private void validateAddressForm(AddressForm form) {
        if (form == null) {
            throw new IllegalArgumentException("Address details are required.");
        }
        if (form.getAddressType() == null) {
            throw new IllegalArgumentException("Address type is required.");
        }
        if (isBlank(form.getReceiverName()) || form.getReceiverName().trim().length() > 50) {
            throw new IllegalArgumentException("Receiver name is required (max 50 characters).");
        }
        if (isBlank(form.getPhone()) || !form.getPhone().trim().matches("^\\d{10}$")) {
            throw new IllegalArgumentException("Phone number must be exactly 10 digits.");
        }
        if (isBlank(form.getAddressLine1()) || form.getAddressLine1().trim().length() > 255) {
            throw new IllegalArgumentException("Address line 1 is required (max 255 characters).");
        }
        if (form.getAddressLine2() != null && form.getAddressLine2().trim().length() > 150) {
            throw new IllegalArgumentException("Address line 2 must be at most 150 characters.");
        }
        if (isBlank(form.getCity()) || form.getCity().trim().length() > 50) {
            throw new IllegalArgumentException("City is required (max 50 characters).");
        }
        if (isBlank(form.getState()) || form.getState().trim().length() > 50) {
            throw new IllegalArgumentException("State is required (max 50 characters).");
        }
        if (isBlank(form.getCountry()) || form.getCountry().trim().length() > 50) {
            throw new IllegalArgumentException("Country is required (max 50 characters).");
        }
        if (isBlank(form.getPostalCode()) || form.getPostalCode().trim().length() > 10) {
            throw new IllegalArgumentException("Postal code is required (max 10 characters).");
        }
    }

    private void applyFormToEntity(AddressForm form, Address address) {
        address.setAddressType(form.getAddressType());
        address.setReceiverName(form.getReceiverName().trim());
        address.setPhone(form.getPhone().trim());
        address.setAddressLine1(form.getAddressLine1().trim());
        address.setAddressLine2(trimToNull(form.getAddressLine2()));
        address.setCity(form.getCity().trim());
        address.setState(form.getState().trim());
        address.setCountry(form.getCountry().trim());
        address.setPostalCode(form.getPostalCode().trim());
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
