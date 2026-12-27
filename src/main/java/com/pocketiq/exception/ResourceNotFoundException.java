package com.pocketiq.exception;

/** Also used when a record belongs to another student, so its existence is not revealed. */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
