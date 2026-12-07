package com.gucardev.requestretryingjobrunr.integration.shipping;

import com.gucardev.requestretryingjobrunr.integration.IntegrationsProperties;
import com.gucardev.requestretryingjobrunr.integration.shipping.ShippingClient.CreateShipmentRequest;
import com.gucardev.requestretryingjobrunr.integration.shipping.ShippingClient.ShipmentCreated;
import com.gucardev.requestretryingjobrunr.outbound.OutboundCall;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CreateShipmentCall implements OutboundCall<CreateShipmentRequest, ShipmentCreated> {

    public static final String TYPE = "shipping.create-shipment";

    private final ShippingClient client;
    private final IntegrationsProperties properties;

    @Override public String type() { return TYPE; }
    @Override public Class<CreateShipmentRequest> payloadType() { return CreateShipmentRequest.class; }
    @Override public Class<ShipmentCreated> resultType() { return ShipmentCreated.class; }
    @Override public int maxRetries() { return properties.shipping().retries(); }

    @Override
    public ShipmentCreated execute(CreateShipmentRequest payload, String idempotencyKey) {
        return client.createShipment(payload, idempotencyKey);
    }
}
