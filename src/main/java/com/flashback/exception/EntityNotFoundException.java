package com.flashback.exception;

public final class EntityNotFoundException extends DataAccessException {
    public EntityNotFoundException(String message) {
        super(message);
    }
}