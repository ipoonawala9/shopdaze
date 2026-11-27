package com.daze.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/** Per-IP rate limits for sensitive routes. Per-account limits live in the services. */
public class RateLimitFilter extends OncePerRequestFilter {

    private record CompiledRule(RateLimitRule rule, PathPattern pattern) {}

    private final List<CompiledRule> rules;
    private final RateLimiter limiter;
    private final ClientIpResolver ipResolver;
    private final ProblemWriter problems;

    public RateLimitFilter(List<RateLimitRule> rules, RateLimiter limiter, ClientIpResolver ipResolver,
            ProblemWriter problems) {
        this.rules = rules.stream()
                .map(r -> new CompiledRule(r, PathPatternParser.defaultInstance.parse(r.pathPattern())))
                .toList();
        this.limiter = limiter;
        this.ipResolver = ipResolver;
        this.problems = problems;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        PathContainer path = PathContainer.parsePath(request.getRequestURI());
        for (CompiledRule c : rules) {
            if (c.rule().method().matches(request.getMethod()) && c.pattern().matches(path)) {
                RateLimiter.Result result = limiter.consume(ipResolver.resolve(request), c.rule().policy());
                if (!result.allowed()) {
                    response.setHeader("Retry-After", Long.toString(result.retryAfterSeconds()));
                    problems.write(response, HttpStatus.TOO_MANY_REQUESTS, "too many attempts — please wait and try again");
                    return;
                }
            }
        }
        chain.doFilter(request, response);
    }
}
