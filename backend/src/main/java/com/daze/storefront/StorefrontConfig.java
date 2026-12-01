package com.daze.storefront;

import com.daze.config.DazeProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
class StorefrontConfig {

    @Bean
    StorefrontRevalidator storefrontRevalidator(RestClient.Builder builder, DazeProperties props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(2000);
        RestClient client = builder.clone().baseUrl(props.frontendUrl()).requestFactory(factory).build();
        return new HttpStorefrontRevalidator(client, props.proxy().secret());
    }
}
