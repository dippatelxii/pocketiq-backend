package com.pocketiq.parser.security;

import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.regex.Pattern;

@Component
public class SensitiveDataSanitizer {

    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}&&[^\\r\\n\\t]]");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern CARD_NUMBER = Pattern.compile("\\b(?:\\d[ -]?){12,18}\\d\\b");
    private static final Pattern SIN_PATTERN = Pattern.compile("\\b\\d{3}[\\s-]\\d{3}[\\s-]\\d{3}\\b");
    private static final Pattern TRANSIT_ACCOUNT = Pattern.compile("\\b\\d{5}-\\d{3}-\\d{6,12}\\b|\\b\\d{3}-\\d{5}-\\d{6,12}\\b");
    private static final Pattern LONG_ACCOUNT_DIGITS = Pattern.compile("(^|\\s)\\d{10,12}(?=\\s|$)");

    public String sanitizeDescription(String raw, int maxLength) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = CONTROL_CHARS.matcher(raw).replaceAll("");
        cleaned = MULTI_SPACE.matcher(cleaned).replaceAll(" ").trim();
        cleaned = CARD_NUMBER.matcher(cleaned).replaceAll("****");
        cleaned = SIN_PATTERN.matcher(cleaned).replaceAll("***-***-***");
        cleaned = TRANSIT_ACCOUNT.matcher(cleaned).replaceAll("****");
        cleaned = LONG_ACCOUNT_DIGITS.matcher(cleaned).replaceAll("$1****");
        return cleaned.length() > maxLength ? cleaned.substring(0, maxLength) : cleaned;
    }

    public void wipe(byte[] data) {
        if (data != null) {
            Arrays.fill(data, (byte) 0);
        }
    }
}