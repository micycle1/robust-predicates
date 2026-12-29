package com.github.micycle1.robustpredicates.expansion;

import com.github.micycle1.robustpredicates.ExpansionArithmetic;
import com.github.micycle1.robustpredicates.expr.Expressions;
import com.github.micycle1.robustpredicates.expr.ExpressionParser;
import com.github.micycle1.robustpredicates.filter.Sign;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpansionOptimizationTest {
    @Test
    void scalarAndMixedRoots() {
        var args = List.of("a", "b", "c");
        var values = new double[]{1, 0x1p-70, 1};
        for (boolean stageB : new boolean[]{false, true}) {
            for (String body : List.of("a + b - c", "(a - c) + b", "b + (a - c)")) {
                var expr = ExpressionParser.parse(body, args);
                assertEquals(1, new ExpansionEvaluator(expr, stageB).evaluateSign(values));
            }
            // b - c has a nonzero tail and must defer in stage B.
            var inexact = ExpressionParser.parse("a + (b - c)", args);
            assertEquals(stageB ? Sign.UNCERTAIN : 1,
                    new ExpansionEvaluator(inexact, stageB).evaluateSign(values));
            var reversed = ExpressionParser.parse("c - (a + b)", args);
            assertEquals(-1, new ExpansionEvaluator(reversed, stageB).evaluateSign(values));
            var difference = new ExpansionEvaluator(ExpressionParser.parse("a - b", args), stageB);
            assertEquals(0, difference.scratchSize());
            assertEquals(stageB ? Sign.UNCERTAIN : 1, difference.evaluateSign(values));
            assertEquals(0, difference.evaluateSign(new double[]{1, 1, 0}));
        }
    }

    @Test
    void scalarProductsNeedNoStageBStorage() {
        assertEquals(0, new ExpansionEvaluator(Expressions.ORIENT2D, true).scratchSize());
        assertEquals(0, new ExpansionEvaluator(Expressions.DIAMETRAL_CIRCLE_2D, true).scratchSize());
        double a = Math.nextUp(1.0), b = 1 - Math.ulp(1.0);
        assertEquals(1, a * b);
        // Exact product is 1 - 2^-104. Only the residual distinguishes it from 1.
        assertEquals(-1, ExpansionArithmetic.productPairSign(a, b, 1, 1, true));
        assertEquals(1, ExpansionArithmetic.productPairSign(1, 1, -a, b, false));
        assertEquals(0, ExpansionArithmetic.productPairSign(0, 1, -0.0, 2, true));
        assertEquals(Sign.UNCERTAIN, ExpansionArithmetic.productPairSign(
                Double.MIN_NORMAL, Double.MIN_NORMAL, 0, 1, true));
        assertEquals(Sign.UNCERTAIN, ExpansionArithmetic.productPairSign(
                Double.MAX_VALUE, 2, Double.MAX_VALUE, 3, true));
    }

    @Test
    void checkedScalarsKeepOperandOrder() {
        var names = List.of("a", "b", "c");
        double[] args = {5, 3, 2};
        for (String body : List.of("(a-b) - b*c", "(a-b) - (a-c)", "(a-b) - (b-c) * a",
                "((a-b) - b*c) * (a-c) + c", "(b-c) * (a-b) - (a-c) * b")) {
            var expr = ExpressionParser.parse(body, names);
            assertEquals(-1, new ExpansionEvaluator(expr, true).evaluateSign(args), body);
        }
    }

    @Test
    void liveExpansionsNeverAlias() {
        for (var spec : Expressions.SPECS) {
            for (boolean reduced : new boolean[]{false, true}) {
                checkLayout(ExpansionPlanner.plan(spec.expression(), reduced));
            }
        }
        assertEquals(49088, new ExpansionEvaluator(Expressions.INSPHERE, false).scratchSize());
    }

    private static void checkLayout(ExpansionProgram program) {
        var steps = program.instructions();
        int peak = 0;
        for (int i = 0; i < steps.size(); i++) {
            var producer = steps.get(i);
            if (producer.capacity() == 0) continue;
            int end = producer.start() + producer.capacity();
            peak = Math.max(peak, end);
            // Find the final consumer from the original DAG, independently of planned operand order.
            int last = i;
            for (int j = i + 1; j < steps.size(); j++) {
                var node = steps.get(j).node();
                if (node.left() == producer.node() || node.right() == producer.node()) last = j;
            }
            for (int j = i + 1; j <= last; j++) {
                var other = steps.get(j);
                assertTrue(other.capacity() == 0 || end <= other.start()
                        || other.start() + other.capacity() <= producer.start(),
                        "live slices overlap at instructions " + i + " and " + j);
            }
        }
        assertEquals(peak, program.scratchSize());
    }

    @Test
    void degreeSixDistanceComparison() {
        var expr = ExpressionParser.parse("""
                ux = bx - ax
                uy = by - ay
                vx = dx - cx
                vy = dy - cy
                h = det2(ux, uy, px - ax, py - ay)
                k = det2(vx, vy, px - cx, py - cy)
                h * h * sumSq(vx, vy) - k * k * sumSq(ux, uy)
                """, List.of("px", "py", "ax", "ay", "bx", "by", "cx", "cy", "dx", "dy"));
        var full = new ExpansionEvaluator(expr, false);
        var reduced = new ExpansionEvaluator(expr, true);
        // Sign-only sums and triangular squaring alone needed 13,728 doubles.
        assertTrue(full.scratchSize() < 13728);
        checkLayout(ExpansionPlanner.plan(expr, false));
        checkLayout(ExpansionPlanner.plan(expr, true));
        Random random = new Random(153);
        for (int i = 0; i < 500; i++) {
            double[] p = random.doubles(10, -1, 1).toArray();
            if (i % 3 != 0) {
                System.arraycopy(p, 2, p, 6, 4);
                if (i % 3 == 1) p[6] = Math.nextUp(p[6]);
            }
            int expected = term(p, 2, 6).compareTo(term(p, 6, 2));
            assertEquals(expected, full.evaluateSign(p));
            int filtered = reduced.evaluateSign(p);
            if (filtered != Sign.UNCERTAIN) assertEquals(expected, filtered);
        }
    }

    private static BigDecimal term(double[] p, int a, int b) {
        var cross = diff(p, a + 2, a).multiply(diff(p, 1, a + 1))
                .subtract(diff(p, a + 3, a + 1).multiply(diff(p, 0, a)));
        var norm = diff(p, b + 2, b).pow(2).add(diff(p, b + 3, b + 1).pow(2));
        return cross.pow(2).multiply(norm);
    }

    private static BigDecimal diff(double[] p, int i, int j) {
        return new BigDecimal(p[i]).subtract(new BigDecimal(p[j]));
    }
}
