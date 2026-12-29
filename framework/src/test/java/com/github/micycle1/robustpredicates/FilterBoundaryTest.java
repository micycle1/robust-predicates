package com.github.micycle1.robustpredicates;

import com.github.micycle1.robustpredicates.expansion.StageB;
import com.github.micycle1.robustpredicates.expansion.StageD;
import com.github.micycle1.robustpredicates.expr.Expressions;
import com.github.micycle1.robustpredicates.filter.SemiStaticFilter;
import com.github.micycle1.robustpredicates.filter.Sign;
import com.github.micycle1.robustpredicates.reference.BigDecimalReference;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FilterBoundaryTest {
    @Test
    void tinyProductsOnlyTestTheFilter() {
        var filter = new SemiStaticFilter(Expressions.ORIENT2D);
        for (double x : new double[]{Double.MIN_VALUE, Math.nextDown(Double.MIN_NORMAL),
                Double.MIN_NORMAL, Math.nextUp(Double.MIN_NORMAL), 0x1p-537, 0x1p-500}) {
            for (double y : new double[]{x, -x, -0.0, 1, 0x1p500}) {
                double[] a = {0, -0.0, x, 0, 0, y};
                int sign = filter.apply(a);
                assertEquals(sign, RobustPredicates.orient2dStageA(0, -0.0, x, 0, 0, y));
                if (sign != Sign.UNCERTAIN) assertEquals(BigDecimalReference.orient2d(a), sign);
                if (x == Double.MIN_NORMAL && x == y) assertEquals(Sign.UNCERTAIN, sign);
            }
        }
    }

    @Test
    void diametralCircleStagesAgainstExactDotProduct() {
        var filter = new SemiStaticFilter(Expressions.DIAMETRAL_CIRCLE_2D);
        var reduced = new StageB(Expressions.DIAMETRAL_CIRCLE_2D);
        var full = new StageD(Expressions.DIAMETRAL_CIRCLE_2D);
        Random random = new Random(791);
        for (int i = 0; i < 600; i++) {
            double[] a = new double[6];
            for (int j = 0; j < a.length; j++) {
                a[j] = i % 2 == 0 ? 0x1p50 + random.nextInt(100)
                        : Math.scalb(random.nextDouble() - 0.5, random.nextInt(601) - 300);
            }
            if (i % 3 == 0) {
                a[4] = a[0];
                a[5] = i % 9 == 0 ? Math.nextUp(a[1]) : a[1];
            }
            int expected = BigDecimalReference.diametralCircle2d(a);
            int first = filter.apply(a), second = reduced.apply(a);
            assertEquals(first, RobustPredicates.diametralCircle2dStageA(a[0], a[1], a[2], a[3], a[4], a[5]));
            assertEquals(second, RobustPredicates.diametralCircle2dStageB(a[0], a[1], a[2], a[3], a[4], a[5]));
            if (first != Sign.UNCERTAIN) assertEquals(expected, first);
            if (second != Sign.UNCERTAIN) assertEquals(expected, second);
            assertEquals(expected, full.apply(a));
            assertEquals(expected, RobustPredicates.diametralCircle2dStageD(a[0], a[1], a[2], a[3], a[4], a[5]));
            assertEquals(expected, RobustPredicates.diametralCircle2d(a[0], a[1], a[2], a[3], a[4], a[5]));
        }
    }
}
