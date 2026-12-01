package com.DryFruitHouse.service;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;
import com.DryFruitHouse.security.FirebaseTokenVerifier;
import com.DryFruitHouse.security.VerifiedFirebaseUser;
import com.google.firebase.auth.FirebaseAuthException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final FirebaseTokenVerifier firebaseTokenVerifier;

    @Transactional(readOnly = true)
    public boolean isFirebaseServerConfigured() {
        return firebaseTokenVerifier.isConfigured();
    }

    @Transactional
    public CustomUserDetails authenticateWithFirebase(String idToken) {
        if (idToken == null || idToken.isBlank()) {
            throw new IllegalArgumentException("Firebase ID token is required.");
        }

        if (!firebaseTokenVerifier.isConfigured()) {
            throw new IllegalStateException("Firebase authentication is not configured on the server.");
        }

        VerifiedFirebaseUser firebaseUser;
        try {
            firebaseUser = firebaseTokenVerifier.verifyIdToken(idToken);
        } catch (FirebaseAuthException | IllegalArgumentException ex) {
            throw new BadCredentialsException("Invalid or expired Firebase ID token.", ex);
        }

        if (firebaseUser == null || firebaseUser.getUid() == null || firebaseUser.getUid().isBlank()) {
            throw new BadCredentialsException("Verified Firebase token is missing user UID.");
        }

        User user = findOrCreateGoogleUser(firebaseUser);

        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new DisabledException("Your account is inactive. Please contact support.");
        }

        User savedUser = userRepository.save(user);
        return new CustomUserDetails(savedUser);
    }

    private User findOrCreateGoogleUser(VerifiedFirebaseUser firebaseUser) {
        User existingByUid = userRepository.findByProviderUserId(firebaseUser.getUid()).orElse(null);
        if (existingByUid != null) {
            updateProfileDetailsIfNeeded(existingByUid, firebaseUser);
            return existingByUid;
        }

        if (firebaseUser.getEmail() != null && !firebaseUser.getEmail().isBlank() && firebaseUser.isEmailVerified()) {
            String normalizedEmail = firebaseUser.getEmail().trim();
            User existingByEmail = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
            if (existingByEmail != null) {
                existingByEmail.setProviderUserId(firebaseUser.getUid());
                existingByEmail.setAuthProvider(AuthProvider.GOOGLE);
                updateProfileDetailsIfNeeded(existingByEmail, firebaseUser);
                return existingByEmail;
            }
        }

        User newUser = new User();
        newUser.setProviderUserId(firebaseUser.getUid());
        newUser.setAuthProvider(AuthProvider.GOOGLE);
        newUser.setEmail(firebaseUser.getEmail());
        newUser.setName(firebaseUser.getName());
        newUser.setPassword(null);
        newUser.setPhone(null);
        newUser.setUserRole(UserRole.CUSTOMER);
        newUser.setIsVerified(firebaseUser.isEmailVerified());
        newUser.setIsActive(true);
        return newUser;
    }

    private void updateProfileDetailsIfNeeded(User user, VerifiedFirebaseUser firebaseUser) {
        if ((user.getName() == null || user.getName().isBlank())
                && firebaseUser.getName() != null
                && !firebaseUser.getName().isBlank()) {
            user.setName(firebaseUser.getName());
        }

        if (firebaseUser.getEmail() != null && !firebaseUser.getEmail().isBlank()) {
            user.setEmail(firebaseUser.getEmail());
        }

        if (firebaseUser.isEmailVerified()) {
            user.setIsVerified(true);
        }
    }
}
