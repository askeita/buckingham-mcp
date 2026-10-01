package io.github.askeita.buckingham;

import java.util.ArrayList;
import java.util.List;

import io.github.askeita.buckingham.DimensionalException.Kind;

/**
 * Recursive-descent parser shared by equations and unit strings.
 * Grammar: expr = term (('+'|'-') term)*; term = unary (('*'|'/'|'·'|implicit) unary)*;
 * unary = ('-'|'+') unary | power; power = atom (('^'|'**') unary)?; atom = number | name | name '(' args ')' | '(' expr ')'.
 */
final class Parser {
    static final int MAX_LENGTH = 2000;
    private static final int MAX_DEPTH = 100;
    private static final int MAX_ORDER = 6;
    private final String src;
    private int pos;
    private int depth;

    private Parser(String src) { this.src = src; }

    static Node parse(String text) {
        if (text.length() > MAX_LENGTH) throw new DimensionalException(Kind.SYNTAX, "Expression is too long (max " + MAX_LENGTH + " characters).");
        Parser p = new Parser(text);
        Node n = p.expr();
        p.skipWs();
        if (p.pos < p.src.length()) throw p.error("unexpected '" + p.src.charAt(p.pos) + "'");
        return n;
    }

    private Node expr() {
        Node left = term();
        while (true) {
            skipWs();
            char c = peek();
            if (c != '+' && c != '-') return left;
            pos++;
            left = new Node.Bin(c, left, term());
        }
    }

    private Node term() {
        Node left = unary();
        while (true) {
            skipWs();
            char c = peek();
            if (c == '*' && peekAt(1) != '*') { pos++; left = new Node.Bin('*', left, unary()); }
            else if (c == '/') { pos++; left = new Node.Bin('/', left, unary()); }
            else if (c == '·' || c == '×' || c == '⋅') { pos++; left = new Node.Bin('*', left, unary()); }
            else if (startsOperand(c)) left = new Node.Bin('*', left, unary()); // implicit multiplication: "2x", "m s"
            else return left;
        }
    }

    private boolean startsOperand(char c) {
        return Character.isLetter(c) || c == '_' || c == '(' || Character.isDigit(c) || c == '.';
    }

    private Node unary() {
        if (++depth > MAX_DEPTH) throw error("expression is nested too deeply");
        try {
            return unaryInner();
        } finally {
            depth--;
        }
    }

    private Node unaryInner() {
        skipWs();
        char c = peek();
        if (c == '-') { pos++; return new Node.Neg(unary()); }
        if (c == '+') { pos++; return unary(); }
        return power();
    }

    private Node power() {
        Node base = atom();
        skipWs();
        if (peek() == '^' || (peek() == '*' && peekAt(1) == '*')) {
            pos += peek() == '^' ? 1 : 2;
            return new Node.Bin('^', base, unary()); // right-associative, allows 2^-1
        }
        if (peek() == '²' || peek() == '³') { // unicode superscripts
            char s = src.charAt(pos++);
            return new Node.Bin('^', base, new Node.Num(s == '²' ? 2 : 3));
        }
        return base;
    }

    private Node atom() {
        skipWs();
        char c = peek();
        if (c == '(') {
            pos++;
            Node n = expr();
            skipWs();
            if (peek() != ')') throw error("missing ')'");
            pos++;
            return n;
        }
        if (Character.isDigit(c) || c == '.') return number();
        if (Character.isLetter(c) || c == '_' || c == '%' || c == '°') return nameOrCall();
        if (c == 0) throw error("unexpected end of expression");
        throw error("unexpected '" + c + "'");
    }

    private Node number() {
        int start = pos;
        while (Character.isDigit(peek()) || peek() == '.') pos++;
        if ((peek() == 'e' || peek() == 'E')) { // exponent only when followed by digits, so "2e" stays 2*e
            int save = pos++;
            if (peek() == '+' || peek() == '-') pos++;
            if (Character.isDigit(peek())) while (Character.isDigit(peek())) pos++;
            else pos = save;
        }
        try {
            return new Node.Num(Double.parseDouble(src.substring(start, pos)));
        } catch (NumberFormatException e) {
            throw error("invalid number '" + src.substring(start, pos) + "'");
        }
    }

    private Node nameOrCall() {
        int start = pos;
        pos++;
        while (Character.isLetterOrDigit(peek()) || peek() == '_' || peek() == '°') pos++;
        String name = src.substring(start, pos);
        if (peek() != '(') return new Node.Var(name);
        pos++;
        List<Node> args = new ArrayList<>();
        skipWs();
        if (peek() == ')') { pos++; return build(name, args); }
        while (true) {
            args.add(expr());
            skipWs();
            if (peek() == ',') { pos++; continue; }
            if (peek() == ')') { pos++; return build(name, args); }
            throw error("expected ',' or ')' in call to " + name);
        }
    }

    /** Turns calculus calls into dedicated nodes; every other call stays a plain function call. */
    private Node build(String name, List<Node> args) {
        switch (name.toLowerCase()) {
            case "diff", "derivative", "deriv", "partial" -> {
                if (args.size() < 2 || args.size() > 3) throw error(name + " expects (expression, variable[, order])");
                int order = 1;
                if (args.size() == 3) {
                    if (!(args.get(2) instanceof Node.Num n) || n.value() != Math.rint(n.value()) || n.value() < 1 || n.value() > MAX_ORDER) {
                        throw error("the order of " + name + " must be an integer between 1 and " + MAX_ORDER);
                    }
                    order = (int) n.value();
                }
                return new Node.Deriv(args.get(0), args.get(1), order);
            }
            case "dot", "ddot" -> {
                if (args.size() != 1) throw error(name + " expects one argument");
                return new Node.Deriv(args.get(0), null, name.equalsIgnoreCase("ddot") ? 2 : 1);
            }
            case "integral", "integrate", "int" -> {
                if (args.size() != 2 && args.size() != 4) throw error(name + " expects (expression, variable) or (expression, variable, from, to)");
                return new Node.Integral(args.get(0), args.get(1), args.size() == 4 ? args.get(2) : null, args.size() == 4 ? args.get(3) : null);
            }
            case "sum" -> {
                if (args.size() != 4 || !(args.get(1) instanceof Node.Var index)) throw error("sum expects (expression, index, from, to) with a plain index name");
                return new Node.Sum(args.get(0), index.name(), args.get(2), args.get(3));
            }
            default -> { return new Node.Call(name, args); }
        }
    }

    private void skipWs() { while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) pos++; }
    private char peek() { return peekAt(0); }
    private char peekAt(int k) { return pos + k < src.length() ? src.charAt(pos + k) : 0; }

    private DimensionalException error(String msg) {
        return new DimensionalException(Kind.SYNTAX, "Syntax error at position " + pos + " in \"" + src + "\": " + msg + ".");
    }
}
