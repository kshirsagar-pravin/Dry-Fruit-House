package com.DryFruitHouse.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class FirebaseLoginRequest {

    @NotBlank(message = "Firebase ID token is required")
    private String idToken;
}
