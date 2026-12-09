package com.gucardev.requestretryingjobrunr.outbound;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** All {@link OutboundCall} beans by type. Fails at startup if two calls share a type. */
@Component
public class OutboundCalls {

    private final Map<String, OutboundCall<?, ?>> byType;

    public OutboundCalls(List<OutboundCall<?, ?>> calls) {
        this.byType = calls.stream().collect(Collectors.toUnmodifiableMap(OutboundCall::type, Function.identity()));
    }

    public OutboundCall<?, ?> get(String type) {
        var call = byType.get(type);
        if (call == null) throw new IllegalStateException("No OutboundCall registered for type " + type);
        return call;
    }
}
