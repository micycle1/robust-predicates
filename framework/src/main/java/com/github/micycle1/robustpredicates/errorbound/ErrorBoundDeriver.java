package com.github.micycle1.robustpredicates.errorbound;

import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Op;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Automatic forward error-bound derivation for an expression tree.
 *
 * <p>Every subexpression is assigned an {@link ErrorTerm}: a magnitude
 * expression (built from {@code abs}, {@code +}, {@code *} and underflow-guard
 * constants over the same interned subexpressions as the main expression) and
 * an exact dyadic coefficient. Rules are tried in a fixed order
 * (inputs assumed exact):
 * <ol>
 *   <li>exact leaves ({@code a = 0});</li>
 *   <li>sum/difference of two leaves — exact analysis, {@code a = u};</li>
 *   <li>product with a power-of-two constant factor — no new rounding;</li>
 *   <li>product of two leaves, {@code a = u};</li>
 *   <li>general sum/difference — worst child bound inflated by
 *       {@code (1+u)} plus one {@code u};</li>
 *   <li>Ozaki et al. lemma 3.1 for {@code (a±b)*(c±d)} with leaf operands,
 *       {@code a = 3u - (phi-14)u^2} with {@code phi = 94906264} for double;</li>
 *   <li>general product — child coefficients combined, inflated, plus one
 *       {@code u}.</li>
 * </ol>
 *
 * <p>With underflow protection enabled (the default), rules whose absolute
 * error can underflow keep their own Double.MIN_NORMAL guard. The root
 * comparison includes a separate Double.MIN_VALUE guard (Theorem 1.2).
 */
public final class ErrorBoundDeriver {

    /** Unit roundoff of double: {@code epsilon/2 = 2^-53}. */
    public static final double U = 0x1.0p-53;

    /** Ozaki phi constant for IEEE double (53 mantissa digits). */
    public static final long PHI = 94_906_264L;

    private static final Dyadic ONE_PLUS_U = Dyadic.ONE.add(Dyadic.U);
    private static final Dyadic ONE_MINUS_U = Dyadic.ONE.add(Dyadic.of(-1).multiply(Dyadic.U));
    private static final Dyadic OZAKI = Dyadic.of(3).add(Dyadic.of(14 - PHI).multiply(Dyadic.U))
            .multiply(Dyadic.U);

    private final boolean underflowProtection;
    private final Map<Expression, ErrorTerm> memo = new IdentityHashMap<>();

    public ErrorBoundDeriver(boolean underflowProtection) {
        this.underflowProtection = underflowProtection;
    }

    /** Deriver with underflow protection enabled. */
    public ErrorBoundDeriver() {
        this(true);
    }

    // ------------------------------------------------------------------
    // Per-subexpression rule chain
    // ------------------------------------------------------------------

    /** Forward error bound of a subexpression (memoized). */
    public ErrorTerm derive(Expression e) {
        ErrorTerm cached = memo.get(e);
        if (cached != null) {
            return cached;
        }
        ErrorTerm term = applyRules(e);
        memo.put(e, term);
        return term;
    }

