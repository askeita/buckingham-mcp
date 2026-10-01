package io.github.askeita.buckingham;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.github.askeita.buckingham.DimensionalException.Kind;

/** Validates several equations in one call, for example every step of a derivation. */
public final class Batch {
    static final int MAX_EQUATIONS = 100;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Item(
            @JsonProperty("index") int index,
            @JsonProperty("equation") String equation,
            @JsonProperty("result") ValidationResult result) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(
            @JsonProperty("status") String status,
            @JsonProperty("count") Integer count,
            @JsonProperty("balanced_count") Integer balancedCount,
            @JsonProperty("all_balanced") Boolean allBalanced,
            @JsonProperty("first_failure") Integer firstFailure,
            @JsonProperty("results") List<Item> results,
            @JsonProperty("feedback") String feedback) {}

    private Batch() {}

    /**
     * @param equations list of objects {@code {"equation": "...", "variables": {...}}}; each item's variables override the shared ones
     * @param shared    variables available to every equation (may be empty)
     * @throws IllegalArgumentException when the list itself is malformed
     */
    public static Result validate(List<?> equations, Map<String, String> shared) {
        if (equations == null || equations.isEmpty()) throw new IllegalArgumentException("'equations' must be a non-empty array");
        if (equations.size() > MAX_EQUATIONS) throw new IllegalArgumentException("'equations' may contain at most " + MAX_EQUATIONS + " items");
        List<Item> items = new ArrayList<>();
        int balanced = 0;
        Integer firstFailure = null;
        for (int i = 0; i < equations.size(); i++) {
            ValidationResult r = one(equations.get(i), shared);
            items.add(new Item(i, equationText(equations.get(i)), r));
            if (r.isBalanced()) balanced++;
            else if (firstFailure == null) firstFailure = i;
        }
        boolean all = balanced == items.size();
        String feedback = all ? "All " + items.size() + " equation(s) are dimensionally consistent."
                : balanced + " of " + items.size() + " equation(s) are dimensionally consistent; the first problem is in equation " + firstFailure + " (see 'results').";
        return new Result("ok", items.size(), balanced, all, firstFailure, items, feedback);
    }

    private static String equationText(Object item) {
        return item instanceof Map<?, ?> m && m.get("equation") instanceof String s ? s : null;
    }

    private static ValidationResult one(Object item, Map<String, String> shared) {
        if (!(item instanceof Map<?, ?> m)) return bad("each item of 'equations' must be an object with 'equation' and optionally 'variables'");
        if (!(m.get("equation") instanceof String equation)) return bad("'equation' must be a string");
        Map<String, String> variables = new LinkedHashMap<>(shared);
        Object own = m.get("variables");
        if (own instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!(e.getValue() instanceof String unit)) return bad("unit of variable '" + e.getKey() + "' must be a string");
                variables.put(String.valueOf(e.getKey()), unit);
            }
        } else if (own != null) {
            return bad("'variables' must be an object mapping names to unit strings");
        }
        try {
            return Analyzer.validate(equation, variables);
        } catch (StackOverflowError e) {
            return ValidationResult.error(new DimensionalException(Kind.SYNTAX, "Expression is too deeply nested."), null);
        }
    }

    private static ValidationResult bad(String message) {
        return ValidationResult.error(new DimensionalException(Kind.SYNTAX, message), null);
    }
}
