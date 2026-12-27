package com.pocketiq.repository;

import com.pocketiq.entity.User;
import com.pocketiq.enums.AuthProvider;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByProviderAndProviderId(
            AuthProvider provider, String providerId);
}
