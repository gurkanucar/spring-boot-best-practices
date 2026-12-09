package com.gucardev.emqxlogtomqtt.authz;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Each endpoint shows one {@code @PreAuthorize} case. Users (Logto user token), services and devices
 * (both Logto machine-to-machine tokens) are all just a JWT, hence an {@code Authentication}, here. Try them with http/api.http.
 */
@RestController
@RequestMapping("/api/demo")
public class DemoController {

    private final DemoRecordService records;

    public DemoController(DemoRecordService records) {
        this.records = records;
    }

    private static Map<String, Object> who(Authentication a) {
        return Map.of("name", a.getName(),
                "authorities", a.getAuthorities().stream().map(GrantedAuthority::getAuthority).sorted().toList());
    }

    @GetMapping("/admin-only")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> adminOnly(Authentication a) { return who(a); }

    @GetMapping("/device-only")
    @PreAuthorize("hasAuthority('SCOPE_device')")
    public Map<String, Object> deviceOnly(Authentication a) { return who(a); }

    @GetMapping("/user-or-device")
    @PreAuthorize("hasRole('USER') or hasAuthority('SCOPE_device')")
    public Map<String, Object> userOrDevice(Authentication a) { return who(a); }

    /** A permission is a Logto scope: a service token and a device token can both carry it. */
    @PostMapping("/publish")
    @PreAuthorize("hasAuthority('SCOPE_telemetry:publish')")
    public Map<String, Object> publish(Authentication a) { return who(a); }

    /** {@code #deviceId} is the path variable: a device (token subject = its client id) may only ask for itself. */
    @GetMapping("/devices/{deviceId}/own")
    @PreAuthorize("hasAuthority('SCOPE_device') and #deviceId == authentication.name")
    public Map<String, Object> own(@PathVariable String deviceId, Authentication a) { return who(a); }

    @GetMapping("/records/{id}")
    @PreAuthorize("hasRole('ADMIN') or @recordAccess.isOwner(#id, authentication)")
    public DemoRecord record(@PathVariable String id) {
        return records.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/records/{id}/checked")
    public DemoRecord checked(@PathVariable String id) {
        return records.findChecked(id);
    }

    @GetMapping("/records")
    public List<DemoRecord> list() {
        return records.list();
    }
}
