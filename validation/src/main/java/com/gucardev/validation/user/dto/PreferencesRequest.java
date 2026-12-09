package com.gucardev.validation.user.dto;

import com.gucardev.validation.user.ContactType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * Constraints on the elements of a list and on the keys and values of a map (container element
 * constraints). They sit on the type arguments: {@code List<@NotBlank String>} checks every tag,
 * while {@code @Size} on the list itself limits how many there are. Error paths look like
 * {@code tags[1]} for an element and {@code channels[]} for a map key (the key itself is not in the
 * path; see rejectedValue). A {@code null} map value needs no {@code @NotNull}: Jackson refuses it
 * while reading (JacksonConfig) and it is reported as {@code channels[work]} before validation runs.
 */
public record PreferencesRequest(

        @NotNull(message = "{validation.tags.notnull}")
        @Size(max = 10, message = "{validation.tags.size}")
        List<@NotBlank(message = "{validation.tags.element.notblank}")
             @Size(max = 30, message = "{validation.tags.element.size}") String> tags,

        @NotNull(message = "{validation.channels.notnull}")
        @Size(max = 5, message = "{validation.channels.size}")
        Map<@NotBlank(message = "{validation.channels.key.notblank}")
            @Size(max = 40, message = "{validation.channels.key.size}") String, ContactType> channels) {
}
