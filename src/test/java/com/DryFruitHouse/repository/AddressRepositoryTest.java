package com.DryFruitHouse.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AddressRepositoryTest {

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void saveAndFindAddressesAndDefaultAddressByUserId() {
        User user = userRepository.saveAndFlush(new User(
                "Rohan Patil",
                "rohan.addr@example.com",
                null,
                "9123456789",
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "firebase-uid-addr-1",
                true,
                true
        ));

        Address home = new Address(
                AddressType.HOME, "Rohan Patil", "Pune", "Baner Road", "Near Balewadi",
                "9123456789", "Maharashtra", "India", "411045", true, user
        );
        Address office = new Address(
                AddressType.OFFICE, "Rohan Patil", "Pune", "Hinjewadi Phase 2", "IT Park",
                "9123456789", "Maharashtra", "India", "411057", false, user
        );

        addressRepository.saveAndFlush(home);
        addressRepository.saveAndFlush(office);

        List<Address> userAddresses = addressRepository.findByUserUserId(user.getUserId());
        assertThat(userAddresses).hasSize(2);

        Optional<Address> defaultAddr = addressRepository.findByUserUserIdAndIsDefaultTrue(user.getUserId());
        assertThat(defaultAddr).isPresent();
        assertThat(defaultAddr.get().getAddressType()).isEqualTo(AddressType.HOME);
        assertThat(defaultAddr.get().getCity()).isEqualTo("Pune");
    }
}
