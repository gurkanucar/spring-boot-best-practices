package com.gucardev.modularmonolithlookup.lookup;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** Read access to lookups for other modules. */
public interface LookupCatalog {

    Optional<LookupInfo> lookup(String code);

    /**
     * The items of lookup {@code code} among {@code values}, keyed by value. Inactive items are included
     * (a caller decides what inactive means for it); unknown values and an unknown lookup are simply absent.
     */
    Map<String, LookupItemInfo> items(String code, Collection<String> values);
}
