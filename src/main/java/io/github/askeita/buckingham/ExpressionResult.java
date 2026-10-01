package io.github.askeita.buckingham;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Payload for the dimensions of a single expression; {@code status} is "ok" or the category of the problem (see {@link ValidationResult}). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExpressionResult(
        @JsonProperty("status") String status,
        @JsonProperty("dimensions") String dimensions,
        @JsonProperty("si_units") String siUnits,
        @JsonProperty("quantity") String quantity,
        @JsonProperty("is_dimensionless") Boolean isDimensionless,
        @JsonProperty("feedback") String feedback,
        @JsonProperty("warnings") List<String> warnings) {

    static ExpressionResult error(DimensionalException e, List<String> warnings) {
        return new ExpressionResult(e.kind().name(), null, null, null, null, e.getMessage(), warnings);
    }
}
