package com.gucardev.emqxlogtomqtt.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.DeviceAlreadyExistsException;
import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.DeviceNotFoundException;
import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.InvalidDeviceIdException;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class DeviceServiceTest {

    DeviceRepository repository = mock(DeviceRepository.class);
    DeviceAuthenticationService authentication = mock(DeviceAuthenticationService.class);
    BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    DeviceService service = new DeviceService(repository, authentication, encoder);

    @Test
    void registerStoresOnlyAHashAndReturnsThePasswordOnce() {
        when(repository.existsByClientId("esp32-01")).thenReturn(false);
        when(repository.save(any(Device.class))).thenAnswer(call -> call.getArgument(0));

        var registered = service.register("esp32-01", Set.of("telemetry:publish"), "admin-sub");

        assertThat(registered.password()).hasSizeGreaterThanOrEqualTo(32);
        assertThat(registered.device().getPasswordHash()).isNotEqualTo(registered.password());
        assertThat(encoder.matches(registered.password(), registered.device().getPasswordHash())).isTrue();
        assertThat(registered.device().isEnabled()).isTrue();
        assertThat(registered.device().getPermissions()).containsExactly("telemetry:publish");
        assertThat(registered.device().getOwnerSub()).isEqualTo("admin-sub");
    }

    @Test
    void registerRejectsADuplicateClientId() {
        when(repository.existsByClientId("esp32-01")).thenReturn(true);
        assertThatThrownBy(() -> service.register("esp32-01", Set.of(), "admin"))
                .isInstanceOf(DeviceAlreadyExistsException.class);
    }

    // The client id ends up in Basic auth ("id:password") and in the topic devices/<id>/#.
    @ParameterizedTest
    @ValueSource(strings = {"a:b", "a/b", "a#", "a+b", "with space", "ab", "", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"})
    void registerRejectsClientIdsThatBreakBasicAuthOrTopics(String clientId) {
        assertThatThrownBy(() -> service.register(clientId, Set.of(), "admin"))
                .isInstanceOf(InvalidDeviceIdException.class);
    }

    @Test
    void disablingEvictsTheAuthCacheAtOnce() {
        var device = new Device();
        device.setClientId("esp32-01");
        device.setEnabled(true);
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device));

        service.setEnabled("esp32-01", false);

        assertThat(device.isEnabled()).isFalse();
        verify(authentication).evict("esp32-01");
    }

    @Test
    void deletingEvictsTheAuthCacheAtOnce() {
        var device = new Device();
        device.setClientId("esp32-01");
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device));

        service.delete("esp32-01");

        verify(repository).delete(device);
        verify(authentication).evict("esp32-01");
    }

    @Test
    void unknownDeviceIsNotFound() {
        when(repository.findByClientId("nope")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete("nope")).isInstanceOf(DeviceNotFoundException.class);
        assertThatThrownBy(() -> service.setEnabled("nope", false)).isInstanceOf(DeviceNotFoundException.class);
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    // Evicting before the commit lets a concurrent login re-cache the old row afterwards.
    @Test
    void evictionWaitsForTheCommitInsideATransaction() {
        var device = new Device();
        device.setClientId("esp32-01");
        when(repository.findByClientId("esp32-01")).thenReturn(Optional.of(device));
        TransactionSynchronizationManager.initSynchronization();

        service.setEnabled("esp32-01", false);
        service.delete("esp32-01");
        verify(authentication, never()).evict("esp32-01");

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(authentication, times(2)).evict("esp32-01");
    }
}
