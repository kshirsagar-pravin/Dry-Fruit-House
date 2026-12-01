package com.DryFruitHouse.service;

import org.springframework.security.core.Authentication;

import com.DryFruitHouse.dto.ProfileForm;
import com.DryFruitHouse.entity.User;

public interface ProfileService {

    User getCurrentUser(Authentication authentication);

    User updateProfile(Authentication authentication, ProfileForm form);
}
