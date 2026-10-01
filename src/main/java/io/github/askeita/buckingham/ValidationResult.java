package io.github.askeita.buckingham;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Payload returned to the LLM. {@code status} is "ok" when the whole equation could be analysed (balanced or not),
 * otherwise the category of the problem that stopped the analysis: SYNTAX, UNKNOWN_VARIABLE, UNKNOWN_UNIT,
 * INVALID_OPERATION (e.g. sin of a mass) or DIMENSION_MISMATCH (unlike dimensions inside a sum or min/max).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ValidationResult(
        @JsonProperty("is_balanced") boolean isBalanced,
        @JsonProperty("status") String status,
        @JsonProperty("left_side_reduced") String leftSideReduced,
        @JsonProperty("right_side_reduced") String rightSideReduced,
        @JsonProperty("left_side_dimensions") String leftSideDimensions,
        @JsonProperty("right_side_dimensions") String rightSideDimensions,
        @JsonProperty("feedback") String feedback,
        @JsonProperty("suggestions") List<String> suggestions,
        @JsonProperty("warnings") List<String> warnings) {

    static ValidationResult error(DimensionalException e, List<String> warnings) {
        return new ValidationResult(false, e.kind().name(), null, null, null, null, e.getMessage(), null, warnings);
    }
}
