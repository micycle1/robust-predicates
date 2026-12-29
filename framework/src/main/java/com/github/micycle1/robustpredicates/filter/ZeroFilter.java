package com.github.micycle1.robustpredicates.filter;

import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Op;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Sufficient conditions for exact zero on finite inputs (Definition 6).
 * Only leaves are compared. A rounded intermediate may vanish through underflow.
 */
public final class ZeroFilter implements Stage {
    /** A consumer of the zero-test DAG, either an interpreter or a source emitter. */
    public interface Rules<T> {
        T equal(Expression left, Expression right, boolean negateRight);
        T both(T left, T right);
        T either(T left, T right);
    }

    @FunctionalInterface
    private interface Test {
        boolean matches(double[] args);
    }

    private final Test root;

    public ZeroFilter(Expression expression) {
        root = derive(expression, new Rules<Test>() {
            public Test equal(Expression left, Expression right, boolean negateRight) {
                return args -> value(left, args) == (negateRight ? -value(right, args) : value(right, args));
            }

            public Test both(Test left, Test right) {
                return args -> left.matches(args) && right.matches(args);
            }

            public Test either(Test left, Test right) {
                return args -> left.matches(args) || right.matches(args);
            }
        });
    }

    private static double value(Expression leaf, double[] args) {
        return leaf.op() == Op.CONSTANT ? leaf.value() : args[leaf.argN() - 1];
    }

    @Override
    public int apply(double[] args) {
        return root.matches(args) ? 0 : Sign.UNCERTAIN;
    }

    public static <T> T derive(Expression expression, Rules<T> rules) {
        return derive(expression, rules, new IdentityHashMap<>());
    }

    private static <T> T derive(Expression e, Rules<T> rules, Map<Expression, T> memo) {
        T cached = memo.get(e);
        if (cached != null) return cached;
        Expression l = e.left(), r = e.right();
        T result = switch (e.op()) {
            case CONSTANT, ARGUMENT -> rules.equal(e, Expression.constant(0), false);
            case DIFFERENCE, SUM -> {
                if (l.isLeaf() && r.isLeaf()) yield rules.equal(l, r, e.op() == Op.SUM);
                T left = derive(l, rules, memo);
                yield l == r ? left : rules.both(left, derive(r, rules, memo));
            }
            case PRODUCT -> {
                T left = derive(l, rules, memo);
                yield l == r ? left : rules.either(left, derive(r, rules, memo));
            }
            default -> throw new IllegalArgumentException("unsupported zero-filter operation " + e.op());
        };
        memo.put(e, result);
        return result;
    }
}
