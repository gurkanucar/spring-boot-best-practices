package com.gucardev.modularmonolithlookup.lookup.internal;

import com.gucardev.modularmonolithlookup.shared.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lookups and their attribute schemas. Items: {@link LookupItemService}. */
@Service
@Transactional
public class LookupService {

    static final Pattern CODE = Pattern.compile("[a-z][a-z0-9-]{1,39}");
    static final Pattern ATTRIBUTE_NAME = Pattern.compile("[a-zA-Z][a-zA-Z0-9_]{0,39}");
    static final int MAX_NAME = 200;
    static final int MAX_LEVELS = 3;
    static final int MAX_ATTRIBUTES = 20;

    private final LookupRepository lookups;
    private final LookupItemRepository items;
    private final Clock clock;

    LookupService(LookupRepository lookups, LookupItemRepository items, Clock clock) {
        this.lookups = lookups;
        this.items = items;
        this.clock = clock;
    }

    public LookupView create(NewLookup command) {
        Problems problems = new Problems();
        String code = command.code();
        if (code == null || code.isBlank()) {
            problems.add("code", "REQUIRED", "Required");
        } else if (!CODE.matcher(code).matches()) {
            problems.add("code", "INVALID_FORMAT", "2-40 characters: a-z first, then a-z, 0-9 or -");
        }
        checkName(command.name(), problems);
        if (command.parentCode() != null) {
            checkParent(command.parentCode(), problems);
        }
        List<AttributeDefinition> attributes = command.attributes() == null ? List.of() : command.attributes();
        checkSchema(attributes, problems);
        problems.throwIfAny();

        if (lookups.existsByCode(code)) {
            throw new ApiException(LookupErrorCode.LOOKUP_CODE_TAKEN, "Lookup " + code + " already exists");
        }
        try {
            Lookup lookup = lookups.saveAndFlush(new Lookup(code, command.name().strip(), command.parentCode(),
                    LookupJson.write(attributes), clock.instant()));
            return view(lookup, 0);
        } catch (DataIntegrityViolationException e) {
            // created concurrently after our check
            if (Constraints.violated(e, Lookup.UNIQUE_CODE)) {
                throw new ApiException(LookupErrorCode.LOOKUP_CODE_TAKEN, "Lookup " + code + " already exists");
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public Page<LookupView> list(String q, int page, int size) {
        return lookups.search(Like.contains(q), PageRequest.of(page - 1, size, Sort.by("code")))
                .map(l -> view(l, items.countByLookupId(l.id())));
    }

    @Transactional(readOnly = true)
    public LookupView get(String code) {
        Lookup lookup = lookup(code);
        return view(lookup, items.countByLookupId(lookup.id()));
    }

    /** Exclusive lock: open item writes finish first, and new ones wait until this commits. */
    public LookupView update(String code, LookupUpdate update) {
        Lookup lookup = lookups.findForUpdate(code).orElseThrow(() -> notFound(code));
        Problems problems = new Problems();
        checkName(update.name(), problems);
        List<AttributeDefinition> attributes = update.attributes() == null ? List.of() : update.attributes();
        checkSchema(attributes, problems);
        problems.throwIfAny();

        Instant now = clock.instant();
        changeSchema(lookup, attributes, now);
        if (!lookup.name().equals(update.name().strip())) {
            lookup.rename(update.name().strip(), now);
        }
        return view(lookup, items.countByLookupId(lookup.id()));
    }

    /** Exclusive lock, so a child lookup or an item created at the same time is seen (and refuses the delete). */
    public void delete(String code) {
        Lookup lookup = lookups.findForUpdate(code).orElseThrow(() -> notFound(code));
        if (lookups.existsByParentCode(code)) {
            throw new ApiException(LookupErrorCode.LOOKUP_IN_USE, "Another lookup has " + code + " as its parent");
        }
        if (items.countByLookupId(lookup.id()) > 0) {
            throw new ApiException(LookupErrorCode.LOOKUP_NOT_EMPTY,
                    "Lookup " + code + " has items; deactivate them instead");
        }
        lookups.delete(lookup);
    }

    // ---------------------------------------------------------------- used by LookupItemService and the catalog

    Lookup lookup(String code) {
        return lookups.findByCode(code).orElseThrow(() -> notFound(code));
    }

    Optional<Lookup> find(String code) {
        return lookups.findByCode(code);
    }

    /** The lookup, share-locked until commit, so its schema cannot change under an item write. */
    Lookup lookupForItemWrite(String code) {
        return lookups.findForShare(code).orElseThrow(() -> notFound(code));
    }

    static ApiException notFound(String code) {
        return new ApiException(LookupErrorCode.LOOKUP_NOT_FOUND, "Lookup " + code + " not found");
    }

    // ------------------------------------------------------------------------------------------ helpers

    private LookupView view(Lookup lookup, long itemCount) {
        return new LookupView(lookup.code(), lookup.name(), lookup.parentCode(),
                LookupJson.schema(lookup.attributesJson()), itemCount, lookup.createdAt(), lookup.updatedAt());
    }

    private static void checkName(String name, Problems problems) {
        if (name == null || name.isBlank()) {
            problems.add("name", "REQUIRED", "Required");
        } else if (name.strip().length() > MAX_NAME) {
            problems.add("name", "TOO_LONG", "At most " + MAX_NAME + " characters");
        }
    }

    /**
     * The parent is share-locked until commit: deleting it waits until this new child is committed, then
     * sees it and refuses. The parent never changes later, so no cycle can be built.
     */
    private void checkParent(String parentCode, Problems problems) {
        Optional<Lookup> parent = lookups.findForShare(parentCode);
        if (parent.isEmpty()) {
            problems.add("parentCode", "NOT_FOUND", "No lookup " + parentCode);
            return;
        }
        int levels = 1;
        for (String up = parent.get().parentCode(); up != null; up = lookups.findByCode(up)
                .map(Lookup::parentCode).orElse(null)) {
            levels++;
        }
        if (levels + 1 > MAX_LEVELS) {
            problems.add("parentCode", "TOO_DEEP", "At most " + MAX_LEVELS + " levels of lookups");
        }
    }

    private static void checkSchema(List<AttributeDefinition> attributes, Problems problems) {
        if (attributes.size() > MAX_ATTRIBUTES) {
            problems.add("attributes", "TOO_MANY", "At most " + MAX_ATTRIBUTES + " attributes");
            return;
        }
        Set<String> names = new HashSet<>();
        for (int i = 0; i < attributes.size(); i++) {
            AttributeDefinition a = attributes.get(i);
            String field = "attributes[" + i + "]";
            if (a == null) {
                problems.add(field, "REQUIRED", "Required");
                continue;
            }
            if (a.name() == null || a.name().isBlank()) {
                problems.add(field + ".name", "REQUIRED", "Required");
            } else if (!ATTRIBUTE_NAME.matcher(a.name()).matches()) {
                problems.add(field + ".name", "INVALID_FORMAT", "1-40 characters: a letter, then letters, digits or _");
            } else if (!names.add(a.name())) {
                problems.add(field + ".name", "DUPLICATE", "Already used by another attribute");
            }
            if (a.label() == null || a.label().isBlank()) {
                problems.add(field + ".label", "REQUIRED", "Required");
            } else if (a.label().length() > MAX_NAME) {
                problems.add(field + ".label", "TOO_LONG", "At most " + MAX_NAME + " characters");
            }
            if (a.type() == null) {
                problems.add(field + ".type", "REQUIRED", "Required");
            }
        }
    }

    /**
     * Replaces the schema after checking every item against it: values of removed attributes are dropped,
     * values of attributes that became {@code TEXT} are converted, everything else must already fit.
     * One item that does not fit and nothing changes (422).
     */
    private void changeSchema(Lookup lookup, List<AttributeDefinition> attributes, Instant now) {
        List<AttributeDefinition> current = LookupJson.schema(lookup.attributesJson());
        if (current.equals(attributes)) {
            return;
        }
        Map<String, AttributeDefinition> before = new HashMap<>();
        current.forEach(a -> before.put(a.name(), a));

        Map<String, Integer> failures = new LinkedHashMap<>();
        Map<LookupItem, String> rewritten = new LinkedHashMap<>();
        for (LookupItem item : items.findByLookupId(lookup.id())) {
            Map<String, Object> stored = LookupJson.attributes(item.attributesJson());
            Map<String, Object> next = new LinkedHashMap<>();
            for (AttributeDefinition a : attributes) {
                Object value = stored.get(a.name());
                if (value == null) {
                    continue;
                }
                AttributeDefinition old = before.get(a.name());
                boolean toText = a.type() == AttributeType.TEXT && old != null && old.type() != AttributeType.TEXT;
                next.put(a.name(), toText ? AttributeValues.toText(value) : value);
            }
            AttributeValues.Checked checked = AttributeValues.check(attributes, LookupJson.tree(next));
            if (!checked.problems().isEmpty()) {
                checked.problems().forEach(p -> failures.merge(p.field(), 1, Integer::sum));
                continue;
            }
            String json = LookupJson.write(checked.values());
            // compared as trees, not text: the same values in a new attribute order are not a change to the item
            if (!LookupJson.tree(LookupJson.attributes(json)).equals(LookupJson.tree(stored))) {
                rewritten.put(item, json);
            }
        }
        if (!failures.isEmpty()) {
            Problems problems = new Problems();
            failures.forEach((field, count) -> problems.add(field, "ITEMS_DO_NOT_FIT",
                    count == 1 ? "1 item does not fit the new definition"
                            : count + " items do not fit the new definition"));
            throw new ApiException(LookupErrorCode.SCHEMA_DOES_NOT_FIT,
                    "Existing items do not fit the new attributes", problems.list());
        }
        rewritten.forEach((item, json) -> item.attributes(json, now));
        lookup.attributes(LookupJson.write(attributes), now);
    }
}
