package com.DryFruitHouse.service;

import java.util.Optional;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.dto.ProfileForm;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.exception.ResourceNotFoundException;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProfileServiceImpl implements ProfileService {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public User getCurrentUser(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new AccessDeniedException("Authentication is required.");
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof CustomUserDetails userDetails && userDetails.getUserId() != null) {
            return userRepository.findById(userDetails.getUserId())
                    .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
        }

        String username = authentication.getName();
        return userRepository.findByEmail(username)
                .or(() -> userRepository.findByProviderUserId(username))
                .orElseThrow(() -> new ResourceNotFoundException("User account not found."));
    }

    @Override
    @Transactional
    public User updateProfile(Authentication authentication, ProfileForm form) {
        User currentUser = getCurrentUser(authentication);

        if (form == null || form.getName() == null || form.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Name is required.");
        }

        String trimmedName = form.getName().trim();
        if (trimmedName.length() > 100) {
            throw new IllegalArgumentException("Name must be at most 100 characters.");
        }

        String normalizedPhone = normalizePhone(form.getPhone());
        if (normalizedPhone != null) {
            if (!normalizedPhone.matches("^\\d{10}$")) {
                throw new IllegalArgumentException("Phone number must be exactly 10 digits.");
            }
            Optional<User> existingWithPhone = userRepository.findByPhone(normalizedPhone);
            if (existingWithPhone.isPresent()
                    && !existingWithPhone.get().getUserId().equals(currentUser.getUserId())) {
                throw new IllegalArgumentException("This phone number is already linked to another account.");
            }
        }

        currentUser.setName(trimmedName);
        currentUser.setPhone(normalizedPhone);
        return userRepository.save(currentUser);
    }

    private String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String trimmed = phone.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
