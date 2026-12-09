package com.gucardev.modularmonolithlookup.lookup.internal;

import com.gucardev.modularmonolithlookup.shared.ApiException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Items of lookups: create, update, (de)activate and list. Items are never deleted. */
@Service
@Transactional
public class LookupItemService {

    static final int MAX_VALUE = 100;
    static final int MAX_LABEL = 200;
    /** The value is a URL path segment: nothing a URL or Tomcat treats specially. */
    private static final String URL_UNSAFE = "/\\;%?#";

    private final LookupService lookups;
    private final LookupItemRepository items;
    private final Clock clock;

    LookupItemService(LookupService lookups, LookupItemRepository items, Clock clock) {
        this.lookups = lookups;
        this.items = items;
        this.clock = clock;
    }

    /** Share-locks the lookup: other item writes go on, a schema change or delete waits. */
    public ItemView create(String code, NewItem command) {
        Lookup lookup = lookups.lookupForItemWrite(code);
        Problems problems = new Problems();
        String value = checkValue(command.value(), problems);
        checkLabel(command.label(), problems);
        checkParent(lookup, command.parentValue(), problems);
        AttributeValues.Checked attributes =
                AttributeValues.check(LookupJson.schema(lookup.attributesJson()), command.attributes());
        problems.addAll(attributes.problems());
        problems.throwIfAny();

        if (items.findByLookupIdAndValue(lookup.id(), value).isPresent()) {
            throw valueTaken(code, value);
        }
        try {
            LookupItem item = items.saveAndFlush(new LookupItem(lookup.id(), value, command.label().strip(),
                    blankToNull(command.parentValue()), command.sortOrder() == null ? 0 : command.sortOrder(),
                    LookupJson.write(attributes.values()), clock.instant()));
            return view(item);
        } catch (DataIntegrityViolationException e) {
            // created concurrently after our check: only this constraint is a 409, anything else is a bug
            if (Constraints.violated(e, LookupItem.UNIQUE_VALUE)) {
                throw valueTaken(code, value);
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public ItemView get(String code, String value) {
        return view(item(lookups.lookup(code), value));
    }

    public ItemView update(String code, String value, ItemUpdate update) {
        Lookup lookup = lookups.lookupForItemWrite(code);
        LookupItem item = item(lookup, value);
        Problems problems = new Problems();
        checkLabel(update.label(), problems);
        checkParent(lookup, update.parentValue(), problems);
        AttributeValues.Checked attributes =
                AttributeValues.check(LookupJson.schema(lookup.attributesJson()), update.attributes());
        problems.addAll(attributes.problems());
        problems.throwIfAny();

        item.update(update.label().strip(), blankToNull(update.parentValue()),
                update.sortOrder() == null ? 0 : update.sortOrder(), LookupJson.write(attributes.values()),
                clock.instant());
        return view(item);
    }

    public ItemView activate(String code, String value) {
        return setActive(code, value, true);
    }

    /** Deactivated items stay: old records still point at them, new ones should not pick them. */
    public ItemView deactivate(String code, String value) {
        return setActive(code, value, false);
    }

    /**
     * @param parent only items of this parent value (null = all)
     * @param active only active / inactive items (null = all)
     * @param q      label contains it (case-insensitive), or value equals it (null = all)
     */
    @Transactional(readOnly = true)
    public Page<ItemView> list(String code, String parent, Boolean active, String q, int page, int size) {
        Lookup lookup = lookups.lookup(code);
        String exact = q == null || q.isBlank() ? null : q.strip();
        return items.search(lookup.id(), blankToNull(parent), active, Like.contains(q), exact,
                        PageRequest.of(page - 1, size, Sort.by("sortOrder", "label", "value")))
                .map(LookupItemService::view);
    }

    // ------------------------------------------------------------------------------------------ helpers

    private ItemView setActive(String code, String value, boolean active) {
        LookupItem item = item(lookups.lookupForItemWrite(code), value);
        if (item.active() != active) {
            item.active(active, clock.instant());
        }
        return view(item);
    }

    private LookupItem item(Lookup lookup, String value) {
        return items.findByLookupIdAndValue(lookup.id(), value).orElseThrow(() -> new ApiException(
                LookupErrorCode.ITEM_NOT_FOUND, "Lookup " + lookup.code() + " has no item " + value));
    }

    private static ApiException valueTaken(String code, String value) {
        return new ApiException(LookupErrorCode.ITEM_VALUE_TAKEN, "Lookup " + code + " already has " + value);
    }

    private static String checkValue(String raw, Problems problems) {
        String value = raw == null ? null : raw.strip();
        if (value == null || value.isEmpty()) {
            problems.add("value", "REQUIRED", "Required");
            return null;
        }
        if (value.length() > MAX_VALUE) {
            problems.add("value", "TOO_LONG", "At most " + MAX_VALUE + " characters");
            return null;
        }
        if (value.chars().anyMatch(c -> Character.isISOControl(c) || URL_UNSAFE.indexOf(c) >= 0)) {
            problems.add("value", "INVALID_FORMAT", "No control characters and none of " + URL_UNSAFE);
            return null;
        }
        return value;
    }

    private static void checkLabel(String label, Problems problems) {
        if (label == null || label.isBlank()) {
            problems.add("label", "REQUIRED", "Required");
        } else if (label.strip().length() > MAX_LABEL) {
            problems.add("label", "TOO_LONG", "At most " + MAX_LABEL + " characters");
        }
    }

    /** Required exactly when the lookup has a parent lookup, and must be an item of it. */
    private void checkParent(Lookup lookup, String parentValue, Problems problems) {
        String parent = blankToNull(parentValue);
        if (lookup.parentCode() == null) {
            if (parent != null) {
                problems.add("parentValue", "MUST_BE_EMPTY", "Lookup " + lookup.code() + " has no parent lookup");
            }
            return;
        }
        if (parent == null) {
            problems.add("parentValue", "REQUIRED", "Required: an item of " + lookup.parentCode());
            return;
        }
        Lookup parentLookup = lookups.lookup(lookup.parentCode());
        if (items.findByLookupIdAndValue(parentLookup.id(), parent).isEmpty()) {
            problems.add("parentValue", "NOT_FOUND", lookup.parentCode() + " has no item " + parent);
        }
    }

    private static ItemView view(LookupItem item) {
        return new ItemView(item.value(), item.label(), item.parentValue(), item.sortOrder(), item.active(),
                LookupJson.attributes(item.attributesJson()), item.createdAt(), item.updatedAt());
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
