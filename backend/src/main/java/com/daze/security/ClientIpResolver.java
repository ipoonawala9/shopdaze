package com.daze.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Resolves the real client IP, trusting the forwarded header only from the verified proxy. */
@Component
public class ClientIpResolver {

    public static final String HEADER = "X-Daze-Client-IP";
    private static final Pattern IP = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    public String resolve(HttpServletRequest request) {
        if (Boolean.TRUE.equals(request.getAttribute(ProxySecretFilter.VERIFIED_ATTRIBUTE))) {
            String forwarded = request.getHeader(HEADER);
            if (forwarded != null && IP.matcher(forwarded.trim()).matches()) {
                return forwarded.trim();
            }
        }
        return request.getRemoteAddr();
    }
}
