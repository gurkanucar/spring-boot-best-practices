package com.gucardev.modularmonolithlookup;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/** Fails the build when a module reaches into another module's internals or a dependency is not allowed. */
class ModularityTests {

    private final ApplicationModules modules = ApplicationModules.of(ModularMonolithLookupApplication.class);

    @Test
    void modulesRespectTheirBoundaries() {
        modules.verify();
    }

    /** Module canvases and a component diagram (PlantUML) in target/spring-modulith-docs. */
    @Test
    void writesDocumentation() {
        new Documenter(modules).writeDocumentation();
    }
}
