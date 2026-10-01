package io.github.askeita.buckingham;

/** A user-facing problem found while analysing an equation; {@code kind} is a stable machine-readable category. */
public class DimensionalException extends RuntimeException {
    public enum Kind { SYNTAX, UNKNOWN_VARIABLE, UNKNOWN_UNIT, INVALID_OPERATION, DIMENSION_MISMATCH }

    private final Kind kind;

    public DimensionalException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
