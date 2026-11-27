package com.daze.email;

public record EmailMessage(String to, String subject, String html, String text) {}
