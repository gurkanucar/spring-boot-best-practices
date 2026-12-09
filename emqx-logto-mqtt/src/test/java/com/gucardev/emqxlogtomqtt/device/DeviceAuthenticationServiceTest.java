package com.gucardev.emqxlogtomqtt.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class DeviceAuthenticationServiceTest {

    DeviceRepository repository = mock(DeviceRepository.class);
    BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    DeviceAuthenticationService service = new DeviceAuthenticationService(repository, encoder, Duration.ofSeconds(30));

    Device device(String clientId, String password, boolean enabled) {
        var device = new Device();
        device.setClientId(clientId);
        device.setPasswordHash(encoder.encode(password));
        device.setEnabled(enabled);
        device.setPermissions(Set.of("telemetry:publish"));
        return device;
    }

    @Test
    void rightPasswordAuthenticates() {
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device("esp32-01", "s3cret", true)));
        assertThat(service.authenticate("esp32-01", "s3cret"))
                .contains(new DevicePrincipal("esp32-01", Set.of("telemetry:publish")));
    }

    @Test
    void wrongPasswordUnknownDeviceAndDisabledDeviceAreRejected() {
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device("esp32-01", "s3cret", true)));
        when(repository.findByClientId("off")).thenReturn(Optional.of(device("off", "s3cret", false)));
        when(repository.findByClientId("nope")).thenReturn(Optional.empty());

        assertThat(service.authenticate("esp32-01", "wrong")).isEmpty();
        assertThat(service.authenticate("off", "s3cret")).isEmpty();
        assertThat(service.authenticate("nope", "s3cret")).isEmpty();
    }

    @Test
    void nullOrEmptyCredentialsAreRejectedWithoutTouchingTheDatabase() {
        assertThat(service.authenticate(null, "x")).isEmpty();
        assertThat(service.authenticate("esp32-01", null)).isEmpty();
        assertThat(service.authenticate("esp32-01", "")).isEmpty();
        verify(repository, times(0)).findByClientId(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aSuccessfulLoginIsCachedSoTheDatabaseIsAskedOnce() {
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device("esp32-01", "s3cret", true)));
        service.authenticate("esp32-01", "s3cret");
        service.authenticate("esp32-01", "s3cret");
        verify(repository, times(1)).findByClientId("esp32-01");
    }

    @Test
    void theCacheDoesNotLetAWrongPasswordIn() {
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device("esp32-01", "s3cret", true)));
        service.authenticate("esp32-01", "s3cret");
        assertThat(service.authenticate("esp32-01", "wrong")).isEmpty();
    }

    @Test
    void evictForgetsTheDeviceAtOnce() {
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device("esp32-01", "s3cret", true)));
        service.authenticate("esp32-01", "s3cret");

        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device("esp32-01", "s3cret", false)));
        service.evict("esp32-01");

        assertThat(service.authenticate("esp32-01", "s3cret")).isEmpty();
    }

    @Test
    void anAuthenticateThatRacesAnEvictDoesNotCacheItsResult() {
        when(repository.findByClientId("esp32-01")).thenAnswer(call -> {
            // The device is disabled/deleted while this lookup is in flight.
            service.evict("esp32-01");
            return Optional.of(device("esp32-01", "s3cret", true));
        });

        assertThat(service.authenticate("esp32-01", "s3cret")).isPresent();
        service.authenticate("esp32-01", "s3cret");

        verify(repository, times(2)).findByClientId("esp32-01");
    }
}
