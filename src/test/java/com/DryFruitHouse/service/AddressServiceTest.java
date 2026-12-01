package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.AddressForm;
import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class AddressServiceTest {

    @Mock
    private AddressRepository addressRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProfileService profileService;

    @InjectMocks
    private AddressServiceImpl addressService;

    private User customer(Long id, String email) {
        User u = new User("Customer " + id, email, null, null, UserRole.CUSTOMER, AuthProvider.GOOGLE, "uid-" + id, true, true);
        u.setUserId(id);
        return u;
    }

    private Authentication authFor(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        return new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
    }

    private AddressForm validForm() {
        AddressForm form = new AddressForm();
        form.setAddressType(AddressType.HOME);
        form.setReceiverName("Kiran More");
        form.setPhone("9876543210");
        form.setAddressLine1("Flat 401, Lotus Residency");
        form.setAddressLine2("Kothrud");
        form.setCity("Pune");
        form.setState("Maharashtra");
        form.setCountry("India");
        form.setPostalCode("411038");
        return form;
    }

    @Test
    void getAddressesAndCreateAddressAssociatesCurrentUser() {
        User owner = customer(1L, "kiran@gmail.com");
        Authentication auth = authFor(owner);

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(addressRepository.countByUserUserId(1L)).thenReturn(0L);
        when(addressRepository.save(any(Address.class))).thenAnswer(inv -> inv.getArgument(0));

        Address created = addressService.createAddress(validForm(), auth);

        assertThat(created.getUser()).isEqualTo(owner);
        assertThat(created.getIsDefault()).isTrue();
        assertThat(created.getCity()).isEqualTo("Pune");

        when(addressRepository.findByUserUserIdOrderByAddressIdDesc(1L)).thenReturn(List.of(created));
        assertThat(addressService.getAddressesForCurrentUser(auth)).hasSize(1);
    }

    @Test
    void updateOwnedAddressPreservesOwnerAndDefaultFlag() {
        User owner = customer(1L, "kiran@gmail.com");
        Authentication auth = authFor(owner);

        Address existing = new Address(
                AddressType.HOME, "Old Name", "Pune", "Old Line 1", null,
                "9876543210", "Maharashtra", "India", "411038", true, owner);

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(addressRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(addressRepository.save(any(Address.class))).thenAnswer(inv -> inv.getArgument(0));

        AddressForm form = validForm();
        form.setCity("Nashik");

        Address updated = addressService.updateAddress(5L, form, auth);
        assertThat(updated.getCity()).isEqualTo("Nashik");
        assertThat(updated.getUser()).isEqualTo(owner);
        assertThat(updated.getIsDefault()).isTrue();
    }

    @Test
    void accessingAnotherUsersAddressThrowsAccessDenied() {
        User owner = customer(1L, "owner@gmail.com");
        User attacker = customer(2L, "attacker@gmail.com");
        Authentication attackerAuth = authFor(attacker);

        Address ownersAddress = new Address(
                AddressType.HOME, "Owner", "Pune", "Line 1", null,
                "9876543210", "Maharashtra", "India", "411038", true, owner);

        when(profileService.getCurrentUser(attackerAuth)).thenReturn(attacker);
        when(addressRepository.findById(10L)).thenReturn(Optional.of(ownersAddress));

        assertThatThrownBy(() -> addressService.updateAddress(10L, validForm(), attackerAuth))
                .isInstanceOf(AccessDeniedException.class);

        assertThatThrownBy(() -> addressService.deleteAddress(10L, attackerAuth))
                .isInstanceOf(AccessDeniedException.class);

        verify(addressRepository, never()).save(any());
        verify(addressRepository, never()).delete(any());
    }

    @Test
    void missingAddressThrowsResourceNotFound() {
        User owner = customer(1L, "owner@gmail.com");
        Authentication auth = authFor(owner);

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(addressRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> addressService.getOwnedAddress(999L, auth))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteAddressBlockedWhenReferencedByOrder() {
        User owner = customer(1L, "owner@gmail.com");
        Authentication auth = authFor(owner);

        Address address = new Address(
                AddressType.HOME, "Owner", "Pune", "Line 1", null,
                "9876543210", "Maharashtra", "India", "411038", true, owner);

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(addressRepository.findById(7L)).thenReturn(Optional.of(address));
        when(orderRepository.existsByAddressAddressId(any())).thenReturn(true);

        assertThatThrownBy(() -> addressService.deleteAddress(7L, auth))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("existing order");

        verify(addressRepository, never()).delete(any());
    }

    @Test
    void deleteUnreferencedAddressSucceeds() {
        User owner = customer(1L, "owner@gmail.com");
        Authentication auth = authFor(owner);

        Address address = new Address(
                AddressType.HOME, "Owner", "Pune", "Line 1", null,
                "9876543210", "Maharashtra", "India", "411038", true, owner);

        when(profileService.getCurrentUser(auth)).thenReturn(owner);
        when(addressRepository.findById(7L)).thenReturn(Optional.of(address));
        when(orderRepository.existsByAddressAddressId(any())).thenReturn(false);

        addressService.deleteAddress(7L, auth);
        verify(addressRepository).delete(address);
    }

    @Test
    void createAddressRejectsInvalidPhone() {
        AddressForm badForm = validForm();
        badForm.setPhone("invalid");

        assertThatThrownBy(() -> addressService.createAddress(badForm, authFor(customer(1L, "a@b.com"))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
