package com.DryFruitHouse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.enums.AuthProvider;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.repository.UserRepository;
import com.google.firebase.auth.FirebaseAuthException;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthAndSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private FirebaseTokenVerifier firebaseTokenVerifier;

    @Test
    void publicPagesAreAccessibleWithoutLogin() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/home")).andExpect(status().isOk());
        mockMvc.perform(get("/health")).andExpect(status().isOk());
        mockMvc.perform(get("/login")).andExpect(status().isOk());
        mockMvc.perform(get("/register")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void protectedRoutesRedirectAnonymousUsersToLogin() throws Exception {
        mockMvc.perform(get("/cart")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/orders")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/addresses")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/profile")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
        mockMvc.perform(get("/admin/dashboard")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void roleBasedAuthorizationEnforcesCustomerAndAdminBoundaries() throws Exception {
        mockMvc.perform(get("/admin/dashboard").with(user("cust@gmail.com").roles("CUSTOMER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/cart").with(user("admin@gmail.com").roles("ADMIN")))
                .andExpect(status().isForbidden());

        userRepository.saveAndFlush(new User(
                "Cust User", "cust@gmail.com", null, null,
                UserRole.CUSTOMER, AuthProvider.GOOGLE, "uid-cust-sec", true, true));

        // Authorized roles pass the SecurityFilterChain
        mockMvc.perform(get("/cart").with(user("cust@gmail.com").roles("CUSTOMER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/admin/dashboard").with(user("admin@gmail.com").roles("ADMIN")))
                .andExpect(status().isOk());

        userRepository.saveAndFlush(new User(
                "Admin User", "admin@gmail.com", null, null,
                UserRole.ADMIN, AuthProvider.GOOGLE, "uid-admin-profile", true, true));

        mockMvc.perform(get("/profile").with(user("admin@gmail.com").roles("ADMIN")))
                .andExpect(status().isOk());
    }

    @Test
    void firebaseLoginRequiresCsrfToken() throws Exception {
        mockMvc.perform(post("/auth/firebase-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"any-token\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void firebaseLoginCreatesSessionAndPersistsCustomerAndLogoutInvalidatesSession() throws Exception {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("valid-google-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-cust-100", "customer100@gmail.com", "Priya Deshmukh", true));

        MvcResult loginResult = mockMvc.perform(post("/auth/firebase-login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"valid-google-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.redirectUrl").value("/"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        User saved = userRepository.findByProviderUserId("uid-cust-100").orElse(null);
        assertThat(saved).isNotNull();
        assertThat(saved.getUserRole()).isEqualTo(UserRole.CUSTOMER);
        assertThat(saved.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(saved.getPhone()).isNull();

        // Session grants access to authenticated views
        MvcResult homeResult = mockMvc.perform(get("/").session(session))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(homeResult.getResponse().getContentAsString()).contains("Priya Deshmukh");

        // Logout invalidates session
        mockMvc.perform(post("/logout").session(session).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));

        mockMvc.perform(get("/cart").session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void existingAdminInDatabaseRetainsAdminRoleOnFirebaseLogin() throws Exception {
        userRepository.saveAndFlush(new User(
                "Root Admin",
                "root.admin@dryfruithouse.com",
                null,
                null,
                UserRole.ADMIN,
                AuthProvider.GOOGLE,
                "uid-admin-999",
                true,
                true
        ));

        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("admin-google-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-admin-999", "root.admin@dryfruithouse.com", "Root Admin", true));

        mockMvc.perform(post("/auth/firebase-login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"admin-google-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void inactiveUserIsBlockedFromFirebaseLogin() throws Exception {
        userRepository.saveAndFlush(new User(
                "Suspended User",
                "suspended@gmail.com",
                null,
                null,
                UserRole.CUSTOMER,
                AuthProvider.GOOGLE,
                "uid-inactive-55",
                true,
                false
        ));

        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("inactive-google-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-inactive-55", "suspended@gmail.com", "Suspended User", true));

        mockMvc.perform(post("/auth/firebase-login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"inactive-google-token\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Your account is inactive. Please contact support."));
    }

    @Test
    void invalidFirebaseTokenReturnsUnauthorized() throws Exception {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        FirebaseAuthException authException = mock(FirebaseAuthException.class);
        when(firebaseTokenVerifier.verifyIdToken("tampered-token")).thenThrow(authException);

        mockMvc.perform(post("/auth/firebase-login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"tampered-token\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginPageShowsMissingConfigNoticeWhenWebKeysUnsetAndUnconfiguredBackendReturns503() throws Exception {
        MvcResult loginResult = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andReturn();
        String html = loginResult.getResponse().getContentAsString();
        assertThat(html).contains("Firebase Web Config Missing");
        assertThat(html).contains("id=\"googleSignInBtn\"");
        assertThat(html).contains("disabled=\"disabled\"");

        when(firebaseTokenVerifier.isConfigured()).thenReturn(false);
        mockMvc.perform(post("/auth/firebase-login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"any-valid-looking-token\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void savedProtectedRouteRedirectWorksAfterFirebaseLoginAndRespectsRoleBoundaries() throws Exception {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);
        when(firebaseTokenVerifier.verifyIdToken("cust-saved-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-saved-1", "savedcust@gmail.com", "Saved Customer", true));

        // Anonymous customer requests /cart -> saved in session and redirected to /login
        MvcResult cartAttempt = mockMvc.perform(get("/cart"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"))
                .andReturn();
        MockHttpSession customerSession = (MockHttpSession) cartAttempt.getRequest().getSession(false);
        assertThat(customerSession).isNotNull();

        mockMvc.perform(post("/auth/firebase-login")
                        .session(customerSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"cust-saved-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redirectUrl").value("/cart"));

        // Customer trying /admin/dashboard first must NOT redirect into /admin/dashboard
        MvcResult adminAttemptByCustomer = mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        MockHttpSession custAdminAttemptSession = (MockHttpSession) adminAttemptByCustomer.getRequest().getSession(false);

        mockMvc.perform(post("/auth/firebase-login")
                        .session(custAdminAttemptSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"cust-saved-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.redirectUrl").value("/"));

        // Admin requesting /admin/dashboard gets redirected back to /admin/dashboard
        userRepository.saveAndFlush(new User(
                "Root Admin", "saved.admin@dryfruithouse.com", null, null,
                UserRole.ADMIN, AuthProvider.GOOGLE, "uid-saved-admin", true, true));
        when(firebaseTokenVerifier.verifyIdToken("admin-saved-token"))
                .thenReturn(new VerifiedFirebaseUser("uid-saved-admin", "saved.admin@dryfruithouse.com", "Root Admin", true));

        MvcResult adminAttempt = mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        MockHttpSession adminSession = (MockHttpSession) adminAttempt.getRequest().getSession(false);

        mockMvc.perform(post("/auth/firebase-login")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"admin-saved-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.redirectUrl").value("/admin/dashboard"));
    }
}
