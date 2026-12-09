package com.gucardev.modularmonolithlookup.orders.internal;

/** {@code city} is a value of the {@code cities} lookup; {@code district} (optional) one of {@code districts}. */
public record PlaceOrder(String customerName, String city, String district) {
}
