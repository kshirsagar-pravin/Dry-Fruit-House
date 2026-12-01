package com.DryFruitHouse.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.entity.Address;
import com.DryFruitHouse.entity.Order;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AddressType;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.OrderStatus;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.AddressRepository;
import com.DryFruitHouse.repository.OrderRepository;
import com.DryFruitHouse.repository.UserRepository;
import com.DryFruitHouse.security.CustomUserDetails;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProfileAndAddressIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AddressRepository addressRepository;

    @Autowired
    private OrderRepository orderRepository;

    private User createCustomer(String name, String email, String uid) {
        return userRepository.saveAndFlush(new User(
                name, email, null, null, UserRole.CUSTOMER, AuthProvider.GOOGLE, uid, true, true));
    }

    @Test
    void anonymousUsersAreRedirectedFromProfileAndAddressRoutes() throws Exception {
        mockMvc.perform(get("/profile")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/addresses")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/addresses/add")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/addresses/edit/1")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(post("/addresses/delete/1").with(csrf())).andExpect(status().is3xxRedirection()).andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void customerCanViewAndUpdateOwnProfileWithoutModifyingProtectedFields() throws Exception {
        User customer = createCustomer("Neha Joshi", "neha@gmail.com", "uid-neha-1");
        CustomUserDetails principal = new CustomUserDetails(customer);

        MvcResult getResult = mockMvc.perform(get("/profile").with(user(principal)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(getResult.getResponse().getContentAsString())
                .contains("neha@gmail.com")
                .contains("Neha Joshi");

        // Attempt to tamper protected fields alongside valid name/phone update
        mockMvc.perform(post("/profile")
                        .with(user(principal))
                        .with(csrf())
                        .param("name", "Neha S. Joshi")
                        .param("phone", "9876501234")
                        .param("email", "hacked@evil.com")
                        .param("userRole", "ADMIN")
                        .param("isActive", "false")
                        .param("userId", "9999"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile"))
                .andExpect(flash().attributeExists("successMessage"));

        User updated = userRepository.findById(customer.getUserId()).orElseThrow();
        assertThat(updated.getName()).isEqualTo("Neha S. Joshi");
        assertThat(updated.getPhone()).isEqualTo("9876501234");
        assertThat(updated.getEmail()).isEqualTo("neha@gmail.com");
        assertThat(updated.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(updated.getIsActive()).isTrue();
    }

    @Test
    void customerAddressCrudAndOwnershipAndCsrfAreEnforced() throws Exception {
        User alice = createCustomer("Alice", "alice@gmail.com", "uid-alice-1");
        User bob = createCustomer("Bob", "bob@gmail.com", "uid-bob-1");
        CustomUserDetails alicePrincipal = new CustomUserDetails(alice);
        CustomUserDetails bobPrincipal = new CustomUserDetails(bob);

        // CSRF required for POST
        mockMvc.perform(post("/addresses/add")
                        .with(user(alicePrincipal))
                        .param("addressType", "HOME")
                        .param("receiverName", "Alice")
                        .param("phone", "9876543210")
                        .param("addressLine1", "123 MG Road")
                        .param("city", "Pune")
                        .param("state", "Maharashtra")
                        .param("country", "India")
                        .param("postalCode", "411001"))
                .andExpect(status().isForbidden());

        // Alice creates address (even if tampered userId param is passed, ownership stays Alice)
        mockMvc.perform(post("/addresses/add")
                        .with(user(alicePrincipal))
                        .with(csrf())
                        .param("userId", bob.getUserId().toString())
                        .param("addressType", "HOME")
                        .param("receiverName", "Alice")
                        .param("phone", "9876543210")
                        .param("addressLine1", "123 MG Road")
                        .param("city", "Pune")
                        .param("state", "Maharashtra")
                        .param("country", "India")
                        .param("postalCode", "411001"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/addresses"));

        List<Address> aliceAddresses = addressRepository.findByUserUserIdOrderByAddressIdDesc(alice.getUserId());
        assertThat(aliceAddresses).hasSize(1);
        Address saved = aliceAddresses.get(0);
        assertThat(saved.getUser().getUserId()).isEqualTo(alice.getUserId());

        // Bob cannot view edit page, edit, or delete Alice's address
        mockMvc.perform(get("/addresses/edit/" + saved.getAddressId()).with(user(bobPrincipal)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/addresses/edit/" + saved.getAddressId())
                        .with(user(bobPrincipal))
                        .with(csrf())
                        .param("addressType", "OFFICE")
                        .param("receiverName", "Bob")
                        .param("phone", "9111111111")
                        .param("addressLine1", "Hacked Street")
                        .param("city", "Mumbai")
                        .param("state", "Maharashtra")
                        .param("country", "India")
                        .param("postalCode", "400001"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/addresses/delete/" + saved.getAddressId())
                        .with(user(bobPrincipal))
                        .with(csrf()))
                .andExpect(status().isForbidden());

        // Alice edits her own address
        mockMvc.perform(post("/addresses/edit/" + saved.getAddressId())
                        .with(user(alicePrincipal))
                        .with(csrf())
                        .param("addressType", "OFFICE")
                        .param("receiverName", "Alice Office")
                        .param("phone", "9876543211")
                        .param("addressLine1", "IT Park Phase 1")
                        .param("city", "Pune")
                        .param("state", "Maharashtra")
                        .param("country", "India")
                        .param("postalCode", "411057"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/addresses"));

        Address updated = addressRepository.findById(saved.getAddressId()).orElseThrow();
        assertThat(updated.getReceiverName()).isEqualTo("Alice Office");
        assertThat(updated.getAddressType()).isEqualTo(AddressType.OFFICE);

        // Alice deletes her own unreferenced address
        mockMvc.perform(post("/addresses/delete/" + saved.getAddressId())
                        .with(user(alicePrincipal))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/addresses"))
                .andExpect(flash().attributeExists("successMessage"));

        assertThat(addressRepository.findById(saved.getAddressId())).isEmpty();
    }

    @Test
    void customerCannotDeleteAddressReferencedByOrder() throws Exception {
        User customer = createCustomer("Riya", "riya@gmail.com", "uid-riya-1");
        CustomUserDetails principal = new CustomUserDetails(customer);

        Address address = addressRepository.saveAndFlush(new Address(
                AddressType.HOME, "Riya", "Pune", "FC Road", null,
                "9876543210", "Maharashtra", "India", "411004", true, customer));

        Order order = new Order(new BigDecimal("500.00"), OrderStatus.PLACED, customer);
        order.setAddress(address);
        orderRepository.saveAndFlush(order);

        mockMvc.perform(post("/addresses/delete/" + address.getAddressId())
                        .with(user(principal))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/addresses"))
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(addressRepository.findById(address.getAddressId())).isPresent();
    }
}
