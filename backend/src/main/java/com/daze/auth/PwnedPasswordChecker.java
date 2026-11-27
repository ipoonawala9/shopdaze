package com.daze.auth;

/** Answers whether a password appears in known breach corpora. */
@FunctionalInterface
public interface PwnedPasswordChecker {
    boolean isPwned(String rawPassword);
}
