package com.gucardev.emqxlogtomqtt.device;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashSet;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Checks device credentials for both ways in: EMQX's HTTP authenticator (MQTT) and HTTP Basic (REST).
 * A bcrypt check is slow on purpose, and a fleet reconnecting after a power cut would do thousands of
 * them, so a successful login is remembered briefly. The cache keeps a SHA-256 of the password, never
 * the password, and {@link #evict} (disable, delete) removes the device at once.
 */
@Service
public class DeviceAuthenticationService {

    private record Cached(byte[] passwordDigest, DevicePrincipal principal) {
    }

    private final DeviceRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final Cache<String, Cached> cache;
    /** Bumped by every evict, so a login that started before an evict cannot cache its (stale) result. */
    private final AtomicLong generation = new AtomicLong();

    public DeviceAuthenticationService(DeviceRepository repository, PasswordEncoder passwordEncoder,
                                       @Value("${app.device.auth-cache-ttl}") Duration cacheTtl) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.cache = Caffeine.newBuilder().expireAfterWrite(cacheTtl).maximumSize(100_000).build();
    }

    // Deliberately not @Transactional: a transaction would hold a pooled connection during cache hits and bcrypt.
    public Optional<DevicePrincipal> authenticate(String clientId, String password) {
        if (clientId == null || clientId.isEmpty() || password == null || password.isEmpty()) {
            return Optional.empty();
        }
        byte[] digest = sha256(password);
        Cached cached = cache.getIfPresent(clientId);
        if (cached != null) {
            // Constant-time compare, and a miss falls through to the real check.
            if (MessageDigest.isEqual(cached.passwordDigest(), digest)) {
                return Optional.of(cached.principal());
            }
        }
        long startedAt = generation.get();
        Optional<DevicePrincipal> principal = repository.findByClientId(clientId)
                .filter(Device::isEnabled)
                .filter(device -> passwordEncoder.matches(password, device.getPasswordHash()))
                .map(device -> new DevicePrincipal(device.getClientId(), new HashSet<>(device.getPermissions())));
        if (generation.get() == startedAt) {
            principal.ifPresent(p -> cache.put(clientId, new Cached(digest, p)));
        }
        return principal;
    }

    public void evict(String clientId) {
        generation.incrementAndGet();
        cache.invalidate(clientId);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
