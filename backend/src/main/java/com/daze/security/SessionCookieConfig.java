package com.daze.security;

import com.daze.config.DazeProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

/** The session cookie: first-party, HttpOnly, SameSite=Lax, Secure in production. */
@Configuration
class SessionCookieConfig {

    static final String COOKIE_NAME = "DAZE_SESSION";

    @Bean
    CookieSerializer cookieSerializer(DazeProperties props) {
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName(COOKIE_NAME);
        serializer.setCookiePath("/");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setSameSite("Lax");
        serializer.setUseSecureCookie(props.cookies().secure());
        return serializer;
    }
}
