package com.gucardev.modularmonolithlookup.lookup.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** A reference list. {@code code} and {@code parentCode} never change. */
@Entity
@Table(name = "lookup", uniqueConstraints = @UniqueConstraint(name = Lookup.UNIQUE_CODE, columnNames = "code"))
class Lookup {

    static final String UNIQUE_CODE = "uk_lookup_code";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    private long version;

    @Column(nullable = false, length = 40, updatable = false)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "parent_code", length = 40, updatable = false)
    private String parentCode;

    /** The attribute schema as a JSON array. */
    @Column(name = "attributes_json", nullable = false, length = 20_000)
    private String attributesJson;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Lookup() {
    }

    Lookup(String code, String name, String parentCode, String attributesJson, Instant now) {
        this.code = code;
        this.name = name;
        this.parentCode = parentCode;
        this.attributesJson = attributesJson;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void rename(String name, Instant now) {
        this.name = name;
        this.updatedAt = now;
    }

    void attributes(String attributesJson, Instant now) {
        this.attributesJson = attributesJson;
        this.updatedAt = now;
    }

    UUID id() {
        return id;
    }

    String code() {
        return code;
    }

    String name() {
        return name;
    }

    String parentCode() {
        return parentCode;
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
