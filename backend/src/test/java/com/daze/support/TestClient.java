package com.daze.support;


import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.json.JsonMapper;

/**
 * A browser-like client: one client IP, carries the session cookie between calls, and does CSRF the
 * real way (fetches the XSRF-TOKEN cookie from /api/csrf and echoes it in X-XSRF-TOKEN). Spring
 * Security's csrf() test helper isn't used: it swaps the token store inside the shared filter chain,
 * which leaks into later tests.
 */
public final class TestClient {

    public static final String PROXY_SECRET = "test-proxy-secret-0123456789abcdef0123456789";

    private final MockMvc mvc;
    private final JsonMapper json;
    private final String ip;
    private Cookie session;
    private Cookie xsrf;
    /** Other cookies the server set (e.g. the admin device cookie), sent back on matching paths. */
    private final java.util.Map<String, Cookie> others = new java.util.LinkedHashMap<>();

    public TestClient(MockMvc mvc, JsonMapper json, String ip) {
        this.mvc = mvc;
        this.json = json;
        this.ip = ip;
    }

    public ResultActions get(String path) throws Exception {
        return perform(MockMvcRequestBuilders.get(path));
    }

    public ResultActions post(String path, Object body) throws Exception {
        return perform(withJson(MockMvcRequestBuilders.post(path), body));
    }

    public ResultActions put(String path, Object body) throws Exception {
        return perform(withJson(MockMvcRequestBuilders.put(path), body));
    }

    public ResultActions patch(String path, Object body) throws Exception {
        return perform(withJson(MockMvcRequestBuilders.patch(path), body));
    }

    public ResultActions delete(String path, Object body) throws Exception {
        return perform(withJson(MockMvcRequestBuilders.delete(path), body));
    }

    public String sessionValue() {
        return session == null ? null : session.getValue();
    }

    /** The value of another cookie the server set on this client, or null. */
    public String cookie(String name) {
        Cookie c = others.get(name);
        return c == null ? null : c.getValue();
    }

    /** Sets a cookie as if the browser (e.g. the storefront's JavaScript) had stored it. */
    public TestClient setCookie(String name, String value) {
        Cookie c = new Cookie(name, value);
        c.setPath("/");
        others.put(name, c);
        return this;
    }

    public String ip() {
        return ip;
    }

    private MockHttpServletRequestBuilder withJson(MockHttpServletRequestBuilder b, Object body) {
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return b;
    }

    private ResultActions perform(MockHttpServletRequestBuilder b) throws Exception {
        boolean unsafe = !java.util.Set.of("GET", "HEAD", "OPTIONS").contains(b.buildRequest(new org.springframework.mock.web.MockServletContext()).getMethod());
        if (unsafe && xsrf == null) {
            send(MockMvcRequestBuilders.get("/api/csrf"));
        }
        if (unsafe && xsrf != null) {
            b.header("X-XSRF-TOKEN", xsrf.getValue());
        }
        return send(b);
    }

    private ResultActions send(MockHttpServletRequestBuilder b) throws Exception {
        b.header("X-Daze-Proxy-Secret", PROXY_SECRET).header("X-Daze-Client-IP", ip);
        java.util.List<Cookie> cookies = new java.util.ArrayList<>();
        if (session != null) cookies.add(session);
        if (xsrf != null) cookies.add(xsrf);
        String uri = b.buildRequest(new org.springframework.mock.web.MockServletContext()).getRequestURI();
        for (Cookie c : others.values()) {
            if (c.getPath() == null || uri.startsWith(c.getPath())) cookies.add(c);
        }
        if (!cookies.isEmpty()) b.cookie(cookies.toArray(Cookie[]::new));
        ResultActions result = mvc.perform(b);
        var response = result.andReturn().getResponse();
        Cookie returned = response.getCookie("DAZE_SESSION");
        if (returned != null) {
            session = returned.getMaxAge() == 0 || returned.getValue().isEmpty() ? null : returned;
        }
        for (Cookie c : response.getCookies()) {
            if (c.getName().equals("DAZE_SESSION") || c.getName().equals("XSRF-TOKEN")) continue;
            if (c.getMaxAge() == 0 || c.getValue().isEmpty()) others.remove(c.getName());
            else others.put(c.getName(), c);
        }
        Cookie token = response.getCookie("XSRF-TOKEN");
        if (token != null) {
            xsrf = token.getMaxAge() == 0 || token.getValue().isEmpty() ? null : token;
        }
        return result;
    }

}
