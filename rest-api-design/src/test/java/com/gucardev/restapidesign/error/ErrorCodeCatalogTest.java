package com.gucardev.restapidesign.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The catalogue, the code and the README table stay in step. */
class ErrorCodeCatalogTest {

    private static final Pattern ROW = Pattern.compile("^\\| `([A-Z_]+)` \\| (\\d{3}) \\|", Pattern.MULTILINE);

    @Test
    void everyCodeIsInTheReadmeTableWithItsStatus() throws IOException {
        Matcher rows = ROW.matcher(Files.readString(Path.of("README.md")));
        var documented = new java.util.HashMap<String, Integer>();
        while (rows.find()) {
            documented.put(rows.group(1), Integer.parseInt(rows.group(2)));
        }
        var expected = Arrays.stream(ErrorCode.values())
                .collect(Collectors.toMap(Enum::name, c -> c.status().value()));
        assertThat(documented).isEqualTo(expected);
    }

    @Test
    void everyCodeIsUsed() throws IOException {
        String sources;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            sources = files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.getFileName().toString().equals("ErrorCode.java"))
                    .map(p -> {
                        try {
                            return Files.readString(p);
                        } catch (IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .collect(Collectors.joining("\n"));
        }
        for (ErrorCode code : ErrorCode.values()) {
            boolean thrown = sources.contains("ErrorCode." + code.name()) || sources.contains("." + code.name() + ",")
                    || sources.contains("(" + code.name() + ",");
            boolean framework = ErrorCode.forStatus(code.status().value()) == code;
            assertThat(thrown || framework).as(code + " is never produced").isTrue();
        }
    }

    // A code from forStatus must not contradict the response status (e.g. a 413 labelled INTERNAL_ERROR).
    @Test
    void forStatusAgreesWithTheStatusSpringMvcRaises() {
        for (int status : new int[] {400, 404, 405, 406, 413, 415, 503}) {
            assertThat(ErrorCode.forStatus(status).status().value()).as("forStatus(%d)", status).isEqualTo(status);
        }
    }
}
