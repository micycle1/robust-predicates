package com.github.micycle1.robustpredicates.expansion;

import com.github.micycle1.robustpredicates.ExpansionArithmetic;
import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Op;

import java.util.List;

/** Immutable arithmetic and scratch layout shared by the interpreter and source generator. */
public record ExpansionProgram(List<Instruction> instructions, int scratchSize, boolean stageB) {
    public ExpansionProgram {
        instructions = List.copyOf(instructions);
    }

    public enum Kernel {
        CHECK_DIFF, TWO_SUM, TWO_DIFF, TWO_PRODUCT,
        GROW, SCALE, SUM, FAST_SUM, SQUARE, PRODUCT,
        SCALAR_SIGN, GROW_SIGN, SUM_SIGN, PRODUCT_FACTORS, PRODUCT_PAIR_SIGN
    }

    /** Index of the producing instruction, or -1 for an input or constant. */
    public record Operand(Expression expression, int index) {}

    /** Mixed operations put the expansion first, preserving the original subtraction order via reversed(). */
    public record Instruction(Expression node, Kernel kernel, Operand first, Operand second,
                              int start, int capacity) {
        public boolean subtract() {
            return node.op() == Op.DIFFERENCE;
        }

        public boolean reversed() {
            return first.expression() != node.left();
        }

        public boolean zeroEliminate() {
            return ExpansionArithmetic.zeDefault(capacity);
        }
    }
}
