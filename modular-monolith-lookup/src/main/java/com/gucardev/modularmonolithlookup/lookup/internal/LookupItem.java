package com.gucardev.modularmonolithlookup.lookup.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** An item of a lookup. {@code value} is unique within the lookup and never changes; items are never deleted. */
@Entity
@Table(name = "lookup_item",
        uniqueConstraints = @UniqueConstraint(name = LookupItem.UNIQUE_VALUE, columnNames = {"lookup_id", "item_value"}),
        indexes = @Index(name = "ix_lookup_item_parent", columnList = "lookup_id, parent_value"))
class LookupItem {

    static final String UNIQUE_VALUE = "uk_lookup_item_value";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    private long version;

    @Column(name = "lookup_id", nullable = false, updatable = false)
    private UUID lookupId;

    @Column(name = "item_value", nullable = false, length = 100, updatable = false)
    private String value;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(name = "parent_value", length = 100)
    private String parentValue;

    @Column(nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private boolean active;

    /** Typed attributes as a JSON object. */
    @Column(name = "attributes_json", nullable = false, length = 20_000)
    private String attributesJson;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected LookupItem() {
    }

    LookupItem(UUID lookupId, String value, String label, String parentValue, int sortOrder, String attributesJson,
               Instant now) {
        this.lookupId = lookupId;
        this.value = value;
        this.label = label;
        this.parentValue = parentValue;
        this.sortOrder = sortOrder;
        this.attributesJson = attributesJson;
        this.active = true;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void update(String label, String parentValue, int sortOrder, String attributesJson, Instant now) {
        this.label = label;
        this.parentValue = parentValue;
        this.sortOrder = sortOrder;
        this.attributesJson = attributesJson;
        this.updatedAt = now;
    }

    void attributes(String attributesJson, Instant now) {
        this.attributesJson = attributesJson;
        this.updatedAt = now;
    }

    void active(boolean active, Instant now) {
        this.active = active;
        this.updatedAt = now;
    }

    UUID lookupId() {
        return lookupId;
    }

    String value() {
        return value;
    }

    String label() {
        return label;
    }

    String parentValue() {
        return parentValue;
    }

    int sortOrder() {
        return sortOrder;
    }

    boolean active() {
        return active;
    }

    String attributesJson() {
        return attributesJson;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant updatedAt() {
        return updatedAt;
    }
}
