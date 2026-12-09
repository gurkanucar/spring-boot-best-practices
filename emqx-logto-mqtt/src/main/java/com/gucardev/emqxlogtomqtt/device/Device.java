package com.gucardev.emqxlogtomqtt.device;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** An IoT device (e.g. an ESP32). Its identity lives here only: not in Logto, not in EMQX. */
@Entity
@Table(name = "device")
@Getter
@Setter
@NoArgsConstructor
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Used as the MQTT client id and as the REST Basic username. */
    @Column(nullable = false, unique = true, updatable = false)
    private String clientId;

    @Column(nullable = false)
    private String passwordHash;

    private boolean enabled = true;

    /** Extra permissions, e.g. {@code telemetry:publish}; they become {@code SCOPE_*} authorities. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "device_permission", joinColumns = @JoinColumn(name = "device_id"))
    @Column(name = "permission")
    private Set<String> permissions = new HashSet<>();

    /** The Logto subject of the admin who registered the device. */
    private String ownerSub;

    private Instant createdAt = Instant.now();
}
