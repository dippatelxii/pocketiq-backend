package com.pocketiq.service;

import com.pocketiq.entity.User;
import com.pocketiq.repository.UserRepository;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * The only place that decides whose data a request works on. It relies on the authenticated name
 * being the user's email, so it also works with a JWT whose subject is the email.
 */
@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public User getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            throw new AuthenticationCredentialsNotFoundException("Not authenticated");
        }

        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("User no longer exists"));
    }

    public Long getCurrentUserId() {
        return getCurrentUser().getId();
    }
}
