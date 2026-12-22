package com.pocketiq.dto;

public class AuthResponse {
    private final Long userId;
    private final String firstName;
    private final String lastName;
    private final String email;
    private final String message;
    private final String accessToken;

    public AuthResponse(Long userId, String firstName, String lastName, String email, String message, String accessToken) {
        this.userId = userId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.message = message;
        this.accessToken = accessToken;
    }
    public Long getUserId() { return userId; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getEmail() { return email; }
    public String getMessage() { return message; }
    public String getAccessToken() { return accessToken; }
}
