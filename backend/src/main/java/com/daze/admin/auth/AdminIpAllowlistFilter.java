package com.daze.admin.auth;

import com.daze.admin.AdminProperties;
import com.daze.security.ClientIpResolver;
import com.daze.security.ProblemWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * {@code ADMIN_IP_ALLOWLIST}: comma-separated IPs or CIDRs (v4 or v6). When set, an admin request from any other client
 * IP gets the ordinary 404, so the console doesn't reveal itself. Off when blank. Entries are parsed as literals only
 * (never resolved through DNS); an unparseable entry stops startup rather than silently opening the console.
 */
public class AdminIpAllowlistFilter extends OncePerRequestFilter {

    private record Range(byte[] network, int prefix) {

        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int full = prefix / 8;
            for (int i = 0; i < full; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            int rest = prefix % 8;
            if (rest == 0) {
                return true;
            }
            int mask = (0xff << (8 - rest)) & 0xff;
            return (address[full] & mask) == (network[full] & mask);
        }
    }

    private final List<Range> ranges;
    private final ClientIpResolver ips;
    private final ProblemWriter problems;

    public AdminIpAllowlistFilter(AdminProperties props, ClientIpResolver ips, ProblemWriter problems) {
        this.ranges = parse(props.ipAllowlist());
        this.ips = ips;
        this.problems = problems;
    }

    /** Decoded-path match, the same as the authorization rules: {@code /api/%61dmin} is checked too. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return ranges.isEmpty() || !AdminPaths.isAdmin(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!allowed(ips.resolve(request))) {
            problems.write(response, HttpStatus.NOT_FOUND, "not found");
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean allowed(String ip) {
        byte[] address = literal(ip);
        if (address == null) {
            return false;
        }
        for (Range r : ranges) {
            if (r.contains(address)) {
                return true;
            }
        }
        return false;
    }

    private static List<Range> parse(String allowlist) {
        List<Range> out = new ArrayList<>();
        if (allowlist == null || allowlist.isBlank()) {
            return out;
        }
        for (String raw : allowlist.split(",")) {
            String entry = raw.strip();
            if (entry.isEmpty()) {
                continue;
            }
            int slash = entry.indexOf('/');
            byte[] network = literal(slash < 0 ? entry : entry.substring(0, slash));
            if (network == null) {
                throw invalid();
            }
            int prefix = network.length * 8;
            if (slash >= 0) {
                try {
                    prefix = Integer.parseInt(entry.substring(slash + 1));
                } catch (NumberFormatException e) {
                    throw invalid();
                }
                if (prefix < 0 || prefix > network.length * 8) {
                    throw invalid();
                }
            }
            out.add(new Range(network, prefix));
        }
        return List.copyOf(out);
    }

    /** The address bytes of an IP literal (IPv4-mapped IPv6 comes back as IPv4), or null. Never touches DNS. */
    private static byte[] literal(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(text.strip()).getAddress();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static IllegalStateException invalid() {
        // the entry itself isn't echoed: config values stay out of logs
        return new IllegalStateException("ADMIN_IP_ALLOWLIST must be comma-separated IPs or CIDRs");
    }
}
