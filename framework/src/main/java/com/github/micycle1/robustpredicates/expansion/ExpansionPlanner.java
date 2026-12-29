package com.github.micycle1.robustpredicates.expansion;

import com.github.micycle1.robustpredicates.expansion.ExpansionProgram.Instruction;
import com.github.micycle1.robustpredicates.expansion.ExpansionProgram.Kernel;
import com.github.micycle1.robustpredicates.expansion.ExpansionProgram.Operand;
import com.github.micycle1.robustpredicates.expr.EvaluationPlan;
import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Op;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Select expansion kernels once, in deduplicated dependency order. */
public final class ExpansionPlanner {
    private ExpansionPlanner() {}

    public static ExpansionProgram plan(Expression root, boolean stageB) {
        if (root.isLeaf()) throw new IllegalArgumentException("root must not be a leaf");
        ExpansionSizes sizes = new ExpansionSizes(stageB);
        List<Instruction> instructions = new ArrayList<>();
        Map<Expression, Operand> operands = new IdentityHashMap<>();
        boolean pair = stageB && (root.op() == Op.SUM || root.op() == Op.DIFFERENCE)
                && scalarProduct(root.left(), sizes) && scalarProduct(root.right(), sizes);
        List<Expression> order = EvaluationPlan.of(root).nodes();
        Map<Expression, Expression> lastUse = new IdentityHashMap<>();
        for (Expression node : order) {
            if (node.isLeaf()) continue;
            lastUse.put(node.left(), node);
            lastUse.put(node.right(), node);
        }

        Scratch scratch = new Scratch();
        for (Expression node : order) {
            operands.put(node, new Operand(node, node.isLeaf() ? -1 : instructions.size()));
            if (node.isLeaf()) continue;
            Operand left = operands.get(node.left()), right = operands.get(node.right());
            boolean sign = node == root && (node.op() == Op.SUM || node.op() == Op.DIFFERENCE);
            Kernel kernel = select(node, stageB, sign, sizes);
            // A two-product sign consumes the four factors directly, including
            // the case where both products refer to the same DAG node.
            if (pair && node == root) kernel = Kernel.PRODUCT_PAIR_SIGN;
            else if (pair && node.op() == Op.PRODUCT) kernel = Kernel.PRODUCT_FACTORS;
            boolean swap = sizes.sizeOf(node.left()) == 1 && sizes.sizeOf(node.right()) != 1;
            int capacity = sign || pair || kernel == Kernel.CHECK_DIFF ? 0 : sizes.sizeOf(node);
            // Inputs must survive through the instruction, including shared squares.
            int start = scratch.reserve(capacity);
            instructions.add(new Instruction(node, kernel, swap ? right : left, swap ? left : right,
                    start, capacity));
            if (left.index() >= 0 && lastUse.get(node.left()) == node) {
                scratch.release(instructions.get(left.index()));
            }
            if (right != left && right.index() >= 0 && lastUse.get(node.right()) == node) {
                scratch.release(instructions.get(right.index()));
            }
        }
        return new ExpansionProgram(instructions, scratch.peak, stageB);
    }

    /** Best fit among gaps between live slices. Releasing a slice implicitly coalesces gaps. */
    private static final class Scratch {
        private final TreeMap<Integer, Integer> live = new TreeMap<>();
        private int peak;

        int reserve(int capacity) {
            if (capacity == 0) return 0;
            int start = -1, best = Integer.MAX_VALUE, previousEnd = 0;
            for (var slice : live.entrySet()) {
                int gap = slice.getKey() - previousEnd;
                if (gap >= capacity && gap < best) {
                    start = previousEnd;
                    best = gap;
                }
                previousEnd = slice.getValue();
            }
            if (start < 0) start = previousEnd;
            int end = Math.addExact(start, capacity);
            live.put(start, end);
            peak = Math.max(peak, end);
            return start;
        }

        void release(Instruction step) {
            if (step.capacity() > 0) live.remove(step.start());
        }

    }

    private static boolean scalarProduct(Expression e, ExpansionSizes sizes) {
        return e.op() == Op.PRODUCT && sizes.sizeOf(e.left()) == 1 && sizes.sizeOf(e.right()) == 1;
    }

    private static Kernel select(Expression node, boolean stageB, boolean sign, ExpansionSizes sizes) {
        Expression left = node.left(), right = node.right();
        if (node.op() != Op.SUM && node.op() != Op.DIFFERENCE && node.op() != Op.PRODUCT) {
            throw new IllegalArgumentException("unsupported expansion operator " + node.op());
        }
        int l = sizes.sizeOf(left), r = sizes.sizeOf(right);
        boolean scalarPair = l == 1 && r == 1;
        boolean mixed = (l == 1) != (r == 1);
        return switch (node.op()) {
            case SUM, DIFFERENCE -> {
                if (stageB && left.isLeaf() && right.isLeaf() && node.op() == Op.DIFFERENCE) yield Kernel.CHECK_DIFF;
                if (sign) yield scalarPair ? Kernel.SCALAR_SIGN : mixed ? Kernel.GROW_SIGN : Kernel.SUM_SIGN;
                if (scalarPair) yield node.op() == Op.SUM ? Kernel.TWO_SUM : Kernel.TWO_DIFF;
                if (mixed) yield Kernel.GROW;
                yield l > 2 && r > 2 ? Kernel.FAST_SUM : Kernel.SUM;
            }
            case PRODUCT -> {
                if (scalarPair) yield Kernel.TWO_PRODUCT;
                if (mixed) yield Kernel.SCALE;
                yield left == right ? Kernel.SQUARE : Kernel.PRODUCT;
            }
            default -> throw new IllegalArgumentException("unsupported expansion operator " + node.op());
        };
    }
}
