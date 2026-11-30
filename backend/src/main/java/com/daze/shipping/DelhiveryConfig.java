package com.daze.shipping;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@Configuration
class DelhiveryConfig {

    @Bean
    DelhiveryClient delhiveryClient(RestClient.Builder builder, DelhiveryProperties props, JsonMapper json) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        return new HttpDelhiveryClient(builder.clone().requestFactory(factory), props, json);
    }
}
