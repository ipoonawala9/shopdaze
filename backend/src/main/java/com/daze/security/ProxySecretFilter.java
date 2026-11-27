package com.daze.security;

import com.daze.config.DazeProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Only the Next.js proxy knows the shared secret, so requests without it did not come through the
 * storefront and are refused. Health checks and provider webhooks are exempt (webhooks verify
 * their own signatures).
 */
public class ProxySecretFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Daze-Proxy-Secret";
    public static final String VERIFIED_ATTRIBUTE = "daze.proxyVerified";

    private final byte[] secret;
    private final ProblemWriter problems;

    public ProxySecretFilter(DazeProperties props, ProblemWriter problems) {
        this.secret = props.proxy().secret().getBytes(StandardCharsets.UTF_8);
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/api/health") || path.startsWith("/api/health/") || path.startsWith("/api/webhooks/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        if (provided == null || !MessageDigest.isEqual(secret, provided.getBytes(StandardCharsets.UTF_8))) {
            problems.write(response, HttpStatus.FORBIDDEN, "forbidden");
            return;
        }
        request.setAttribute(VERIFIED_ATTRIBUTE, Boolean.TRUE);
        chain.doFilter(request, response);
    }
}
