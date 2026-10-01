package io.github.askeita.buckingham;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Payload of a unit conversion: {@code result = value * factor + offset} (the offset only exists between temperature scales such as degC and K).
 * {@code status} is "ok" or the category of the problem (see {@link ValidationResult}).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ConversionResult(
        @JsonProperty("status") String status,
        @JsonProperty("result") Double result,
        @JsonProperty("factor") Double factor,
        @JsonProperty("offset") Double offset,
        @JsonProperty("dimensions") String dimensions,
        @JsonProperty("si_units") String siUnits,
        @JsonProperty("feedback") String feedback,
        @JsonProperty("warnings") List<String> warnings) {

    static ConversionResult error(DimensionalException e) {
        return new ConversionResult(e.kind().name(), null, null, null, null, null, e.getMessage(), null);
    }
}
