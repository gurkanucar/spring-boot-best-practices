package com.gucardev.requestretryingjobrunr.integration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** One block per external API: where it is, how long to wait, how often to retry. */
@ConfigurationProperties("integrations")
public record IntegrationsProperties(Api payment, Api shipping, Api sms) {

    public record Api(String baseUrl, Duration connectTimeout, Duration readTimeout, int retries) {}
}
