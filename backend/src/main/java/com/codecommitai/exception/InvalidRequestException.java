package com.codecommitai.exception;

/** Raised by request validation, before invoking application services. */
public class InvalidRequestException extends IllegalArgumentException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
