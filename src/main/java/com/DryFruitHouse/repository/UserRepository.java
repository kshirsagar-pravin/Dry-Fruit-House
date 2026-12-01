package com.DryFruitHouse.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.UserRole;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByPhone(String phone);

    Optional<User> findByProviderUserId(String providerUserId);

    Optional<User> findByName(String name);

    List<User> findByUserRole(UserRole userRole);

    List<User> findByIsActiveTrue();
}
