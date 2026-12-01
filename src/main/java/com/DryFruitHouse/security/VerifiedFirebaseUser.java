package com.DryFruitHouse.security;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class VerifiedFirebaseUser {

    private final String uid;
    private final String email;
    private final String name;
    private final boolean emailVerified;
}
