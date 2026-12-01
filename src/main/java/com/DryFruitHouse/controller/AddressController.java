package com.DryFruitHouse.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.DryFruitHouse.dto.AddressForm;
import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.service.AddressService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/addresses")
@RequiredArgsConstructor
public class AddressController {

    private final AddressService addressService;

    @GetMapping
    public String listAddresses(Authentication authentication, Model model) {
        model.addAttribute("addresses", addressService.getAddressesForCurrentUser(authentication));
        return "address/list";
    }

    @GetMapping("/add")
    public String showAddForm(Model model) {
        model.addAttribute("addressForm", new AddressForm());
        model.addAttribute("addressTypes", AddressType.values());
        model.addAttribute("isEdit", false);
        return "address/form";
    }

    @PostMapping("/add")
    public String createAddress(
            Authentication authentication,
            @Valid @ModelAttribute("addressForm") AddressForm addressForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {

        if (bindingResult.hasErrors()) {
            model.addAttribute("addressTypes", AddressType.values());
            model.addAttribute("isEdit", false);
            return "address/form";
        }

        try {
            addressService.createAddress(addressForm, authentication);
            redirectAttributes.addFlashAttribute("successMessage", "Address added successfully.");
            return "redirect:/addresses";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("addressTypes", AddressType.values());
            model.addAttribute("isEdit", false);
            return "address/form";
        }
    }

    @GetMapping("/edit/{id}")
    public String showEditForm(
            @PathVariable("id") Long addressId,
            Authentication authentication,
            Model model) {

        Address address = addressService.getOwnedAddress(addressId, authentication);

        AddressForm form = new AddressForm();
        form.setAddressId(address.getAddressId());
        form.setAddressType(address.getAddressType());
        form.setReceiverName(address.getReceiverName());
        form.setPhone(address.getPhone());
        form.setAddressLine1(address.getAddressLine1());
        form.setAddressLine2(address.getAddressLine2());
        form.setCity(address.getCity());
        form.setState(address.getState());
        form.setCountry(address.getCountry());
        form.setPostalCode(address.getPostalCode());

        model.addAttribute("addressForm", form);
        model.addAttribute("addressTypes", AddressType.values());
        model.addAttribute("isEdit", true);
        return "address/form";
    }

    @PostMapping("/edit/{id}")
    public String updateAddress(
            @PathVariable("id") Long addressId,
            Authentication authentication,
            @Valid @ModelAttribute("addressForm") AddressForm addressForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {

        addressForm.setAddressId(addressId);
        if (bindingResult.hasErrors()) {
            model.addAttribute("addressTypes", AddressType.values());
            model.addAttribute("isEdit", true);
            return "address/form";
        }

        try {
            addressService.updateAddress(addressId, addressForm, authentication);
            redirectAttributes.addFlashAttribute("successMessage", "Address updated successfully.");
            return "redirect:/addresses";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("addressTypes", AddressType.values());
            model.addAttribute("isEdit", true);
            return "address/form";
        }
    }

    @PostMapping("/delete/{id}")
    public String deleteAddress(
            @PathVariable("id") Long addressId,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            addressService.deleteAddress(addressId, authentication);
            redirectAttributes.addFlashAttribute("successMessage", "Address deleted successfully.");
        } catch (IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/addresses";
    }
}
