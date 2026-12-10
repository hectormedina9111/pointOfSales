package com.medinasystems.pos.shared;

/** Too many requests are pending or in progress; the caller should try again later. Rendered as HTTP 429. */
public class TooManyRequestsException extends RuntimeException {

    private final String code;

    public TooManyRequestsException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
