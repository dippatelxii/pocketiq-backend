package com.pocketiq.service;

import com.pocketiq.entity.User;
import com.pocketiq.enums.AuthProvider;
import com.pocketiq.repository.UserRepository;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Lets the HTTP Basic login in SecurityConfig accept registered PocketIQ users. */
@Service
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public DatabaseUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {

        // Google accounts have no password, so they cannot sign in this way
        User user = userRepository.findByEmailIgnoreCase(email.trim())
                .filter(found -> found.getProvider() == AuthProvider.LOCAL)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid email or password"));

        return org.springframework.security.core.userdetails.User
                .withUsername(user.getEmail())
                .password(user.getPassword())
                .roles(user.getRole().name())
                .build();
    }
}
