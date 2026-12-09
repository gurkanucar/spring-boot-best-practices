package com.gucardev.emqxlogtomqtt.device;

import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.DeviceAlreadyExistsException;
import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.DeviceNotFoundException;
import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.InvalidDeviceIdException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class DeviceService {

    /** No ':' (Basic auth splits on it), no '/', '#', '+' (MQTT topic syntax: devices/{id}/#). */
    private static final Pattern CLIENT_ID = Pattern.compile("[A-Za-z0-9._-]{3,64}");
    private static final SecureRandom RANDOM = new SecureRandom();

    /** The generated password is only available here, once: the database keeps a hash. */
    public record Registered(Device device, String password) {
    }

    private final DeviceRepository repository;
    private final DeviceAuthenticationService authentication;
    private final PasswordEncoder passwordEncoder;

    public DeviceService(DeviceRepository repository, DeviceAuthenticationService authentication,
                         PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.authentication = authentication;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public Registered register(String clientId, Set<String> permissions, String ownerSub) {
        if (clientId == null || !CLIENT_ID.matcher(clientId).matches()) {
            throw new InvalidDeviceIdException(clientId);
        }
        if (repository.existsByClientId(clientId)) {
            throw new DeviceAlreadyExistsException(clientId);
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        var device = new Device();
        device.setClientId(clientId);
        device.setPasswordHash(passwordEncoder.encode(password));
        device.setPermissions(new HashSet<>(permissions));
        device.setOwnerSub(ownerSub);
        return new Registered(repository.save(device), password);
    }

    @Transactional(readOnly = true)
    public List<Device> list() {
        return repository.findAll();
    }

    @Transactional
    public void setEnabled(String clientId, boolean enabled) {
        Device device = repository.findByClientId(clientId).orElseThrow(() -> new DeviceNotFoundException(clientId));
        device.setEnabled(enabled);
        // Not "after the cache expires": a disabled device must stop authenticating now.
        evictAfterCommit(clientId);
    }

    @Transactional
    public void delete(String clientId) {
        Device device = repository.findByClientId(clientId).orElseThrow(() -> new DeviceNotFoundException(clientId));
        repository.delete(device);
        evictAfterCommit(clientId);
    }

    /** Evicting before the commit would let a concurrent login re-cache the still-committed old row. */
    private void evictAfterCommit(String clientId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    authentication.evict(clientId);
                }
            });
        } else {
            authentication.evict(clientId);
        }
    }
}
