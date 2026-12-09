package com.gucardev.emqxlogtomqtt.device;

import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Device registry for admins (Logto role {@code admin}). The clients of these endpoints are people. */
@RestController
@RequestMapping("/api/admin/devices")
@PreAuthorize("hasRole('ADMIN')")
public class DeviceAdminController {

    public record RegisterRequest(String clientId, Set<String> permissions) {
    }

    /** The password is in this response only: the database keeps a hash. */
    public record RegisteredResponse(String clientId, String password, Set<String> permissions) {
    }

    public record DeviceView(String clientId, boolean enabled, Set<String> permissions, String ownerSub) {
    }

    public record EnabledRequest(boolean enabled) {
    }

    private final DeviceService devices;

    public DeviceAdminController(DeviceService devices) {
        this.devices = devices;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RegisteredResponse register(@RequestBody RegisterRequest request, Authentication authentication) {
        Set<String> permissions = request.permissions() == null ? Set.of() : request.permissions();
        var registered = devices.register(request.clientId(), permissions, authentication.getName());
        return new RegisteredResponse(registered.device().getClientId(), registered.password(),
                registered.device().getPermissions());
    }

    @GetMapping
    public List<DeviceView> list() {
        return devices.list().stream()
                .map(d -> new DeviceView(d.getClientId(), d.isEnabled(), d.getPermissions(), d.getOwnerSub()))
                .toList();
    }

    @PutMapping("/{clientId}/enabled")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setEnabled(@PathVariable String clientId, @RequestBody EnabledRequest request) {
        devices.setEnabled(clientId, request.enabled());
    }

    @DeleteMapping("/{clientId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String clientId) {
        devices.delete(clientId);
    }
}
