package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.admin.AdminProperties;
import com.daze.security.ClientIpResolver;
import com.daze.security.ProblemWriter;
import com.daze.security.ProxySecretFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class AdminIpAllowlistFilterTest {

    private static final String KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";

    private static AdminIpAllowlistFilter filter(String allowlist) {
        return new AdminIpAllowlistFilter(new AdminProperties("test-admin-path-0123456789", KEY, allowlist, ""),
                new ClientIpResolver(), new ProblemWriter(JsonMapper.builder().build()));
    }

    /** The response status for a proxied request whose client IP is {@code ip}; 200 means it went through. */
    private static int statusFor(AdminIpAllowlistFilter f, String ip) throws Exception {
        return statusFor(f, ip, "/api/admin/me");
    }

    private static int statusFor(AdminIpAllowlistFilter f, String ip, String uri) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", uri);
        req.setAttribute(ProxySecretFilter.VERIFIED_ATTRIBUTE, Boolean.TRUE);
        req.addHeader(ClientIpResolver.HEADER, ip);
        req.setRemoteAddr("10.255.255.1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        f.doFilter(req, res, chain);
        return chain.getRequest() == null ? res.getStatus() : 200;
    }

    @Test
    void blankAllowsAll() throws Exception {
        AdminIpAllowlistFilter f = filter("");
        assertThat(statusFor(f, "203.0.113.7")).isEqualTo(200);
        assertThat(statusFor(f, "2001:db8::1")).isEqualTo(200);
    }

    @Test
    void ipv4Cidr() throws Exception {
        AdminIpAllowlistFilter f = filter("198.51.100.0/24");
        assertThat(statusFor(f, "198.51.100.0")).isEqualTo(200);
        assertThat(statusFor(f, "198.51.100.255")).isEqualTo(200);
        assertThat(statusFor(f, "198.51.101.1")).isEqualTo(404);
    }

    @Test
    void ipv6Cidr() throws Exception {
        AdminIpAllowlistFilter f = filter("2001:db8:abcd::/48");
        assertThat(statusFor(f, "2001:db8:abcd:12::1")).isEqualTo(200);
        assertThat(statusFor(f, "2001:db8:abce::1")).isEqualTo(404);
        assertThat(statusFor(f, "198.51.100.1")).isEqualTo(404);
    }

    @Test
    void singleIp() throws Exception {
        AdminIpAllowlistFilter f = filter(" 203.0.113.7 , 2001:db8::1 ");
        assertThat(statusFor(f, "203.0.113.7")).isEqualTo(200);
        assertThat(statusFor(f, "2001:0db8:0000::0001")).isEqualTo(200);
        assertThat(statusFor(f, "203.0.113.8")).isEqualTo(404);
    }

    @Test
    void outsideIs404() throws Exception {
        AdminIpAllowlistFilter f = filter("203.0.113.0/28");
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/admin/me");
        req.setRemoteAddr("192.0.2.50");
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, new MockFilterChain());
        assertThat(res.getStatus()).isEqualTo(404);
        assertThat(res.getContentAsString()).contains("\"detail\":\"not found\"");
        // garbage where an IP should be never matches
        assertThat(statusFor(f, "::::")).isEqualTo(404);
    }

    @Test
    void encodedAdminPathsAreCheckedAndOtherPathsAreNot() throws Exception {
        AdminIpAllowlistFilter f = filter("203.0.113.0/28");
        assertThat(statusFor(f, "192.0.2.50", "/api/%61dmin/me")).isEqualTo(404);
        assertThat(statusFor(f, "192.0.2.50", "/api/admin")).isEqualTo(404);
        assertThat(statusFor(f, "192.0.2.50", "/api/products")).isEqualTo(200);
        assertThat(statusFor(f, "192.0.2.50", "/api/administrators")).isEqualTo(200);
    }

    @Test
    void invalidEntryFailsStartup() {
        assertThatThrownBy(() -> filter("example.com")).hasMessageContaining("ADMIN_IP_ALLOWLIST");
        assertThatThrownBy(() -> filter("10.0.0.0/33")).hasMessageContaining("ADMIN_IP_ALLOWLIST");
    }
}
