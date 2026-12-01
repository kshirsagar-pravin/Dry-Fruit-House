package com.DryFruitHouse.info;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class InfoPagesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void policyContactAndAboutPagesRenderPubliclyWithExpectedContentAndFooter() throws Exception {
        MvcResult returnRes = mockMvc.perform(get("/return-policy")).andExpect(status().isOk()).andReturn();
        assertThat(returnRes.getResponse().getContentAsString())
                .contains("Return Policy")
                .contains("48 hours of delivery")
                .contains("Customer Support")
                .contains("/exchange-policy")
                .contains("/cancellation-policy")
                .contains("/contact")
                .contains("/about#owner");

        MvcResult exchangeRes = mockMvc.perform(get("/exchange-policy")).andExpect(status().isOk()).andReturn();
        assertThat(exchangeRes.getResponse().getContentAsString())
                .contains("Exchange Policy")
                .contains("48 hours of delivery")
                .contains("verified product quality issue");

        MvcResult cancelRes = mockMvc.perform(get("/cancellation-policy")).andExpect(status().isOk()).andReturn();
        assertThat(cancelRes.getResponse().getContentAsString())
                .contains("Cancellation Policy")
                .contains("before dispatch");

        MvcResult contactRes = mockMvc.perform(get("/contact")).andExpect(status().isOk()).andReturn();
        assertThat(contactRes.getResponse().getContentAsString())
                .contains("Contact Us")
                .contains("[ADD BUSINESS EMAIL]")
                .contains("[ADD BUSINESS PHONE]")
                .contains("[ADD BUSINESS ADDRESS]")
                .contains("[ADD SUPPORT HOURS]");

        MvcResult aboutRes = mockMvc.perform(get("/about")).andExpect(status().isOk()).andReturn();
        assertThat(aboutRes.getResponse().getContentAsString())
                .contains("About DryFruitHouse")
                .contains("Pravin Kshirsagar")
                .contains("1dwcikddCS9bXdnEJBEF5O8oi1Uly01PJ")
                .contains("ownerPhotoFallback");

        mockMvc.perform(get("/about-owner"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/about#owner"));
    }
}
