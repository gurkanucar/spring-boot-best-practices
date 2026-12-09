package com.gucardev.validation.web;

import com.gucardev.validation.user.dto.PreferencesRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Topic - constraints on list elements and map keys/values; see {@link PreferencesRequest}.
 */
@RestController
@RequestMapping("/api/containers/users")
public class ContainerElementController {

    @PostMapping("/preferences")
    public PreferencesRequest preferences(@Valid @RequestBody PreferencesRequest request) {
        return request;
    }
}
