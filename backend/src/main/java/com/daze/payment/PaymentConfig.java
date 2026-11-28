package com.daze.payment;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
class PaymentConfig {

    @Bean
    RazorpayClient razorpayClient(RestClient.Builder builder, RazorpayProperties keys) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        return new HttpRazorpayClient(builder.clone().requestFactory(factory), keys);
    }
}
