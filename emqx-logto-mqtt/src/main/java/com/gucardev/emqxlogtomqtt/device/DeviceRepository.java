package com.gucardev.emqxlogtomqtt.device;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceRepository extends JpaRepository<Device, UUID> {

    Optional<Device> findByClientId(String clientId);

    boolean existsByClientId(String clientId);
}
