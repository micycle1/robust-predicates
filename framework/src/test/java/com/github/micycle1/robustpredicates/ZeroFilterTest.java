package com.github.micycle1.robustpredicates;

import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Expressions;
import com.github.micycle1.robustpredicates.filter.Sign;
import com.github.micycle1.robustpredicates.filter.StagedPredicate;
import com.github.micycle1.robustpredicates.filter.ZeroFilter;
import com.github.micycle1.robustpredicates.predicates.RobustPredicatesInterpreted;
import com.github.micycle1.robustpredicates.reference.BigDecimalReference;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZeroFilterTest {
    @Test
    void leafAndCompositeRules() {
        Expression x = Expression.arg(1), y = Expression.arg(2);
        Expression sum = Expression.sum(x, y);
        var square = new ZeroFilter(Expression.product(sum, sum));
        assertEquals(0, square.apply(new double[]{2, -2}));
        assertEquals(Sign.UNCERTAIN, square.apply(new double[]{Double.MIN_VALUE, 0}));
        assertEquals(0, new ZeroFilter(Expression.product(x, y)).apply(new double[]{-0.0, 1}));
        assertEquals(0, new ZeroFilter(Expression.diff(x, Expression.constant(3))).apply(new double[]{3}));
        // A genuine zero from cancellation is left to the expansion stages.
        double[] line = {0, 0, 1, 1, 2, 2};
        assertEquals(Sign.UNCERTAIN, new ZeroFilter(Expressions.ORIENT2D).apply(line));
        assertEquals(0, RobustPredicatesInterpreted.ORIENT2D.apply(line));
    }

    @Test
    void gridCertificatesAgreeWithExactArithmetic() {
        check(6, RobustPredicatesInterpreted.ORIENT2D, BigDecimalReference::orient2d,
                a -> RobustPredicates.orient2dZero(a[0], a[1], a[2], a[3], a[4], a[5]));
        check(12, RobustPredicatesInterpreted.ORIENT3D, BigDecimalReference::orient3d,
                a -> RobustPredicates.orient3dZero(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11]));
        check(6, RobustPredicatesInterpreted.DIAMETRAL_CIRCLE_2D, BigDecimalReference::diametralCircle2d,
                a -> RobustPredicates.diametralCircle2dZero(a[0], a[1], a[2], a[3], a[4], a[5]));
        check(8, RobustPredicatesInterpreted.INCIRCLE, BigDecimalReference::incircle,
                a -> RobustPredicates.incircleZero(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7]));
        check(15, RobustPredicatesInterpreted.INSPHERE, BigDecimalReference::insphere,
                a -> RobustPredicates.insphereZero(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11], a[12], a[13], a[14]));
    }

    private void check(int count, StagedPredicate chain, ToIntFunction<double[]> oracle,
                       Predicate<double[]> generated) {
        Random random = new Random(2026);
        int hits = 0;
        for (int i = 0; i < 500; i++) {
            double[] args = new double[count];
            if (i != 0) {
                for (int j = 0; j < count; j++) args[j] = random.nextInt(3) - 1;
            }
            int sign = chain.applyStage(1, args);
            assertEquals(generated.test(args) ? 0 : Sign.UNCERTAIN, sign);
            if (sign == 0) {
                assertEquals(0, oracle.applyAsInt(args));
                assertEquals(Sign.UNCERTAIN, chain.applyStage(0, args));
                hits++;
            }
        }
        assertTrue(hits > 0 && hits < 500);
    }
}
