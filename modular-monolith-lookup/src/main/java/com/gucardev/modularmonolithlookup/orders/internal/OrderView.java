package com.gucardev.modularmonolithlookup.orders.internal;

import java.time.Instant;
import java.util.UUID;

public record OrderView(UUID id, String customerName, String city, String cityLabel, String district,
                        String districtLabel, Instant createdAt) {
}
