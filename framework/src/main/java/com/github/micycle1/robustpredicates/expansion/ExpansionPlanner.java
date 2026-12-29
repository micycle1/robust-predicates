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

/** Select expansion kernels once, in deduplicated dependency order. */
public final class ExpansionPlanner {
    private ExpansionPlanner() {}

    public static ExpansionProgram plan(Expression root, boolean stageB) {
        if (root.isLeaf()) throw new IllegalArgumentException("root must not be a leaf");
        ExpansionSizes sizes = new ExpansionSizes(stageB);
        List<Instruction> instructions = new ArrayList<>();
        Map<Expression, Operand> operands = new IdentityHashMap<>();
        int offset = 0;
        for (Expression node : EvaluationPlan.of(root).nodes()) {
            operands.put(node, new Operand(node, node.isLeaf() ? -1 : instructions.size()));
            if (node.isLeaf()) continue;
            Operand left = operands.get(node.left()), right = operands.get(node.right());
            boolean sign = node == root && (node.op() == Op.SUM || node.op() == Op.DIFFERENCE);
            Kernel kernel = select(node, stageB, sign, sizes);
            boolean swap = node.left().isLeaf() && !node.right().isLeaf();
            int capacity = sign ? 0 : sizes.sizeOf(node);
            instructions.add(new Instruction(node, kernel, swap ? right : left, swap ? left : right,
                    offset, capacity));
            offset = Math.addExact(offset, capacity);
        }
        return new ExpansionProgram(instructions, offset, stageB);
    }

    private static Kernel select(Expression node, boolean stageB, boolean sign, ExpansionSizes sizes) {
        Expression left = node.left(), right = node.right();
        boolean scalarPair = left.isLeaf() && right.isLeaf();
        boolean mixed = left.isLeaf() != right.isLeaf();
        return switch (node.op()) {
            case SUM, DIFFERENCE -> {
                if (stageB && scalarPair && node.op() == Op.DIFFERENCE) yield Kernel.CHECK_DIFF;
                if (sign) yield scalarPair ? Kernel.SCALAR_SIGN : mixed ? Kernel.GROW_SIGN : Kernel.SUM_SIGN;
                if (scalarPair) yield node.op() == Op.SUM ? Kernel.TWO_SUM : Kernel.TWO_DIFF;
                if (mixed) yield Kernel.GROW;
                yield sizes.sizeOf(left) > 2 && sizes.sizeOf(right) > 2 ? Kernel.FAST_SUM : Kernel.SUM;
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
