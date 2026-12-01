package com.daze.admin.auth.dto;

/** What the sign-in screen asks for next. */
public record LoginStep(String next) {

    public static final LoginStep VERIFY = new LoginStep("VERIFY");
}
