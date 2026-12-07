package com.promptbench.service;

public class BadRequestException extends RuntimeException {
    public BadRequestException(String m) { super(m); }
}
