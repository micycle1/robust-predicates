package com.github.micycle1.robustpredicates.errorbound;

import com.github.micycle1.robustpredicates.eval.ApproximateEvaluator;
import com.github.micycle1.robustpredicates.expr.EvaluationPlan;
import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.filter.StaticFilter;
import com.github.micycle1.robustpredicates.expr.Expressions;
import com.github.micycle1.robustpredicates.filter.SemiStaticFilter;
import com.github.micycle1.robustpredicates.filter.Sign;
import com.github.micycle1.robustpredicates.reference.BigDecimalReference;
import com.github.micycle1.robustpredicates.reference.InputGenerators;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorBoundTest {

    @Test
    void rootRoundingSatisfiesBothInequalities() {
        Expression x = Expression.arg(1), y = Expression.arg(2);
        Expression simple = Expression.sum(Expression.sum(x, y), Expression.arg(3));
        var roots = new ArrayList<Expression>();
        Expressions.SPECS.forEach(spec -> roots.add(spec.expression()));
        roots.add(Expressions.CURVATURE_MAGNITUDE);
        roots.add(simple);
        roots.add(Expression.diff(x, y));
        Expression power = Expression.product(x, y);
        for (int i = 0; i < 6; i++) {
            power = Expression.product(power, power);
            roots.add(Expression.diff(power, x));
        }
        var deriver = new ErrorBoundDeriver();
        BigDecimal u = new BigDecimal(ErrorBoundDeriver.U);
        BigDecimal denominator = BigDecimal.ONE.subtract(u);
        for (Expression root : roots) {
            Dyadic child = deriver.derive(root.left()).a().max(deriver.derive(root.right()).a());
            BigDecimal exact = new BigDecimal(child.significand())
                    .divide(new BigDecimal(BigInteger.ONE.shiftLeft(-child.exponent())));
            double a3 = ErrorBoundDeriver.strictMultiplier(child).asDouble();
            double a4 = deriver.deriveCondition(root).constant();
            assertTrue(new BigDecimal(a3).multiply(denominator).compareTo(exact) > 0);
            assertTrue(new BigDecimal(Math.nextDown(a3)).multiply(denominator).compareTo(exact) <= 0);
            BigDecimal required = new BigDecimal(a3).multiply(BigDecimal.ONE.add(u).pow(2));
            assertTrue(new BigDecimal(a4).compareTo(required) >= 0);
            assertTrue(new BigDecimal(Math.nextDown(a4)).compareTo(required) < 0);
        }
        assertEquals(0x1.0000000000003p-53, deriver.deriveCondition(simple).constant());
        assertTrue(deriver.deriveCondition(Expressions.ORIENT2D).constant() < 3 * ErrorBoundDeriver.U);
    }

    @Test
    void repeatedProductsRetainHigherOrderTerms() {
        Expression x = Expression.product(Expression.arg(1), Expression.arg(2));
        for (int i = 0; i < 3; i++) x = Expression.product(x, x);
        Dyadic actual = new ErrorBoundDeriver().derive(x).a();
        // Three squarings give (1+u)^15 - 1, including the term at 2^-795.
        BigInteger denominator = BigInteger.ONE.shiftLeft(53);
        assertEquals(new Dyadic(denominator.add(BigInteger.ONE).pow(15)
                .subtract(denominator.pow(15)), -795), actual);
    }

    @Test
    void protectedRootRequiresStrictSeparation() {
        Expression diff = Expression.diff(Expression.arg(1), Expression.arg(2));
        double[] zeros = {0, -0.0};
        var filter = new SemiStaticFilter(diff);
        assertEquals(Double.MIN_VALUE, filter.errorBound(zeros));
        assertEquals(Sign.UNCERTAIN, filter.apply(zeros));
        assertEquals(Sign.UNCERTAIN, filter.apply(new double[]{Double.MIN_VALUE, 0}));
        var fixed = new StaticFilter(diff, zeros, zeros);
        assertEquals(Double.MIN_VALUE, fixed.bound());
        assertEquals(Sign.UNCERTAIN, fixed.apply(zeros));
        var plain = new SemiStaticFilter(diff, new ErrorBoundDeriver(false).deriveErrorExpression(diff));
        assertEquals(0, plain.errorBound(zeros));
        assertEquals(0, plain.apply(zeros));
    }

    @Test
    void stageARequiresStrictSeparationOnBothSides() {
        Expression diff = Expression.diff(Expression.arg(1), Expression.arg(2));
        var filter = new SemiStaticFilter(diff, Expression.constant(1));
        for (int sign : new int[]{-1, 1}) {
            assertEquals(Sign.UNCERTAIN, filter.apply(new double[]{sign, 0}));
            assertEquals(Sign.UNCERTAIN, filter.apply(new double[]{sign * Math.nextDown(1.0), 0}));
            assertEquals(sign, filter.apply(new double[]{sign * Math.nextUp(1.0), 0}));
        }
    }

    @Test
    void siblingGuardsStayAttachedToEachProduct() {
        Expression x = Expression.arg(1), y = Expression.arg(2), z = Expression.arg(3);
        Expression root = Expression.sum(Expression.product(x, z), Expression.product(y, z));
        var deriver = new ErrorBoundDeriver();
        double a = 0x1p-968, b = 2 * Double.MIN_NORMAL;
        for (Expression magnitude : List.of(deriver.deriveCondition(root).magnitude(),
                deriver.derive(root).magnitude())) {
            double actual = ApproximateEvaluator.evaluateRoot(EvaluationPlan.of(magnitude),
                    0, new double[]{a, b, 1});
            assertEquals(Math.nextUp(a), actual);
            assertEquals(a, (a + b) + 2 * Double.MIN_NORMAL);
        }
    }

    private void checkSoundness(Expression expr, List<double[]> inputs,
                                Function<double[], BigDecimal> exactValue) {
        ErrorBoundDeriver deriver = new ErrorBoundDeriver();
        SemiStaticFilter filter = new SemiStaticFilter(expr,
                deriver.deriveErrorExpression(expr));
        for (double[] args : inputs) {
            double approx = filter.approximateValue(args);
            double bound = filter.errorBound(args);
            BigDecimal error = exactValue.apply(args)
                    .subtract(new BigDecimal(approx)).abs();
            assertTrue(error.compareTo(new BigDecimal(bound)) <= 0,
                    () -> "unsound bound: |exact - approx| = " + error
                            + " > bound = " + bound + " for "
                            + java.util.Arrays.toString(args));
        }
    }

    @Test
    void orient2dBoundIsSound() {
        Random rng = new Random(11);
        List<double[]> inputs = new ArrayList<>(InputGenerators.randomBatch(rng, 6, 2000));
        inputs.addAll(InputGenerators.perturbAll(InputGenerators.collinear2d(rng, 500), rng, 6));
        checkSoundness(Expressions.ORIENT2D, inputs, BigDecimalReference::orient2dValue);
    }

    @Test
    void orient3dBoundIsSound() {
        Random rng = new Random(12);
        List<double[]> inputs = new ArrayList<>(InputGenerators.randomBatch(rng, 12, 1000));
        inputs.addAll(InputGenerators.perturbAll(InputGenerators.coplanar(rng, 300), rng, 6));
        checkSoundness(Expressions.ORIENT3D, inputs, BigDecimalReference::orient3dValue);
    }

    @Test
    void incircleBoundIsSound() {
        Random rng = new Random(13);
        List<double[]> inputs = new ArrayList<>(InputGenerators.randomBatch(rng, 8, 1000));
        inputs.addAll(InputGenerators.perturbAll(InputGenerators.cocircular(rng, 300), rng, 6));
        inputs.add(InputGenerators.notebookIncircle());
        checkSoundness(Expressions.INCIRCLE, inputs, BigDecimalReference::incircleValue);
    }

    @Test
    void insphereBoundIsSound() {
        Random rng = new Random(14);
        List<double[]> inputs = new ArrayList<>(InputGenerators.randomBatch(rng, 15, 500));
        inputs.addAll(InputGenerators.perturbAll(InputGenerators.cospherical(rng, 200), rng, 6));
        checkSoundness(Expressions.INSPHERE, inputs, BigDecimalReference::insphereValue);
    }

    @Test
    void filterSoundAndEffective() {
        // Soundness: whenever the filter answers, the oracle agrees.
        // Effectiveness: on uniform random inputs it answers nearly always.
        Random rng = new Random(15);
        SemiStaticFilter filter = new SemiStaticFilter(Expressions.ORIENT2D);
        int certain = 0;
        int total = 0;
        for (double[] args : InputGenerators.randomBatch(rng, 6, 5000)) {
            int result = filter.apply(args);
            total++;
            if (result != Sign.UNCERTAIN) {
                certain++;
                assertEquals(BigDecimalReference.orient2d(args), result);
            }
        }
        assertTrue(certain > 0.99 * total,
                "stage A should resolve >99% of random inputs, got "
                        + certain + "/" + total);
    }

    @Test
    void notebookExampleIsUncertainAtStageA() {
        // The notebook's near-cocircular example must not be decided by the
        // stage A filter (its approximate determinant is ~1.1e-16 with a
        // bound around 1.3e-15).
        SemiStaticFilter filter = new SemiStaticFilter(Expressions.INCIRCLE);
        double[] args = InputGenerators.notebookIncircle();
        assertEquals(Sign.UNCERTAIN, filter.apply(args));
        assertTrue(filter.errorBound(args) > Math.abs(filter.approximateValue(args)));
    }
}
