package com.gucardev.requestretryingjobrunr.fakeapi;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stand-ins for the three external APIs (payment, shipping, sms), so the demo needs nothing else running.
 * Each API's behaviour is scripted: PUT /fake/{api}/script with a list of outcomes, and each call takes the next
 * one (OK once the script is empty). Every API honours Idempotency-Key like a well-behaved real one.
 */
@Slf4j
@RestController
@RequestMapping("/fake/{api}")
public class FakeApiController {

    public enum Outcome { OK, SERVER_ERROR, UNAVAILABLE, TOO_MANY_REQUESTS, TIMEOUT, BAD_REQUEST }

    record State(List<Outcome> remainingScript, Map<String, String> processed) {}

    /** API name → (response field, id prefix). */
    private static final Map<String, String[]> APIS = Map.of(
            "payment", new String[]{"paymentId", "PAY-"},
            "shipping", new String[]{"trackingNumber", "TRK-"},
            "sms", new String[]{"messageId", "SMS-"});

    private final Map<String, Deque<Outcome>> scripts = new ConcurrentHashMap<>();
    /** API name → (idempotency key → id). A repeated key returns the first result instead of a new one. */
    private final Map<String, Map<String, String>> processed = new ConcurrentHashMap<>();

    @PutMapping("/script")
    public State setScript(@PathVariable String api, @RequestBody List<Outcome> outcomes) {
        var script = script(api);
        synchronized (script) {
            script.clear();
            script.addAll(outcomes);
        }
        return state(api);
    }

    @GetMapping("/script")
    public State state(@PathVariable String api) {
        var script = script(api);
        synchronized (script) {
            return new State(List.copyOf(script), Map.copyOf(processed(api)));
        }
    }

    @PostMapping("/{resource}")
    public ResponseEntity<?> create(@PathVariable String api, @PathVariable String resource,
                                    @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                    @RequestBody Map<String, Object> body) throws InterruptedException {
        if (!APIS.containsKey(api)) return ResponseEntity.notFound().build();
        if (key == null) return ResponseEntity.badRequest().body("Idempotency-Key header is required");

        Outcome outcome = nextOutcome(api);
        log.info("[fake-{}] POST /{} key={} outcome={}", api, resource, key, outcome);
        return switch (outcome) {
            case OK -> ResponseEntity.status(HttpStatus.CREATED).body(process(api, key));
            case SERVER_ERROR -> ResponseEntity.internalServerError().body("boom");
            case UNAVAILABLE -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("maintenance");
            case TOO_MANY_REQUESTS -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header("Retry-After", "10").body("slow down");
            case BAD_REQUEST -> ResponseEntity.badRequest().body("request rejected");
            case TIMEOUT -> {
                // The worst case: the API DOES process the request, but answers after the client gave up.
                // The retry sends the same idempotency key and gets this same result back.
                var result = process(api, key);
                Thread.sleep(5_000);
                yield ResponseEntity.status(HttpStatus.CREATED).body(result);
            }
        };
    }

    private Outcome nextOutcome(String api) {
        var script = script(api);
        synchronized (script) {
            return script.isEmpty() ? Outcome.OK : script.poll();
        }
    }

    private Map<String, String> process(String api, String key) {
        String[] spec = APIS.get(api);
        String id = processed(api).computeIfAbsent(key,
                k -> spec[1] + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        return Map.of(spec[0], id);
    }

    private Deque<Outcome> script(String api) {
        return scripts.computeIfAbsent(api, a -> new ArrayDeque<>());
    }

    private Map<String, String> processed(String api) {
        return processed.computeIfAbsent(api, a -> new ConcurrentHashMap<>());
    }
}
