package com.DryFruitHouse.config;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;

import jakarta.annotation.PostConstruct;

@Configuration
public class FirebaseConfig {

    private static final Logger log = LoggerFactory.getLogger(FirebaseConfig.class);

    @Value("${firebase.service-account-path:}")
    private String serviceAccountPath;

    @Value("${firebase.web.project-id:}")
    private String webProjectId;

    @PostConstruct
    public void initializeFirebase() {
        String cleanedPath = stripQuotes(serviceAccountPath);
        if (cleanedPath.isBlank()) {
            log.warn("Firebase Admin SDK is not initialized: FIREBASE_SERVICE_ACCOUNT_PATH is not set.");
            return;
        }

        if (!FirebaseApp.getApps().isEmpty()) {
            return;
        }

        Path credentialsPath = Path.of(cleanedPath);
        if (!Files.exists(credentialsPath) || !Files.isRegularFile(credentialsPath)) {
            throw new IllegalStateException(
                    "Firebase Service Account JSON file not found at path: " + credentialsPath);
        }

        try (InputStream serviceAccount = new FileInputStream(credentialsPath.toFile())) {
            GoogleCredentials credentials = GoogleCredentials.fromStream(serviceAccount);
            FirebaseOptions.Builder optionsBuilder = FirebaseOptions.builder()
                    .setCredentials(credentials);

            String cleanedProjectId = stripQuotes(webProjectId);
            if (!cleanedProjectId.isBlank() && !cleanedProjectId.startsWith("your_")) {
                optionsBuilder.setProjectId(cleanedProjectId);
            }

            FirebaseApp app = FirebaseApp.initializeApp(optionsBuilder.build());
            log.info("Firebase Admin SDK initialized successfully for project '{}'.",
                    app.getOptions().getProjectId());
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to initialize Firebase Admin SDK.", ex);
        }
    }

    private String stripQuotes(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 2
                && ((trimmed.startsWith("\"") && trimmed.endsWith("\""))
                || (trimmed.startsWith("'") && trimmed.endsWith("'")))) {
            return trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed;
    }
}
