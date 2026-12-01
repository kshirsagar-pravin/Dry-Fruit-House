package com.DryFruitHouse.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void saveAndFindGoogleUserWithoutPhone() {
        User user = new User(
                "Aarav Sharma",
                "aarav.test@example.com",
                null,
                null,
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "firebase-uid-001",
                true,
                true
        );

        User saved = userRepository.saveAndFlush(user);

        assertThat(saved.getUserId()).isNotNull();
        Optional<User> byUid = userRepository.findByProviderUserId("firebase-uid-001");
        assertThat(byUid).isPresent();
        assertThat(byUid.get().getEmail()).isEqualTo("aarav.test@example.com");
        assertThat(byUid.get().getPhone()).isNull();
    }

    @Test
    void findByEmailPhoneRoleNameAndActiveStatus() {
        User customer = new User(
                "Meera Nair",
                "meera.test@example.com",
                null,
                "9876543210",
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "firebase-uid-002",
                true,
                true
        );
        User inactiveAdmin = new User(
                "Admin Inactive",
                "admin.inactive@example.com",
                null,
                "9876543211",
                UserRole.ADMIN,
                AuthProvider.LOCAL,
                null,
                true,
                false
        );
        userRepository.saveAndFlush(customer);
        userRepository.saveAndFlush(inactiveAdmin);

        assertThat(userRepository.findByEmail("meera.test@example.com")).isPresent();
        assertThat(userRepository.findByPhone("9876543210")).isPresent();
        assertThat(userRepository.findByName("Meera Nair")).isPresent();

        List<User> admins = userRepository.findByUserRole(UserRole.ADMIN);
        assertThat(admins).extracting(User::getEmail).contains("admin.inactive@example.com");

        List<User> activeUsers = userRepository.findByIsActiveTrue();
        assertThat(activeUsers).extracting(User::getEmail)
                .contains("meera.test@example.com")
                .doesNotContain("admin.inactive@example.com");
    }
}
