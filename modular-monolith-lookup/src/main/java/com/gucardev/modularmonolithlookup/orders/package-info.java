/**
 * Orders: a small consumer of the lookup module. An order's city and district are lookup values; the
 * labels at the time of ordering are stored with it, so renaming a city later does not rewrite history.
 * Uses the lookup module only through {@link com.gucardev.modularmonolithlookup.lookup.LookupCatalog}.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Orders", allowedDependencies = {"lookup", "shared"})
package com.gucardev.modularmonolithlookup.orders;