    private ErrorTerm applyRules(Expression e) {
        // Rule: exact_leaves
        if (e.isLeaf()) {
            Expression magnitude = e.op() == Op.CONSTANT
                    ? Expression.constant(Math.abs(e.value()))
                    : Expression.abs(e);
            return new ErrorTerm(magnitude, Dyadic.ZERO);
        }
        boolean sumDiff = e.op() == Op.SUM || e.op() == Op.DIFFERENCE;
        boolean bothLeaves = e.left().isLeaf() && e.right().isLeaf();
        // Rule: exact_leaves_sumdiff
        if (sumDiff && bothLeaves) {
            return new ErrorTerm(Expression.abs(e), Dyadic.U);
        }
        if (e.op() == Op.PRODUCT) {
            // Rule: pow2_product
            if (isApplicablePow2Factor(e.left()) || isApplicablePow2Factor(e.right())) {
                ErrorTerm leb = derive(e.left());
                ErrorTerm reb = derive(e.right());
                return new ErrorTerm(Expression.product(leb.magnitude(), reb.magnitude()),
                        leb.a().max(reb.a()));
            }
            // Rule: exact_leaves_product
            if (bothLeaves) {
                return new ErrorTerm(guarded(Expression.abs(e), 1), Dyadic.U);
            }
        }
        // Rule: inexacts_sumdiff
        if (sumDiff) {
            ErrorTerm leb = derive(e.left());
            ErrorTerm reb = derive(e.right());
            Dyadic a = leb.a().max(reb.a())
                    .multiply(ONE_PLUS_U).add(Dyadic.U);
            return new ErrorTerm(Expression.sum(leb.magnitude(), reb.magnitude()), a);
        }
        if (e.op() == Op.PRODUCT) {
            // Rule: ozaki_simple_fp_lemma_31 for (a±b)*(c±d) with leaf operands
            if (isLeafSumDiff(e.left()) && isLeafSumDiff(e.right())) {
                return new ErrorTerm(guarded(Expression.abs(e), 1),
                        OZAKI);
            }
            // Rule: inexacts_product
            ErrorTerm leb = derive(e.left());
            ErrorTerm reb = derive(e.right());
            Dyadic a = leb.a().add(reb.a()).add(leb.a().multiply(reb.a()))
                    .multiply(ONE_PLUS_U).add(Dyadic.U);
            Expression magnitude = guarded(
                    Expression.product(leb.magnitude(), reb.magnitude()), 1);
            return new ErrorTerm(magnitude, a);
        }
        throw new IllegalArgumentException(
                "no error-bound rule for operator: " + e.op());
    }

    private static boolean isLeafSumDiff(Expression e) {
        return (e.op() == Op.SUM || e.op() == Op.DIFFERENCE)
                && e.left().isLeaf() && e.right().isLeaf();
    }

    /**
     * Whether the node is a constant leaf holding {@code +/-2^k} (with
     * {@code k >= 0} under underflow protection), so that multiplying by it is
     * exact.
     */
    private boolean isApplicablePow2Factor(Expression e) {
        if (e.op() != Op.CONSTANT || e.isUnderflowGuard()) {
            return false;
        }
        double v = Math.abs(e.value());
        if (v == 0 || Double.isInfinite(v) || Double.isNaN(v)) {
            return false;
        }
        int exponent = Math.getExponent(v);
        boolean isPow2 = v == Math.scalb(1.0, exponent);
        return isPow2 && (!underflowProtection || exponent >= 0);
    }

    // ------------------------------------------------------------------
    // Underflow guard handling
    // ------------------------------------------------------------------

    private Expression guarded(Expression magnitude, int count) {
        if (!underflowProtection) {
            return magnitude;
        }
        return Expression.sum(magnitude, Expression.underflowGuard(count));
    }

    // ------------------------------------------------------------------
    // Root finalization
    // ------------------------------------------------------------------

    /**
     * Root multiplier and magnitude. Use deriveErrorExpression for the
     * complete bound, including the final underflow guard.
     */
    public record Condition(double constant, Expression magnitude) {
    }

    public Condition deriveCondition(Expression root) {
        if (root.op() != Op.SUM && root.op() != Op.DIFFERENCE) {
            throw new IllegalArgumentException(
                    "root finalization requires a sum/difference root, got " + root.op());
        }
        ErrorTerm leb = derive(root.left());
        ErrorTerm reb = derive(root.right());
        Dyadic a3 = strictMultiplier(leb.a().max(reb.a()));
        double constant = a3.multiply(ONE_PLUS_U).multiply(ONE_PLUS_U)
                .upperQuotient(Dyadic.ONE, false).asDouble();
        return new Condition(constant, Expression.sum(leb.magnitude(), reb.magnitude()));
    }

    // Theorem 1 requires a representable a3 strictly above max(a1,a2)/(1-u).
    static Dyadic strictMultiplier(Dyadic maxChild) {
        return maxChild.upperQuotient(ONE_MINUS_U, true);
    }

    public Expression deriveErrorExpression(Expression root) {
        Condition condition = deriveCondition(root);
        Expression bound = Expression.product(Expression.constant(condition.constant()),
                condition.magnitude());
        return underflowProtection ? Expression.sum(bound, Expression.constant(Double.MIN_VALUE)) : bound;
    }
}
