package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;

import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;
import com.DryFruitHouse.security.FirebaseTokenVerifier;
import com.DryFruitHouse.security.VerifiedFirebaseUser;
import com.google.firebase.auth.FirebaseAuthException;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private FirebaseTokenVerifier firebaseTokenVerifier;

    @InjectMocks
    private AuthService authService;

    @Test
    void newGoogleUserIsCreatedWithCustomerRoleAndNullPhone() throws Exception {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("valid-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-new-1", "newuser@gmail.com", "New User", true));
        when(userRepository.findByProviderUserId("uid-new-1")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("newuser@gmail.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setUserId(10L);
            return u;
        });

        CustomUserDetails result = authService.authenticateWithFirebase("valid-token");

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User saved = userCaptor.getValue();

        assertThat(saved.getProviderUserId()).isEqualTo("uid-new-1");
        assertThat(saved.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(saved.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(saved.getPhone()).isNull();
        assertThat(saved.getPassword()).isNull();
        assertThat(saved.getIsActive()).isTrue();
        assertThat(saved.getIsVerified()).isTrue();

        assertThat(result.getUserId()).isEqualTo(10L);
        assertThat(result.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(result.getAuthorities()).extracting("authority").containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void existingAdminRetainsAdminRoleOnLogin() throws Exception {
        User admin = new User(
                "Store Admin",
                "admin@dryfruithouse.com",
                null,
                null,
                UserRole.ADMIN,
                AuthProvider.GOOGLE,
                "uid-admin-1",
                true,
                true
        );
        admin.setUserId(1L);

        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("admin-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-admin-1", "admin@dryfruithouse.com", "Store Admin", true));
        when(userRepository.findByProviderUserId("uid-admin-1")).thenReturn(Optional.of(admin));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomUserDetails result = authService.authenticateWithFirebase("admin-token");

        assertThat(result.getUserRole()).isEqualTo(UserRole.ADMIN);
        assertThat(result.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
    }

    @Test
    void inactiveUserIsRejectedAndNotSaved() throws Exception {
        User inactiveUser = new User(
                "Blocked User",
                "blocked@gmail.com",
                null,
                null,
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "uid-blocked-1",
                true,
                false
        );
        inactiveUser.setUserId(5L);

        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("blocked-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-blocked-1", "blocked@gmail.com", "Blocked User", true));
        when(userRepository.findByProviderUserId("uid-blocked-1")).thenReturn(Optional.of(inactiveUser));

        assertThatThrownBy(() -> authService.authenticateWithFirebase("blocked-token"))
                .isInstanceOf(DisabledException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void invalidFirebaseTokenThrowsBadCredentials() throws Exception {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        FirebaseAuthException authException = mock(FirebaseAuthException.class);
        when(firebaseTokenVerifier.verifyIdToken("bad-token")).thenThrow(authException);

        assertThatThrownBy(() -> authService.authenticateWithFirebase("bad-token"))
                .isInstanceOf(BadCredentialsException.class);

        verify(userRepository, never()).save(any());
    }

    @Test
    void unconfiguredFirebaseThrowsIllegalState() {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(false);

        assertThatThrownBy(() -> authService.authenticateWithFirebase("some-token"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void preSeededAdminMatchesEmailCaseInsensitivelyAndLinksUid() throws Exception {
        User preSeededAdmin = new User(
                "Store Owner",
                "Owner@DryFruitHouse.com",
                null,
                null,
                UserRole.ADMIN,
                AuthProvider.GOOGLE,
                null,
                true,
                true
        );
        preSeededAdmin.setUserId(2L);

        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("owner-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-owner-2", "owner@dryfruithouse.com", "Store Owner", true));
        when(userRepository.findByProviderUserId("uid-owner-2")).thenReturn(Optional.empty());
        when(userRepository.findByEmailIgnoreCase("owner@dryfruithouse.com")).thenReturn(Optional.of(preSeededAdmin));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomUserDetails result = authService.authenticateWithFirebase("owner-token");

        assertThat(result.getUserRole()).isEqualTo(UserRole.ADMIN);
        assertThat(preSeededAdmin.getProviderUserId()).isEqualTo("uid-owner-2");
        assertThat(result.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
    }
}
