package com.github.micycle1.robustpredicates;

import java.math.BigDecimal;

/**
 * A selected real root of a*t^2 + 2*b*t + c, for exact comparisons of
 * constructed quadratics. Supply exact coefficients, e.g. from arithmetic
 * on new BigDecimal(double). No square root or rounded division is needed.
 * Natural ordering compares values even for different defining polynomials.
 */
public final class QuadraticRoot implements Comparable<QuadraticRoot> {
    // (p + sign * sqrt(delta)) / q, with q positive
    private final BigDecimal p, q, delta;
    private final int sign;

    /**
     * @param branch sign of the derivative at the selected root (-1 or +1).
     *               Either selects the same root for a repeated root.
     * @throws IllegalArgumentException if the selected finite real root does not exist
     */
    public QuadraticRoot(BigDecimal a, BigDecimal b, BigDecimal c, int branch) {
        if (branch != 1 && branch != -1) {
            throw new IllegalArgumentException("Expected branch +1 or -1");
        }
        if (a.signum() == 0) {
            if (branch != b.signum()) {
                throw new IllegalArgumentException("Missing linear root");
            }
            p = branch > 0 ? c.negate() : c;
            q = b.abs().add(b.abs());
            delta = BigDecimal.ZERO;
            sign = 0;
        } else {
            p = a.signum() > 0 ? b.negate() : b;
            q = a.abs();
            delta = b.pow(2).subtract(a.multiply(c));
            if (delta.signum() < 0) {
                throw new IllegalArgumentException("No real roots");
            }
            sign = branch * a.signum() * delta.signum();
        }
    }

    public int signum() {
        return radicalSign(p, sign, delta);
    }

    @Override
    public int compareTo(QuadraticRoot other) {
        // Clear the positive denominators. Compare L = r + sign*sqrt(d)
        // with R = other.sign*sqrt(e). Square only when signs agree.
        BigDecimal r = p.multiply(other.q).subtract(other.p.multiply(q));
        BigDecimal d = delta.multiply(other.q.pow(2));
        int left = radicalSign(r, sign, d);
        if (left != other.sign) {
            return Integer.compare(left, other.sign);
        }
        if (left == 0) {
            return 0;
        }
        BigDecimal e = other.delta.multiply(q.pow(2));
        BigDecimal rational = r.pow(2).add(d).subtract(e);
        int radical = r.signum() * sign;
        if (radical == 0 || rational.signum() == radical) {
            return left * rational.signum();
        }
        return left * radicalSign(rational, radical, r.add(r).pow(2).multiply(d));
    }

    // Sign of x + s*sqrt(y), where s is zero when y is zero.
    private static int radicalSign(BigDecimal x, int s, BigDecimal y) {
        if (s == 0 || x.signum() == s) return x.signum();
        if (x.signum() == 0) return s;
        return x.signum() * x.pow(2).compareTo(y);
    }
}
