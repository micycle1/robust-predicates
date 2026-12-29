package com.github.micycle1.robustpredicates.expansion;

import com.github.micycle1.robustpredicates.expansion.ExpansionProgram.Instruction;
import com.github.micycle1.robustpredicates.expansion.ExpansionProgram.Kernel;
import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Op;
import com.github.micycle1.robustpredicates.filter.Sign;

import java.util.List;

import static com.github.micycle1.robustpredicates.ExpansionArithmetic.expansionSquare;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.expansionSum;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.expansionSumSign;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.expansionTimes;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.fastExpansionSum;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.growExpansion;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.growExpansionSign;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.productPairSign;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.scaleExpansion;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.signOf;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.twoDiff;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.twoDiffTail;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.twoProduct;
import static com.github.micycle1.robustpredicates.ExpansionArithmetic.twoSum;

/**
 * Exact sign evaluation of an expression via expansion arithmetic — the
 * evaluation core shared by {@link StageB} and {@link StageD}.
 *
 * <p>All per-expression planning (deduplicated post-order, per-node sizes and
 * buffer offsets, zero-elimination and fast-sum policy decisions) happens once
 * at construction; {@link #evaluateSign} allocates one scratch buffer per call
 * and is therefore thread-safe.
 *
 * <p>In stage B mode every leaf-minus-leaf difference is assumed to be exact
 * (expansion size 1); before the main evaluation the rounding tail of each such
 * difference is checked and {@link Sign#UNCERTAIN} is returned if any is
 * nonzero. Stage D mode never returns {@link Sign#UNCERTAIN}.
 */
public final class ExpansionEvaluator {

    private final ExpansionProgram program;

    public ExpansionEvaluator(Expression root, boolean stageB) {
        program = ExpansionPlanner.plan(root, stageB);
    }

    public int scratchSize() {
        return program.scratchSize();
    }

    /** Diagnostic snapshot retained for callers of the original planning API. */
    public record Plan(List<Expression> evals, int[] sizes, int[] starts, boolean[] ze,
                       boolean[] leafDiff, int totalSize, int rootIndex) {
    }

    public Plan plan() {
        List<Instruction> steps = program.instructions();
        int n = steps.size();
        int[] sizes = new int[n], starts = new int[n];
        boolean[] ze = new boolean[n], leafDiff = new boolean[n];
        for (int i = 0; i < n; i++) {
            Instruction step = steps.get(i);
            sizes[i] = step.capacity();
            starts[i] = step.start();
            ze[i] = step.zeroEliminate();
            Expression node = step.node();
            leafDiff[i] = node.op() == Op.DIFFERENCE && node.left().isLeaf() && node.right().isLeaf();
        }
        return new Plan(steps.stream().map(Instruction::node).toList(), sizes, starts, ze,
                leafDiff, scratchSize(), n - 1);
    }

    /** Stage B checks the tails before allocating any expansion storage. */
    public int evaluateSign(double[] args) {
        List<Instruction> steps = program.instructions();
        int root = steps.size() - 1;
        if (program.stageB()) {
            for (int i = 0; i <= root; i++) {
                Instruction step = steps.get(i);
                if (step.kernel() != Kernel.CHECK_DIFF) continue;
                double l = leafValue(step.node().left(), args);
                double r = leafValue(step.node().right(), args);
                double x = l - r;
                if (twoDiffTail(l, r, x) != 0.0) return Sign.UNCERTAIN;
                if (i == root) return (int) Math.signum(x);
            }
        }

        double[] buf = scratchSize() == 0 ? null : new double[scratchSize()];
        int[] ends = scratchSize() == 0 ? null : new int[steps.size()];
        for (int i = 0; i <= root; i++) {
            Instruction step = steps.get(i);
            Expression a = step.first().expression(), b = step.second().expression();
            int l = step.first().index(), r = step.second().index();
            int ls = l < 0 ? 0 : steps.get(l).start();
            int rs = r < 0 ? 0 : steps.get(r).start();
            int out = step.start();
            boolean ze = step.zeroEliminate(), minus = step.subtract();
            switch (step.kernel()) {
                case CHECK_DIFF, PRODUCT_FACTORS -> { /* Scalar operands have no slice. */ }
                case PRODUCT_PAIR_SIGN -> {
                    return productPairSign(scalar(a.left(), args), scalar(a.right(), args),
                            scalar(b.left(), args), scalar(b.right(), args), minus);
                }
                case TWO_SUM -> ends[i] = twoSum(scalar(a, args), scalar(b, args), buf, out, ze);
                case TWO_DIFF -> ends[i] = twoDiff(scalar(a, args), scalar(b, args), buf, out, ze);
                case TWO_PRODUCT -> ends[i] = twoProduct(scalar(a, args), scalar(b, args), buf, out, ze);
                case GROW -> ends[i] = growExpansion(buf, ls, ends[l], scalar(b, args), buf, out,
                        minus && step.reversed(), minus && !step.reversed(), ze);
                case SCALE -> ends[i] = scaleExpansion(buf, ls, ends[l], scalar(b, args), buf, out, ze);
                case SUM -> ends[i] = expansionSum(buf, ls, ends[l], buf, rs, ends[r], buf, out, false, minus, ze);
                case FAST_SUM -> ends[i] = fastExpansionSum(buf, ls, ends[l], buf, rs, ends[r],
                        buf, out, false, minus, ze);
                case SQUARE -> ends[i] = expansionSquare(buf, ls, ends[l], buf, out, ze);
                case PRODUCT -> ends[i] = expansionTimes(buf, ls, ends[l], buf, rs, ends[r], buf, out, ze);
                case SCALAR_SIGN -> {
                    double x = scalar(a, args), y = scalar(b, args);
                    return (int) Math.signum(minus ? x - y : x + y);
                }
                case GROW_SIGN -> {
                    double x = scalar(b, args);
                    int sign = growExpansionSign(buf, ls, ends[l], minus ? -x : x);
                    return minus && step.reversed() ? -sign : sign;
                }
                case SUM_SIGN -> {
                    return expansionSumSign(buf, ls, ends[l], buf, rs, ends[r], minus);
                }
            }
        }
        return signOf(buf, steps.get(root).start(), ends[root]);
    }

    /** A non-leaf scalar is a subtraction certified by the Stage B prepass. */
    private static double scalar(Expression e, double[] args) {
        return e.isLeaf() ? leafValue(e, args) : leafValue(e.left(), args) - leafValue(e.right(), args);
    }

    private static double leafValue(Expression leaf, double[] args) {
        return leaf.op() == Op.ARGUMENT ? args[leaf.argN() - 1] : leaf.value();
    }
}
