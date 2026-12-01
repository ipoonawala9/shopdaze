package com.daze.admin.auth.dto;

/** The new authenticator secret (Base32, for typing in) and the same as an {@code otpauth://} URI for the QR code. */
public record EnrolStart(String secret, String otpauthUri) {}
