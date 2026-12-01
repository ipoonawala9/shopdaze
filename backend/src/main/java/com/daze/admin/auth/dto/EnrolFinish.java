package com.daze.admin.auth.dto;

import java.util.List;

/** The 10 one-time recovery codes, shown once. */
public record EnrolFinish(List<String> recoveryCodes) {}
