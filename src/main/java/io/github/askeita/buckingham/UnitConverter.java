package io.github.askeita.buckingham;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.askeita.buckingham.DimensionalException.Kind;

/** Converts a value between two units of the same dimension, including the offset temperature scales (degC, degF). */
public final class UnitConverter {
    private UnitConverter() {}

    public static ConversionResult convert(double value, String from, String to) {
        try {
            return doConvert(value, from, to);
        } catch (DimensionalException e) {
            return ConversionResult.error(e);
        } catch (ArithmeticException e) {
            return ConversionResult.error(Analyzer.OVERFLOW);
        }
    }

    private static ConversionResult doConvert(double value, String from, String to) {
        if (Double.isNaN(value) || Double.isInfinite(value)) throw new DimensionalException(Kind.SYNTAX, "'value' must be a finite number.");
        Set<String> ambiguous = new LinkedHashSet<>();
        Unit source = Analyzer.parseUnit("from", from, ambiguous), target = Analyzer.parseUnit("to", to, ambiguous);
        if (!source.dim().equals(target.dim())) {
            throw new DimensionalException(Kind.DIMENSION_MISMATCH, "Cannot convert between different dimensions: '" + from + "' is " + source.dim().describe() + " but '" + to + "' is " + target.dim().describe() + ".");
        }
        if (!ambiguous.isEmpty() || !source.hasScale() || !target.hasScale()) {
            String name = ambiguous.isEmpty() ? "a unit" : "'" + ambiguous.iterator().next() + "'";
            String why = ambiguous.isEmpty() ? null : Units.ambiguity(ambiguous.iterator().next());
            throw new DimensionalException(Kind.INVALID_OPERATION, "The size of " + name + " is ambiguous, so it cannot be converted"
                    + (why == null ? "." : ": " + why + "."));
        }

        Units.Affine a = affine(from, source), b = affine(to, target);
        double factor = a.factor() / b.factor(), offset = (a.offset() - b.offset()) / b.factor();
        double result = value * factor + offset;
        double magnitude = Math.max(Math.abs(value * a.factor() + a.offset()), Math.abs(b.offset())) / b.factor();
        if (Math.abs(result) <= 1e-12 * magnitude) result = 0;
        result = round(result);
        factor = round(factor);
        offset = round(offset);

        List<String> warnings = new ArrayList<>();
        if (offset != 0) {
            warnings.add("Converted as an absolute temperature (scales with different zero points). For a temperature difference multiply by the factor " + text(factor) + " only.");
        }
        Dimension d = source.dim();
        String feedback = text(round(value)) + " " + from.trim() + " = " + text(result) + " " + to.trim()
                + " (result = value * " + text(factor) + (offset == 0 ? "" : offset < 0 ? " - " + text(-offset) : " + " + text(offset)) + ").";
        return new ConversionResult("ok", result, factor, offset == 0 ? null : offset, d.toBracketString(), d.toSiString(), feedback, warnings.isEmpty() ? null : warnings);
    }

    /** The affine description of a unit: an offset scale if the string is exactly one, else a pure scale. */
    private static Units.Affine affine(String unit, Unit parsed) {
        Units.Affine a = Units.affine(unit);
        if (a != null) return a;
        return new Units.Affine(parsed.scale(), 0);
    }

    private static double round(double d) {
        return d == 0 || Double.isNaN(d) || Double.isInfinite(d) ? d : new BigDecimal(d).round(new MathContext(12)).doubleValue();
    }

    private static String text(double d) {
        double a = Math.abs(d);
        return a != 0 && (a < 1e-4 || a >= 1e12) ? Double.toString(d) : BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
    }
}
