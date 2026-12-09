package com.gucardev.emqxlogtomqtt.security;

import com.gucardev.emqxlogtomqtt.device.DeviceAuthenticationService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * HTTP Basic for IoT devices: username = device client id, password = its generated password. The same
 * check EMQX's HTTP authenticator uses (DeviceAuthenticationService), so one credential works for MQTT
 * and REST. The result is an ordinary Authentication, so {@code @PreAuthorize} treats a device like any
 * other caller: {@code ROLE_DEVICE} plus {@code SCOPE_<permission>} for each permission it was given.
 * Basic sends the password on every request: use TLS outside this local example.
 */
@Component
public class DeviceAuthenticationProvider implements AuthenticationProvider {

    private final DeviceAuthenticationService devices;

    public DeviceAuthenticationProvider(DeviceAuthenticationService devices) {
        this.devices = devices;
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String clientId = authentication.getName();
        String password = authentication.getCredentials() == null ? null : authentication.getCredentials().toString();
        var principal = devices.authenticate(clientId, password)
                .orElseThrow(() -> new BadCredentialsException("Bad device credentials"));
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_DEVICE"));
        principal.permissions().forEach(p -> authorities.add(new SimpleGrantedAuthority("SCOPE_" + p)));
        return UsernamePasswordAuthenticationToken.authenticated(principal.clientId(), null, authorities);
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
