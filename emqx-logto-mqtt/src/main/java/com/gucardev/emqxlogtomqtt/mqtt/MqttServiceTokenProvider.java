package com.gucardev.emqxlogtomqtt.mqtt;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * The application's own identity towards MQTT: a Logto machine-to-machine token for the MQTT API
 * resource (client credentials), cached until shortly before it expires. Plain {@code RestClient}
 * instead of Spring's OAuth2 client: Logto needs the {@code resource} parameter, which Spring's
 * client-credentials request does not send.
 */
@Component
public class MqttServiceTokenProvider implements MqttTokenSource {

    private static final long MARGIN_SECONDS = 30;

    private final RestClient restClient;
    private final MqttProperties properties;
    private final String tokenUri;
    private final Clock clock;
    private String token;
    private Instant refreshAt = Instant.MIN;

    @Autowired
    public MqttServiceTokenProvider(RestClient.Builder builder, MqttProperties properties,
                                    @Value("${app.logto.token-uri}") String tokenUri) {
        this(builder, properties, tokenUri, Clock.systemUTC());
    }

    MqttServiceTokenProvider(RestClient.Builder builder, MqttProperties properties, String tokenUri, Clock clock) {
        this.restClient = builder.build();
        this.properties = properties;
        this.tokenUri = tokenUri;
        this.clock = clock;
    }

    @Override
    public synchronized String token() {
        if (token == null || !clock.instant().isBefore(refreshAt)) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("resource", properties.resource());
            form.add("scope", "mqtt:telemetry:read mqtt:commands:write");
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restClient.post().uri(tokenUri)
                    .headers(h -> h.setBasicAuth(properties.serviceClientId(), properties.serviceClientSecret()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(Map.class);
            token = (String) response.get("access_token");
            long expiresIn = ((Number) response.get("expires_in")).longValue();
            refreshAt = clock.instant().plusSeconds(expiresIn - MARGIN_SECONDS);
        }
        return token;
    }

    @Override
    public String clientId() {
        return properties.serviceClientId();
    }
}
