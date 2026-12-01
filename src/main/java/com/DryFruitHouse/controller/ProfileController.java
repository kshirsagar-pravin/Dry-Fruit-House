package com.DryFruitHouse.controller;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.DryFruitHouse.dto.ProfileForm;
import com.DryFruitHouse.entity.User;
import com.DryFruitHouse.security.CustomUserDetails;
import com.DryFruitHouse.service.ProfileService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Controller
@RequestMapping("/profile")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;
    private final SecurityContextRepository securityContextRepository;

    @GetMapping
    public String viewProfile(Authentication authentication, Model model) {
        User currentUser = profileService.getCurrentUser(authentication);

        ProfileForm form = new ProfileForm();
        form.setName(currentUser.getName());
        form.setPhone(currentUser.getPhone());

        model.addAttribute("user", currentUser);
        model.addAttribute("profileForm", form);
        return "user/profile";
    }

    @PostMapping
    public String updateProfile(
            Authentication authentication,
            @Valid @ModelAttribute("profileForm") ProfileForm profileForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes,
            HttpServletRequest request,
            HttpServletResponse response) {

        if (bindingResult.hasErrors()) {
            model.addAttribute("user", profileService.getCurrentUser(authentication));
            return "user/profile";
        }

        try {
            User updatedUser = profileService.updateProfile(authentication, profileForm);
            refreshSessionPrincipalIfCustom(authentication, updatedUser, request, response);
            redirectAttributes.addFlashAttribute("successMessage", "Profile updated successfully.");
            return "redirect:/profile";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("user", profileService.getCurrentUser(authentication));
            return "user/profile";
        }
    }

    private void refreshSessionPrincipalIfCustom(
            Authentication authentication,
            User updatedUser,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails) {
            CustomUserDetails refreshed = new CustomUserDetails(updatedUser);
            UsernamePasswordAuthenticationToken newAuth = new UsernamePasswordAuthenticationToken(
                    refreshed,
                    null,
                    refreshed.getAuthorities()
            );
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(newAuth);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);
        }
    }
}
