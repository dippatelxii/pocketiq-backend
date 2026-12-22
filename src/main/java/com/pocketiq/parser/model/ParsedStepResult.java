package com.pocketiq.parser.model;

public record ParsedStepResult<T>(
        String stepName,
        T value,
        boolean bypassed,
        String warningCode
) {
    public static <T> ParsedStepResult<T> success(String stepName, T value) {
        return new ParsedStepResult<>(stepName, value, false, null);
    }

    public static <T> ParsedStepResult<T> bypassed(String stepName, String warningCode) {
        return new ParsedStepResult<>(stepName, null, true, warningCode);
    }

    public boolean isPresent() {
        return !bypassed && value != null;
    }

    @Override
    public String toString() {
        return "ParsedStepResult[step=" + stepName
                + ", bypassed=" + bypassed
                + ", warning=" + warningCode + "]";
    }
}