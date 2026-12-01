package com.DryFruitHouse.controller;

import java.net.URI;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;

import com.DryFruitHouse.dto.FirebaseLoginRequest;
import com.DryFruitHouse.enums.UserRole;
import com.DryFruitHouse.security.CustomUserDetails;
import com.DryFruitHouse.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SecurityContextRepository securityContextRepository;
    private final RequestCache requestCache = new HttpSessionRequestCache();

    @Value("${firebase.web.api-key:}")
    private String firebaseApiKey;

    @Value("${firebase.web.auth-domain:}")
    private String firebaseAuthDomain;

    @Value("${firebase.web.project-id:}")
    private String firebaseProjectId;

    @Value("${firebase.web.app-id:}")
    private String firebaseAppId;

    @GetMapping("/login")
    public String loginPage(Authentication authentication, Model model) {
        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return "redirect:/";
        }

        String apiKey = cleanConfigValue(firebaseApiKey);
        String authDomain = cleanConfigValue(firebaseAuthDomain);
        String projectId = cleanConfigValue(firebaseProjectId);
        String appId = cleanConfigValue(firebaseAppId);

        boolean webConfigured = isConfiguredValue(apiKey)
                && isConfiguredValue(authDomain)
                && isConfiguredValue(projectId)
                && isConfiguredValue(appId);

        model.addAttribute("firebaseWebConfigured", webConfigured);
        model.addAttribute("firebaseServerConfigured", authService.isFirebaseServerConfigured());
        model.addAttribute("firebaseApiKey", apiKey);
        model.addAttribute("firebaseAuthDomain", authDomain);
        model.addAttribute("firebaseProjectId", projectId);
        model.addAttribute("firebaseAppId", appId);
        return "auth/login";
    }

    @GetMapping("/register")
    public String registerRedirect() {
        return "redirect:/login";
    }

    @PostMapping("/auth/firebase-login")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> firebaseLogin(
            @Valid @RequestBody FirebaseLoginRequest loginRequest,
            BindingResult bindingResult,
            HttpServletRequest request,
            HttpServletResponse response) {

        if (bindingResult.hasErrors()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Firebase ID token is required."));
        }

        try {
            CustomUserDetails userDetails = authService.authenticateWithFirebase(loginRequest.getIdToken());
            String redirectUrl = resolvePostLoginRedirectUrl(request, response, userDetails.getUserRole());

            request.getSession(true);
            request.changeSessionId();

            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    userDetails,
                    null,
                    userDetails.getAuthorities()
            );

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);

            return ResponseEntity.ok(Map.of(
                    "message", "Login successful",
                    "redirectUrl", redirectUrl,
                    "role", userDetails.getUserRole().name(),
                    "name", userDetails.getDisplayName() != null ? userDetails.getDisplayName() : ""
            ));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", ex.getMessage()));
        } catch (BadCredentialsException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", ex.getMessage()));
        } catch (DisabledException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("message", ex.getMessage()));
        }
    }

    private String resolvePostLoginRedirectUrl(
            HttpServletRequest request,
            HttpServletResponse response,
            UserRole userRole) {
        SavedRequest savedRequest = requestCache.getRequest(request, response);
        if (savedRequest == null || savedRequest.getRedirectUrl() == null) {
            return "/";
        }
        requestCache.removeRequest(request, response);

        try {
            URI uri = URI.create(savedRequest.getRedirectUrl());
            String path = uri.getRawPath();
            if (path == null || !path.startsWith("/") || path.startsWith("//")) {
                return "/";
            }
            if (path.startsWith("/login")
                    || path.startsWith("/register")
                    || path.startsWith("/logout")
                    || path.startsWith("/auth/")
                    || path.startsWith("/error")) {
                return "/";
            }
            if (userRole == UserRole.CUSTOMER && path.startsWith("/admin")) {
                return "/";
            }
            if (userRole == UserRole.ADMIN
                    && (path.startsWith("/cart")
                    || path.startsWith("/checkout")
                    || path.startsWith("/orders")
                    || path.startsWith("/addresses")
                    || path.startsWith("/payments"))) {
                return "/admin/dashboard";
            }
            String query = uri.getRawQuery();
            if ("continue".equals(query)) {
                query = null;
            }
            return (query != null && !query.isBlank()) ? path + "?" + query : path;
        } catch (IllegalArgumentException ex) {
            return "/";
        }
    }

    private String cleanConfigValue(String value) {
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

    private boolean isConfiguredValue(String value) {
        return value != null && !value.isBlank() && !value.toLowerCase().startsWith("your_");
    }
}
