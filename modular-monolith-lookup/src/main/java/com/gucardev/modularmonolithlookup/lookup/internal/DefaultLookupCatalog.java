package com.gucardev.modularmonolithlookup.lookup.internal;

import com.gucardev.modularmonolithlookup.lookup.LookupCatalog;
import com.gucardev.modularmonolithlookup.lookup.LookupInfo;
import com.gucardev.modularmonolithlookup.lookup.LookupItemInfo;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The module's public API, implemented inside it; callers never see the entities. */
@Component
@Transactional(readOnly = true)
class DefaultLookupCatalog implements LookupCatalog {

    private final LookupService lookups;
    private final LookupItemRepository items;

    DefaultLookupCatalog(LookupService lookups, LookupItemRepository items) {
        this.lookups = lookups;
        this.items = items;
    }

    @Override
    public Optional<LookupInfo> lookup(String code) {
        return lookups.find(code).map(l -> new LookupInfo(l.code(), l.name(), l.parentCode()));
    }

    @Override
    public Map<String, LookupItemInfo> items(String code, Collection<String> values) {
        if (values.isEmpty()) {
            return Map.of();
        }
        return lookups.find(code)
                .map(lookup -> items.findByLookupIdAndValueIn(lookup.id(), values).stream()
                        .map(i -> new LookupItemInfo(i.value(), i.label(), i.parentValue(), i.active()))
                        .collect(Collectors.toMap(LookupItemInfo::value, Function.identity())))
                .orElse(Map.of());
    }
}
