package com.daze.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.json.JsonMapper;

/** A browser-like client: one client IP, carries the session cookie between calls, sends CSRF. */
public final class TestClient {

    public static final String PROXY_SECRET = "test-proxy-secret-0123456789abcdef0123456789";

    private final MockMvc mvc;
    private final JsonMapper json;
    private final String ip;
    private Cookie session;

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

    public ResultActions delete(String path, Object body) throws Exception {
        return perform(withJson(MockMvcRequestBuilders.delete(path), body));
    }

    public String sessionValue() {
        return session == null ? null : session.getValue();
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
        b.header("X-Daze-Proxy-Secret", PROXY_SECRET).header("X-Daze-Client-IP", ip).with(csrf());
        if (session != null) {
            b.cookie(session);
        }
        ResultActions result = mvc.perform(b);
        Cookie returned = result.andReturn().getResponse().getCookie("DAZE_SESSION");
        if (returned != null) {
            session = returned.getMaxAge() == 0 || returned.getValue().isEmpty() ? null : returned;
        }
        return result;
    }

}
