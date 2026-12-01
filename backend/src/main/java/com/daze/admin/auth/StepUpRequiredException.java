package com.daze.admin.auth;

import com.daze.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** 403 with {@code code = STEP_UP_REQUIRED}: the console asks for the password or a code, then retries. */
public class StepUpRequiredException extends ApiException {

    public StepUpRequiredException() {
        super(HttpStatus.FORBIDDEN, "confirm it's you to continue", Map.of("code", "STEP_UP_REQUIRED"));
    }
}
