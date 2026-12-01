package com.DryFruitHouse.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class InfoPageController {

    @Value("${store.contact.email:[ADD BUSINESS EMAIL]}")
    private String contactEmail;

    @Value("${store.contact.phone:[ADD BUSINESS PHONE]}")
    private String contactPhone;

    @Value("${store.contact.address:[ADD BUSINESS ADDRESS]}")
    private String contactAddress;

    @Value("${store.contact.support-hours:[ADD SUPPORT HOURS]}")
    private String contactSupportHours;

    @Value("${store.owner.name:Pravin Kshirsagar}")
    private String ownerName;

    @Value("${store.owner.image-url:https://drive.google.com/thumbnail?id=1dwcikddCS9bXdnEJBEF5O8oi1Uly01PJ&sz=w1000}")
    private String ownerImageUrl;

    @Value("${store.owner.fallback-image-url:https://drive.google.com/uc?export=view&id=1dwcikddCS9bXdnEJBEF5O8oi1Uly01PJ}")
    private String ownerFallbackImageUrl;

    @GetMapping("/return-policy")
    public String returnPolicy() {
        return "info/return-policy";
    }

    @GetMapping("/exchange-policy")
    public String exchangePolicy() {
        return "info/exchange-policy";
    }

    @GetMapping("/cancellation-policy")
    public String cancellationPolicy() {
        return "info/cancellation-policy";
    }

    @GetMapping("/contact")
    public String contactUs(Model model) {
        model.addAttribute("contactEmail", contactEmail);
        model.addAttribute("contactPhone", contactPhone);
        model.addAttribute("contactAddress", contactAddress);
        model.addAttribute("contactSupportHours", contactSupportHours);
        return "info/contact";
    }

    @GetMapping("/about")
    public String aboutUs(Model model) {
        model.addAttribute("ownerName", ownerName);
        model.addAttribute("ownerImageUrl", ownerImageUrl);
        model.addAttribute("ownerFallbackImageUrl", ownerFallbackImageUrl);
        return "info/about";
    }

    @GetMapping("/about-owner")
    public String aboutOwnerRedirect() {
        return "redirect:/about#owner";
    }
}
