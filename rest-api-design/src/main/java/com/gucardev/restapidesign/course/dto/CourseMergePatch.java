package com.gucardev.restapidesign.course.dto;

import com.gucardev.restapidesign.course.Course;
import com.gucardev.restapidesign.error.ApiErrorDetail;
import com.gucardev.restapidesign.error.InvalidRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * A JSON Merge Patch (RFC 7396) for a course. Each member has three states, which a plain DTO
 * cannot tell apart (absent and {@code null} both become {@code null}):
 * <ul>
 *   <li>{@code Optional.empty()} - the member was absent: keep the current value</li>
 *   <li>{@code Optional.of(Optional.empty())} - the member was {@code null}: clear the value</li>
 *   <li>{@code Optional.of(Optional.of(v))} - set the value to {@code v}</li>
 * </ul>
 */
public record CourseMergePatch(
        Optional<Optional<String>> title,
        Optional<Optional<String>> description,
        Optional<Optional<Integer>> capacity) {

    private static final Set<String> MEMBERS = Set.of("title", "description", "capacity");

    /** Reads the body; anything that is not a course patch is a 400 listing every problem. */
    public static CourseMergePatch from(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new InvalidRequestException(List.of(
                    new ApiErrorDetail("", "Object", "A merge patch must be a JSON object", null)));
        }
        List<ApiErrorDetail> errors = new ArrayList<>();
        for (Map.Entry<String, JsonNode> member : body.properties()) {
            String name = member.getKey();
            if (name.equals("status")) {
                errors.add(new ApiErrorDetail(name, "ReadOnly",
                        "status changes through /publish and /archive", null));
            } else if (!MEMBERS.contains(name)) {
                errors.add(new ApiErrorDetail(name, "Unknown", "Unknown member", null));
            }
        }
        var patch = new CourseMergePatch(
                text(body, "title", errors), text(body, "description", errors), integer(body, "capacity", errors));
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        return patch;
    }

    /**
     * The course after the patch, as PUT's request so the same constraints check it. Clearing
     * {@code capacity} is refused here: PUT's {@code int} cannot hold "no capacity".
     */
    public UpdateCourseRequest applyTo(Course current) {
        if (capacity.isPresent() && capacity.get().isEmpty()) {
            throw new InvalidRequestException(List.of(
                    new ApiErrorDetail("capacity", "NotNull", "Capacity cannot be cleared", null)));
        }
        return new UpdateCourseRequest(
                merge(title, current.title()),
                merge(description, current.description()),
                capacity.map(Optional::get).orElse(current.capacity()));
    }

    // Not member.map(v -> v.orElse(null)): Optional.map turns a null result into "absent",
    // which would keep the old value - the very bug merge patch exists to avoid.
    private static <T> T merge(Optional<Optional<T>> member, T current) {
        return member.isPresent() ? member.get().orElse(null) : current;
    }

    /** The member's value, {@code NullNode} for an explicit null, {@code null} when absent. */
    private static JsonNode member(JsonNode body, String name) {
        for (Map.Entry<String, JsonNode> member : body.properties()) {
            if (member.getKey().equals(name)) {
                return member.getValue();
            }
        }
        return null;
    }

    private static Optional<Optional<String>> text(JsonNode body, String name, List<ApiErrorDetail> errors) {
        JsonNode value = member(body, name);
        if (value == null) {
            return Optional.empty();
        }
        if (value.isNull()) {
            return Optional.of(Optional.empty());
        }
        if (!value.isString()) {
            errors.add(new ApiErrorDetail(name, "Type", "Must be a string", value.toString()));
            return Optional.empty();
        }
        return Optional.of(Optional.of(value.stringValue()));
    }

    private static Optional<Optional<Integer>> integer(JsonNode body, String name, List<ApiErrorDetail> errors) {
        JsonNode value = member(body, name);
        if (value == null) {
            return Optional.empty();
        }
        if (value.isNull()) {
            return Optional.of(Optional.empty());
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            errors.add(new ApiErrorDetail(name, "Type", "Must be a whole number", value.toString()));
            return Optional.empty();
        }
        return Optional.of(Optional.of(value.intValue()));
    }
}
