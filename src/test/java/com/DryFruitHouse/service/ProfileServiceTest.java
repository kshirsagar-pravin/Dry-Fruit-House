package com.DryFruitHouse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.ProfileForm;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ProfileServiceImpl profileService;

    private User sampleCustomer() {
        User user = new User(
                "Asha Kulkarni",
                "asha@gmail.com",
                null,
                "9876543210",
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "uid-asha-1",
                true,
                true
        );
        user.setUserId(11L);
        return user;
    }

    private Authentication authFor(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        return new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
    }

    @Test
    void getCurrentUserResolvesFromCustomUserDetails() {
        User user = sampleCustomer();
        when(userRepository.findById(11L)).thenReturn(Optional.of(user));

        User resolved = profileService.getCurrentUser(authFor(user));

        assertThat(resolved.getUserId()).isEqualTo(11L);
        assertThat(resolved.getEmail()).isEqualTo("asha@gmail.com");
    }

    @Test
    void updateProfileUpdatesNameAndPhoneAndPreservesProtectedFields() {
        User user = sampleCustomer();
        when(userRepository.findById(11L)).thenReturn(Optional.of(user));
        when(userRepository.findByPhone("9123456789")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileForm form = new ProfileForm();
        form.setName("  Asha R. Kulkarni  ");
        form.setPhone("9123456789");

        User updated = profileService.updateProfile(authFor(user), form);

        assertThat(updated.getName()).isEqualTo("Asha R. Kulkarni");
        assertThat(updated.getPhone()).isEqualTo("9123456789");
        assertThat(updated.getEmail()).isEqualTo("asha@gmail.com");
        assertThat(updated.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(updated.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(updated.getProviderUserId()).isEqualTo("uid-asha-1");
        assertThat(updated.getIsActive()).isTrue();
    }

    @Test
    void updateProfileAllowsBlankPhoneAsNull() {
        User user = sampleCustomer();
        when(userRepository.findById(11L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        ProfileForm form = new ProfileForm();
        form.setName("Asha Kulkarni");
        form.setPhone("   ");

        User updated = profileService.updateProfile(authFor(user), form);
        assertThat(updated.getPhone()).isNull();
    }

    @Test
    void updateProfileRejectsBlankNameAndInvalidPhoneAndDuplicatePhone() {
        User user = sampleCustomer();
        when(userRepository.findById(11L)).thenReturn(Optional.of(user));

        ProfileForm blankName = new ProfileForm();
        blankName.setName("   ");
        assertThatThrownBy(() -> profileService.updateProfile(authFor(user), blankName))
                .isInstanceOf(IllegalArgumentException.class);

        ProfileForm badPhone = new ProfileForm();
        badPhone.setName("Asha");
        badPhone.setPhone("12345");
        assertThatThrownBy(() -> profileService.updateProfile(authFor(user), badPhone))
                .isInstanceOf(IllegalArgumentException.class);

        User otherUser = new User();
        otherUser.setUserId(22L);
        when(userRepository.findByPhone("9999988888")).thenReturn(Optional.of(otherUser));

        ProfileForm dupPhone = new ProfileForm();
        dupPhone.setName("Asha");
        dupPhone.setPhone("9999988888");
        assertThatThrownBy(() -> profileService.updateProfile(authFor(user), dupPhone))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already linked");

        verify(userRepository, never()).save(any());
    }
}
