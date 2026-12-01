package com.daze.admin.auth.dto;

/** What an emailed admin link is for: {@code INVITE} (new admin) or {@code ENROL} (set up 2-step verification again). */
public record TokenInfo(String type, String email) {}
