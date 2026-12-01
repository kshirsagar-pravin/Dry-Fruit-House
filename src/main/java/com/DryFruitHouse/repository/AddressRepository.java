package com.DryFruitHouse.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.DryFruitHouse.entity.Address;

public interface AddressRepository extends JpaRepository<Address, Long> {

    List<Address> findByUserUserId(Long userId);

    List<Address> findByUserUserIdOrderByAddressIdDesc(Long userId);

    Optional<Address> findByAddressIdAndUserUserId(Long addressId, Long userId);

    Optional<Address> findByUserUserIdAndIsDefaultTrue(Long userId);

    long countByUserUserId(Long userId);
}
