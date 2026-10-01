package io.github.askeita.buckingham;

import java.util.List;

/** Expression tree produced by {@link Parser}. */
sealed interface Node {
    record Num(double value) implements Node {}
    record Var(String name) implements Node {}
    record Neg(Node arg) implements Node {}
    record Bin(char op, Node left, Node right) implements Node {}
    record Call(String name, List<Node> args) implements Node {}
    /** d^order(body)/d(wrt)^order; {@code wrt == null} means the time derivative (dot notation). */
    record Deriv(Node body, Node wrt, int order) implements Node {}
    /** Integral of body over variable; {@code from}/{@code to} are null for an indefinite integral. */
    record Integral(Node body, Node variable, Node from, Node to) implements Node {}
    /** Sum of body over an index that is dimensionless inside the body. */
    record Sum(Node body, String index, Node from, Node to) implements Node {}
}
