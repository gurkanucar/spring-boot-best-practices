package com.gucardev.requestretryingjobrunr.integration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/** One RestClient per external API: own base URL, own timeouts. */
@Configuration
public class IntegrationClientsConfig {

    @Bean
    RestClient paymentRestClient(RestClient.Builder builder, IntegrationsProperties properties) {
        return RestClients.create(builder, "payment", properties.payment());
    }

    @Bean
    RestClient shippingRestClient(RestClient.Builder builder, IntegrationsProperties properties) {
        return RestClients.create(builder, "shipping", properties.shipping());
    }

    @Bean
    RestClient smsRestClient(RestClient.Builder builder, IntegrationsProperties properties) {
        return RestClients.create(builder, "sms", properties.sms());
    }
}
