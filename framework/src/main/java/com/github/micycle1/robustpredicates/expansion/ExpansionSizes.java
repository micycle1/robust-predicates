package com.github.micycle1.robustpredicates.expansion;

import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Op;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Worst-case expansion component counts per expression node.
 *
 * <p>Leaf: 1. Sum: {@code l + r}. Difference: {@code l + r}, except a
 * leaf-minus-leaf difference in stage B mode is assumed exact and has size 1.
 * Product: {@code 2*l*r}, except a square of length n needs n*(n+1)
 * components (one two-component product per triangular entry).
 */
public final class ExpansionSizes {

    private final Map<Expression, Integer> cache = new IdentityHashMap<>();
    private final boolean stageB;

    public ExpansionSizes(boolean stageB) {
        this.stageB = stageB;
    }

    public int sizeOf(Expression e) {
        Integer cached = cache.get(e);
        if (cached != null) {
            return cached;
        }
        int size = compute(e);
        cache.put(e, size);
        return size;
    }

    private int compute(Expression e) {
        if (e.isLeaf()) {
            return 1;
        }
        return switch (e.op()) {
            case SUM -> Math.addExact(sizeOf(e.left()), sizeOf(e.right()));
            case DIFFERENCE -> stageB && e.left().isLeaf() && e.right().isLeaf()
                    ? 1
                    : Math.addExact(sizeOf(e.left()), sizeOf(e.right()));
            case PRODUCT -> {
                int l = sizeOf(e.left());
                int r = sizeOf(e.right());
                yield e.left() == e.right() ? Math.multiplyExact(l, l + 1)
                        : Math.multiplyExact(2, Math.multiplyExact(l, r));
            }
            default -> throw new IllegalArgumentException(
                    "unsupported operator in exact expression: " + e.op());
        };
    }
}
