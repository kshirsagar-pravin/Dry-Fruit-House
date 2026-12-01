package com.DryFruitHouse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "firebase.web.api-key=synthetic-test-api-key",
        "firebase.web.auth-domain=synthetic-test.firebaseapp.com",
        "firebase.web.project-id=synthetic-test-project",
        "firebase.web.app-id=1:123456789:web:abcdef123456"
})
class LoginWebConfigIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FirebaseTokenVerifier firebaseTokenVerifier;

    @Test
    void loginPageEnablesGoogleSignInWhenWebConfigAndServerVerifierAreReady() throws Exception {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(true);

        MvcResult result = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("firebaseWebConfigured", true))
                .andExpect(model().attribute("firebaseServerConfigured", true))
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).doesNotContain("Firebase Web Config Missing");
        assertThat(html).doesNotContain("Server Verification Not Configured");
        assertThat(html).contains("id=\"googleSignInBtn\"");
        assertThat(html).doesNotContain("disabled=\"disabled\"");
        assertThat(html).contains("synthetic-test-api-key");
        assertThat(html).contains("synthetic-test.firebaseapp.com");
        assertThat(html).contains("synthetic-test-project");
        assertThat(html).contains("1:123456789:web:abcdef123456");
        assertThat(html).doesNotContain("PRIVATE KEY");
    }

    @Test
    void loginPageWarnsWhenWebConfigReadyButServerAdminSdkNotConfigured() throws Exception {
        when(firebaseTokenVerifier.isConfigured()).thenReturn(false);

        MvcResult result = mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("firebaseWebConfigured", true))
                .andExpect(model().attribute("firebaseServerConfigured", false))
                .andReturn();

        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("Server Verification Not Configured");
        assertThat(html).contains("FIREBASE_SERVICE_ACCOUNT_PATH");
    }
}
