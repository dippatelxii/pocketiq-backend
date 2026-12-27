
package com.pocketiq.service;

import com.pocketiq.dto.AuthResponse;
import com.pocketiq.dto.RegisterRequest;
import com.pocketiq.entity.User;
import com.pocketiq.enums.AuthProvider;
import com.pocketiq.enums.Role;
import com.pocketiq.repository.UserRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import com.pocketiq.dto.LoginRequest;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public AuthResponse register(RegisterRequest request) {

        // 1. Check password confirmation
        if (!request.getPassword()
                .equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException(
                "Passwords do not match"
            );
        }

        // 2. Normalize email
        String email = request.getEmail()
                .trim()
                .toLowerCase();

        // 3. Check whether email already exists
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException(
                "Email is already registered"
            );
        }

        // 4. Create new user
        User user = new User();

        user.setFirstName(request.getFirstName().trim());
        user.setLastName(request.getLastName().trim());
        user.setEmail(email);

        // 5. Hash password using BCrypt
        user.setPassword(
            passwordEncoder.encode(request.getPassword())
        );

        // 6. Set default account details
        user.setRole(Role.STUDENT);
        user.setProvider(AuthProvider.LOCAL);

        // 7. Save user in database
        User savedUser = userRepository.save(user);

        // 8. Return response
        return new AuthResponse(
            savedUser.getId(),
            savedUser.getFirstName(),
            savedUser.getLastName(),
            savedUser.getEmail(),
            "Registration successful"
        );
    }
    

public AuthResponse login(LoginRequest request) {

    // 1. Normalize email
    String email = request.getEmail()
            .trim()
            .toLowerCase();

    // 2. Find user by email
    User user = userRepository.findByEmailIgnoreCase(email)
            .orElseThrow(() -> new IllegalArgumentException(
                "Invalid email or password"
            ));

    // 3. Check whether this is a local account
    if (user.getProvider() != AuthProvider.LOCAL) {
        throw new IllegalArgumentException(
            "Please sign in using Google"
        );
    }

    // 4. Verify entered password against stored BCrypt hash
    boolean passwordMatches = passwordEncoder.matches(
            request.getPassword(),
            user.getPassword()
    );

    if (!passwordMatches) {
        throw new IllegalArgumentException(
            "Invalid email or password"
        );
    }

    // 5. Return user information
    return new AuthResponse(
            user.getId(),
            user.getFirstName(),
            user.getLastName(),
            user.getEmail(),
            "Login successful"
    );
}

}
