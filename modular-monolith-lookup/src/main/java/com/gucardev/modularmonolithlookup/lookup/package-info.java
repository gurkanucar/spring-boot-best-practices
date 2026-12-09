/**
 * Lookups: reference lists (cities, districts ...) maintained by administrators. Items have a stable
 * {@code value}, a display {@code label}, an order, an active flag and typed attributes defined per list;
 * a list may have a parent list (districts of a city).
 * <p>
 * Other modules use only what is in this package: {@link com.gucardev.modularmonolithlookup.lookup.LookupCatalog}
 * and its records. {@code internal} (entities, repositories, services) and {@code web} are not visible to them.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Lookups", allowedDependencies = "shared")
package com.gucardev.modularmonolithlookup.lookup;
