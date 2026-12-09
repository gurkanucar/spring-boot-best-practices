package com.gucardev.modularmonolithlookup.lookup.web;

import com.gucardev.modularmonolithlookup.lookup.internal.ItemUpdate;
import com.gucardev.modularmonolithlookup.lookup.internal.ItemView;
import com.gucardev.modularmonolithlookup.lookup.internal.LookupItemService;
import com.gucardev.modularmonolithlookup.lookup.internal.LookupService;
import com.gucardev.modularmonolithlookup.lookup.internal.LookupUpdate;
import com.gucardev.modularmonolithlookup.lookup.internal.LookupView;
import com.gucardev.modularmonolithlookup.lookup.internal.NewItem;
import com.gucardev.modularmonolithlookup.lookup.internal.NewLookup;
import com.gucardev.modularmonolithlookup.shared.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin API for lookups and their items. Field rules live in the services (one place for every caller),
 * so the request bodies are the service commands themselves.
 */
@RestController
@RequestMapping("/api/lookups")
class LookupController {

    private final LookupService lookups;
    private final LookupItemService items;

    LookupController(LookupService lookups, LookupItemService items) {
        this.lookups = lookups;
        this.items = items;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    LookupView create(@RequestBody NewLookup body) {
        return lookups.create(body);
    }

    /** @param q name or code contains it, case-insensitive */
    @GetMapping
    PageResponse<LookupView> list(@RequestParam(required = false) String q,
                                  @RequestParam(defaultValue = "1") @Min(1) @Max(100_000) int page,
                                  @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(lookups.list(q, page, size));
    }

    @GetMapping("/{code}")
    LookupView get(@PathVariable String code) {
        return lookups.get(code);
    }

    /** Name and attribute schema; the schema change is checked against every item (422 if one does not fit). */
    @PutMapping("/{code}")
    LookupView update(@PathVariable String code, @RequestBody LookupUpdate body) {
        return lookups.update(code, body);
    }

    @DeleteMapping("/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String code) {
        lookups.delete(code);
    }

    @PostMapping("/{code}/items")
    @ResponseStatus(HttpStatus.CREATED)
    ItemView createItem(@PathVariable String code, @RequestBody NewItem body) {
        return items.create(code, body);
    }

    /**
     * @param parent only items of this parent value
     * @param active only active (true) or inactive (false) items
     * @param q      label contains it (case-insensitive) or value equals it
     */
    @GetMapping("/{code}/items")
    PageResponse<ItemView> listItems(@PathVariable String code,
                                     @RequestParam(required = false) String parent,
                                     @RequestParam(required = false) Boolean active,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(defaultValue = "1") @Min(1) @Max(100_000) int page,
                                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(items.list(code, parent, active, q, page, size));
    }

    @GetMapping("/{code}/items/{value}")
    ItemView getItem(@PathVariable String code, @PathVariable String value) {
        return items.get(code, value);
    }

    @PutMapping("/{code}/items/{value}")
    ItemView updateItem(@PathVariable String code, @PathVariable String value, @RequestBody ItemUpdate body) {
        return items.update(code, value, body);
    }

    @PostMapping("/{code}/items/{value}/activate")
    ItemView activate(@PathVariable String code, @PathVariable String value) {
        return items.activate(code, value);
    }

    /** Items are never deleted: old records may still point at them. */
    @PostMapping("/{code}/items/{value}/deactivate")
    ItemView deactivate(@PathVariable String code, @PathVariable String value) {
        return items.deactivate(code, value);
    }
}
