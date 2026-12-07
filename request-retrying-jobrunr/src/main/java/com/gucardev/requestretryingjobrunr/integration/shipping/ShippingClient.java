package com.gucardev.requestretryingjobrunr.integration.shipping;

import com.gucardev.requestretryingjobrunr.integration.RestClients;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** HTTP client of the shipping partner. Usable on its own; it never retries. */
@Component
public class ShippingClient {

    public record CreateShipmentRequest(String orderNumber, String recipient, String address) {}
    public record ShipmentCreated(String trackingNumber) {}

    private final RestClient restClient;

    public ShippingClient(@Qualifier("shippingRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public ShipmentCreated createShipment(CreateShipmentRequest request, String idempotencyKey) {
        return RestClients.call("shipping", () -> restClient.post().uri("/shipments")
                .header("Idempotency-Key", idempotencyKey)
                .body(request)
                .retrieve()
                .body(ShipmentCreated.class));
    }
}
