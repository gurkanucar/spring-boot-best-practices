package com.gucardev.jsonrulesengine.rules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import tools.jackson.databind.JsonNode;

/**
 * Rule JSON → {@link Node} tree, collecting every problem with its JSON Pointer. Operators and arrays are
 * compiled recursively, but never deeper than {@code max-depth}: the check comes before the descent. Literal
 * objects are measured with an explicit stack first. So even a rule nested 10 000 levels deep cannot overflow the
 * stack.
 */
final class RuleCompiler {

    private final RuleLimits limits;
    private final SchemaChecks schemaChecks;
    private final List<RuleProblem> problems = new ArrayList<>();
    private int nodes;
    private long characters;
    private boolean tooDeep;
    private boolean tooLarge;
    private boolean tooLong;

    private RuleCompiler(RuleLimits limits, RuleSchema schema) {
        this.limits = limits;
        this.schemaChecks = schema == null ? null : new SchemaChecks(schema);
    }

    record Result(Node root, List<RuleProblem> problems) {

        List<RuleProblem> errors() {
            return problems.stream().filter(p -> p.severity() == Severity.ERROR).toList();
        }

        List<RuleProblem> warnings() {
            return problems.stream().filter(p -> p.severity() == Severity.WARNING).toList();
        }
    }

    static Result compile(JsonNode rule, RuleSchema schema, RuleLimits limits) {
        RuleCompiler compiler = new RuleCompiler(limits, schema);
        Node root = compiler.node(rule, "", 0, true);
        return new Result(root, List.copyOf(compiler.problems));
    }

    /**
     * @param depth       nesting of the enclosing operators and arrays (the root's parent: 0)
     * @param checkFields whether {@code var} paths refer to the schema's data (not inside map/filter/... logic,
     *                    where the data is the element)
     */
    private Node node(JsonNode json, String path, int depth, boolean checkFields) {
        if (!count(() -> path)) {
            return new Node.Literal(null);
        }
        boolean call = json.isObject() && json.size() == 1;
        if ((call || json.isArray()) && depth + 1 > limits.maxDepth()) {
            return tooDeep(() -> path);
        }
        if (json.isArray()) {
            List<Node> elements = new ArrayList<>(json.size());
            int i = 0;
            for (JsonNode element : json.values()) {
                elements.add(node(element, path + "/" + i++, depth + 1, checkFields));
            }
            return new Node.ListNode(List.copyOf(elements));
        }
        if (call) {
            return call(json, path, depth + 1, checkFields);
        }
        return literal(json, path, depth);
    }

    private Node call(JsonNode json, String path, int depth, boolean checkFields) {
        Map.Entry<String, JsonNode> entry = json.properties().iterator().next();
        String symbol = entry.getKey();
        if (!addCharacters(() -> path, symbol.length())) {
            return new Node.Literal(null);
        }
        Operator operator = Operator.of(symbol);
        if (operator == null) {
            // its arguments are not compiled: one error, and paths only ever hold known (short) operator names
            error(path, "UNKNOWN_OPERATOR", "Unknown operator '" + shorten(symbol) + "'");
            return new Node.Literal(null);
        }
        // JsonLogic shorthand: {"var": "a"} means {"var": ["a"]}
        boolean shorthand = !entry.getValue().isArray();
        List<JsonNode> raw = shorthand ? List.of(entry.getValue()) : List.copyOf(entry.getValue().values());
        String argsPath = path + "/" + escape(symbol);
        List<Node> args = new ArrayList<>(raw.size());
        for (int i = 0; i < raw.size(); i++) {
            boolean elementLogic = operator.iterates() && i > 0;
            args.add(node(raw.get(i), shorthand ? argsPath : argsPath + "/" + i, depth, checkFields && !elementLogic));
        }
        if (!operator.accepts(raw.size())) {
            error(argsPath, "ARITY", "'" + symbol + "' takes " + operator.arity() + " argument(s), not " + raw.size());
            return new Node.Literal(null);
        }
        if (schemaChecks != null) {
            schemaChecks.check(operator, raw, path, argsPath, checkFields, problems);
        }
        return new Node.Call(operator, List.copyOf(args));
    }

    /**
     * A constant. Objects that are not operator calls are constants too: every value inside them counts as a node,
     * their text towards the length and their nesting towards the depth - walked with an explicit stack. Each entry
     * knows its parent, so a problem's JSON Pointer is built only when there is a problem.
     */
    private Node literal(JsonNode json, String path, int depth) {
        Deque<Entry> todo = new ArrayDeque<>();
        Entry root = new Entry(json, depth, null, null);
        todo.push(root);
        while (!todo.isEmpty()) {
            Entry e = todo.pop();
            JsonNode n = e.json();
            if (e != root && !count(() -> pointer(path, e))) {
                return new Node.Literal(null);
            }
            if (n.isString() && !addCharacters(() -> pointer(path, e), n.stringValue().length())) {
                return new Node.Literal(null);
            }
            if (n.isContainer()) {
                if (e.level() + 1 > limits.maxDepth()) {
                    return tooDeep(() -> pointer(path, e));
                }
                if (n.isArray()) {
                    int i = 0;
                    for (JsonNode child : n.values()) {
                        todo.push(new Entry(child, e.level() + 1, e, String.valueOf(i++)));
                    }
                } else {
                    for (Map.Entry<String, JsonNode> property : n.properties()) {
                        Entry child = new Entry(property.getValue(), e.level() + 1, e, escape(property.getKey()));
                        if (!addCharacters(() -> pointer(path, child), property.getKey().length())) {
                            return new Node.Literal(null);
                        }
                        todo.push(child);
                    }
                }
            }
        }
        // depth is checked above, so this recursion is bounded
        return new Node.Literal(Values.fromJson(json));
    }

    /** A value inside a constant, with the way back to the constant's root. */
    private record Entry(JsonNode json, int level, Entry parent, String segment) {
    }

    private static String pointer(String rootPath, Entry entry) {
        Deque<String> segments = new ArrayDeque<>();
        for (Entry e = entry; e.parent() != null; e = e.parent()) {
            segments.push(e.segment());
        }
        StringBuilder pointer = new StringBuilder(rootPath);
        segments.forEach(segment -> pointer.append('/').append(segment));
        return pointer.toString();
    }

    private boolean count(Supplier<String> path) {
        if (++nodes > limits.maxNodes()) {
            if (!tooLarge) {
                tooLarge = true;
                error(path.get(), "TOO_LARGE", "The rule has more than " + limits.maxNodes() + " nodes");
            }
            return false;
        }
        return true;
    }

    private boolean addCharacters(Supplier<String> path, int length) {
        characters += length;
        if (characters > limits.maxRuleLength()) {
            if (!tooLong) {
                tooLong = true;
                error(path.get(), "TOO_LONG", "The rule's text is longer than " + limits.maxRuleLength() + " characters");
            }
            return false;
        }
        return true;
    }

    private Node tooDeep(Supplier<String> path) {
        if (!tooDeep) {
            tooDeep = true;
            error(path.get(), "TOO_DEEP", "The rule is nested deeper than " + limits.maxDepth() + " levels");
        }
        return new Node.Literal(null);
    }

    private void error(String path, String code, String message) {
        problems.add(new RuleProblem(Severity.ERROR, path, code, message));
    }

    private static String shorten(String text) {
        return text.length() <= 40 ? text : text.substring(0, 40) + "...";
    }

    /** JSON Pointer escaping of a key. */
    static String escape(String key) {
        return key.replace("~", "~0").replace("/", "~1");
    }
}
