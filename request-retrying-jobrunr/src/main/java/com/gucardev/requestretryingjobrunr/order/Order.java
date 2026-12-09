package com.gucardev.requestretryingjobrunr.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    /** PAYMENT_PENDING → PAID → SHIPPED, or PAYMENT_FAILED / SHIPPING_FAILED. */
    public enum Status { PAYMENT_PENDING, PAID, SHIPPED, PAYMENT_FAILED, SHIPPING_FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false, unique = true)
    private String orderNumber;

    private String customerName;
    private String phoneNumber;
    private String address;
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private String paymentId;
    private String trackingNumber;
    private boolean customerNotified;

    @Column(length = 1000)
    private String failureReason;

    private Instant createdAt;

    static Order place(String orderNumber, String customerName, String phoneNumber, String address,
                       BigDecimal amount) {
        var order = new Order();
        order.orderNumber = orderNumber;
        order.customerName = customerName;
        order.phoneNumber = phoneNumber;
        order.address = address;
        order.amount = amount;
        order.status = Status.PAYMENT_PENDING;
        order.createdAt = Instant.now();
        return order;
    }

    // Each transition only applies from the expected state, so a replayed completion event changes nothing.

    void paid(String paymentId) {
        if (status != Status.PAYMENT_PENDING) return;
        this.status = Status.PAID;
        this.paymentId = paymentId;
    }

    void shipped(String trackingNumber) {
        if (status != Status.PAID) return;
        this.status = Status.SHIPPED;
        this.trackingNumber = trackingNumber;
    }

    void customerNotified() {
        this.customerNotified = true;
    }

    void paymentFailed(String reason) {
        if (status != Status.PAYMENT_PENDING) return;
        this.status = Status.PAYMENT_FAILED;
        this.failureReason = reason;
    }

    void shippingFailed(String reason) {
        if (status != Status.PAID) return;
        this.status = Status.SHIPPING_FAILED;
        this.failureReason = reason;
    }
}
