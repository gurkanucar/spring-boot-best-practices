package com.gucardev.modularmonolithlookup;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;

/**
 * Each top-level package is a module: {@code lookup}, {@code orders} and {@code shared}. A shared module
 * is visible to every other module without being listed in its allowed dependencies.
 */
@SpringBootApplication
@Modulithic(sharedModules = "shared")
public class ModularMonolithLookupApplication {

    public static void main(String[] args) {
        SpringApplication.run(ModularMonolithLookupApplication.class, args);
    }
}
