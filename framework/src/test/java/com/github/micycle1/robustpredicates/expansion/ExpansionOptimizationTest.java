package com.github.micycle1.robustpredicates.expansion;

import com.github.micycle1.robustpredicates.expr.ExpressionParser;
import com.github.micycle1.robustpredicates.filter.Sign;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        // Previously 50,304 doubles. No final slice and two 16-component squares.
        assertEquals(13728, full.scratchSize());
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
