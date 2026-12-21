package com.pocketiq.dto;

import java.time.Instant;
import java.util.Map;

/** fieldErrors maps a request field to its message, and is empty when no single field is at fault. */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> fieldErrors
) {
}
