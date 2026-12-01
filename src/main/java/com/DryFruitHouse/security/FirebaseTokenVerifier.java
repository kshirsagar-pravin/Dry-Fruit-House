package com.DryFruitHouse.security;

import org.springframework.stereotype.Service;

import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;

@Service
public class FirebaseTokenVerifier {

    public boolean isConfigured() {
        return !FirebaseApp.getApps().isEmpty();
    }

    public VerifiedFirebaseUser verifyIdToken(String idToken) throws FirebaseAuthException {
        FirebaseToken decodedToken = FirebaseAuth.getInstance().verifyIdToken(idToken);
        return new VerifiedFirebaseUser(
                decodedToken.getUid(),
                decodedToken.getEmail(),
                decodedToken.getName(),
                decodedToken.isEmailVerified()
        );
    }
}
