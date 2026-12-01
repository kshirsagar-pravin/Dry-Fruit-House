package com.DryFruitHouse.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

@Configuration
@Getter
@Slf4j
public class RazorpayConfig {

    @Value("${razorpay.key.id:}")
    private String keyId;

    @Value("${razorpay.key.secret:}")
    private String keySecret;

    @Value("${razorpay.webhook.secret:}")
    private String webhookSecret;

    @PostConstruct
    public void logStartupStatus() {
        if (isTestModeConfigured()) {
            log.info("Razorpay Test Mode credentials detected.");
        } else if (isLiveKeyConfigured()) {
            log.warn("Razorpay Live Mode key detected; blocked by Phase 8 Test-Mode-only policy.");
        } else {
            log.warn("Razorpay credentials are not configured (placeholders active). Payment initiation will remain disabled until Test Mode credentials are provided.");
        }
    }

    public boolean isLiveKeyConfigured() {
        return keyId != null && keyId.trim().startsWith("rzp_live_");
    }

    public boolean isTestModeConfigured() {
        if (isPlaceholderOrBlank(keyId) || isPlaceholderOrBlank(keySecret)) {
            return false;
        }
        return !isLiveKeyConfigured();
    }

    public boolean isWebhookConfigured() {
        return !isPlaceholderOrBlank(webhookSecret);
    }

    private boolean isPlaceholderOrBlank(String value) {
        if (value == null) {
            return true;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return true;
        }
        String lower = trimmed.toLowerCase();
        return lower.equals("your_test_key_id")
                || lower.equals("your_test_key_secret")
                || lower.equals("your_webhook_secret")
                || lower.equals("rzp_test_your_key")
                || lower.equals("your_secret_key");
    }
}
