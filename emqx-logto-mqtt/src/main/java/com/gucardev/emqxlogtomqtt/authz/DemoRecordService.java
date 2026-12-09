package com.gucardev.emqxlogtomqtt.authz;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Method security works on any Spring bean, not only on controllers. */
@Service
public class DemoRecordService {

    private final Map<String, DemoRecord> records = Map.of(
            "r1", new DemoRecord("r1", "device-client-01", "A device's own record"),
            "r2", new DemoRecord("r2", "user-1", "A user's record"));

    public Optional<DemoRecord> find(String id) {
        return Optional.ofNullable(records.get(id));
    }

    /** Protected here, so every caller (a controller, a scheduled job, another service) is checked. */
    @PreAuthorize("hasAnyRole('ADMIN','USER')")
    public List<DemoRecord> list() {
        return List.copyOf(records.values());
    }

    /**
     * The rule needs the loaded object, so it runs after the method: the caller must own what it got.
     * An unknown id throws here, because a null returnObject would fail the SpEL expression with a 500.
     */
    @PostAuthorize("returnObject.ownerName == authentication.name")
    public DemoRecord findChecked(String id) {
        return find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
