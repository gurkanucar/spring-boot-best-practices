package com.gucardev.modularmonolithlookup.orders.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * An order. City and district are stored twice: the lookup value (the stable key) and the label as it was
 * when the order was placed (a snapshot). There is no foreign key into the lookup module's tables: a module
 * owns its tables, others refer to its data by value.
 */
@Entity
@Table(name = "orders")
class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String customerName;

    @Column(nullable = false, length = 100)
    private String cityValue;

    @Column(nullable = false, length = 200)
    private String cityLabel;

    @Column(length = 100)
    private String districtValue;

    @Column(length = 200)
    private String districtLabel;

    @Column(nullable = false)
    private Instant createdAt;

    protected Order() {
    }

    Order(String customerName, String cityValue, String cityLabel, String districtValue, String districtLabel,
          Instant createdAt) {
        this.customerName = customerName;
        this.cityValue = cityValue;
        this.cityLabel = cityLabel;
        this.districtValue = districtValue;
        this.districtLabel = districtLabel;
        this.createdAt = createdAt;
    }

    OrderView view() {
        return new OrderView(id, customerName, cityValue, cityLabel, districtValue, districtLabel, createdAt);
    }
}
