package com.daze.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
class AuthConfig {

    @Bean
    PwnedPasswordChecker pwnedPasswordChecker(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(2000);
        return new HttpPwnedPasswordChecker(builder.clone().requestFactory(factory));
    }
}
