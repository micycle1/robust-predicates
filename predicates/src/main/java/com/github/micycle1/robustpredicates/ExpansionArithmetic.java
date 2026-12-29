package com.github.micycle1.robustpredicates;

import java.util.Arrays;

/**
 * Shewchuk-style floating-point expansion arithmetic.
 *
 * <p>An <em>expansion</em> is a sum of doubles stored in increasing order of
 * magnitude (zeros may be interspersed) whose components are nonoverlapping.
 * Expansion routines operate on slices {@code [begin, end)} of flat
 * {@code double[]} buffers. They return the new output end index, except
 * for sign-only routines which return -1, 0 or 1 without writing a result.
 *
 * <p>Zero elimination ({@code ze}) drops zero components as they are produced,
 * shortening the output; without it an operation writes a fixed number of
 * components. Either way the output is a valid expansion and its sign is the
 * sign of its last nonzero component ({@link #signOf}).
 *
 * <p>This class is the runtime support library for the generated
 * {@link RobustPredicates} routines.
 */
public final class ExpansionArithmetic {

    private ExpansionArithmetic() {
    }

    // ------------------------------------------------------------------
    // Error-free transformation tails
    // ------------------------------------------------------------------

    /** Tail of {@code x = a + b} (Knuth TwoSum). */
    public static double twoSumTail(double a, double b, double x) {
        double bVirtual = x - a;
        double aVirtual = x - bVirtual;
        double bRounded = b - bVirtual;
        double aRounded = a - aVirtual;
        return aRounded + bRounded;
    }

    /** Tail of {@code x = a + b} when {@code |a| >= |b|} (Dekker FastTwoSum). */
    public static double fastTwoSumTail(double a, double b, double x) {
        double bVirtual = x - a;
        return b - bVirtual;
    }

    /** Tail of {@code x = a - b}. */
    public static double twoDiffTail(double a, double b, double x) {
        double bVirtual = a - x;
        double aVirtual = x + bVirtual;
        double bRounded = bVirtual - b;
        double aRounded = a - aVirtual;
        return aRounded + bRounded;
    }

    /** Tail of {@code x = a * b} via fused multiply-add. */
    public static double twoProductTail(double a, double b, double x) {
        return Math.fma(a, b, -x);
    }

    // ------------------------------------------------------------------
    // Component insertion
    // ------------------------------------------------------------------

    private static int insert(double[] h, int out, double val, boolean ze) {
        if (ze && val == 0.0) {
            return out;
        }
        h[out] = val;
        return out + 1;
    }

    /**
     * Final (most significant) insertion: always writes when the expansion
     * would otherwise be empty, so every expansion has length {@code >= 1}.
     */
    private static int insertFinal(double[] h, int out, int start, double val, boolean ze) {
        if (ze && val == 0.0 && out != start) {
            return out;
        }
        h[out] = val;
        return out + 1;
    }

    // ------------------------------------------------------------------
    // Scalar-scalar expansions (length-2 results)
    // ------------------------------------------------------------------

    /** {@code h[hb..) = a + b} as an expansion; returns the new end. */
    public static int twoSum(double a, double b, double[] h, int hb, boolean ze) {
        double x = a + b;
        double y = twoSumTail(a, b, x);
        int hIt = insert(h, hb, y, ze);
        return insertFinal(h, hIt, hb, x, ze);
    }

    /** {@code h[hb..) = a - b} as an expansion; returns the new end. */
    public static int twoDiff(double a, double b, double[] h, int hb, boolean ze) {
        double x = a - b;
        double y = twoDiffTail(a, b, x);
        int hIt = insert(h, hb, y, ze);
        return insertFinal(h, hIt, hb, x, ze);
    }

    /** {@code h[hb..) = a * b} as an expansion; returns the new end. */
    public static int twoProduct(double a, double b, double[] h, int hb, boolean ze) {
        double x = a * b;
        double y = twoProductTail(a, b, x);
        int hIt = insert(h, hb, y, ze);
        return insertFinal(h, hIt, hb, x, ze);
    }

    // ------------------------------------------------------------------
    // Expansion (+/-) scalar: GROW-EXPANSION
    // ------------------------------------------------------------------

    /**
     * Adds the scalar {@code b} to the expansion {@code e[eBegin, eEnd)},
     * writing the result at {@code h[hBegin..)}. {@code negE}/{@code negB}
     * negate the expansion components / the scalar on the fly. May be used
     * in place ({@code h == e}, {@code hBegin == eBegin}): writes never
     * overtake reads.
     *
     * @return the new end index in {@code h}
     */
    public static int growExpansion(double[] e, int eBegin, int eEnd, double b,
                                    double[] h, int hBegin,
                                    boolean negE, boolean negB, boolean ze) {
        double q = negB ? -b : b;
        int hIt = hBegin;
        for (int i = eBegin; i < eEnd; i++) {
            double ei = negE ? -e[i] : e[i];
            double qNew = ei + q;
            double hNew = twoSumTail(ei, q, qNew);
            q = qNew;
            hIt = insert(h, hIt, hNew, ze);
        }
        return insertFinal(h, hIt, hBegin, q, ze);
    }

    // ------------------------------------------------------------------
    // Expansion (+/-) expansion
    // ------------------------------------------------------------------

    private static boolean expansionSumAdvance(double e, double b, boolean negE, boolean negB,
                                               boolean ze) {
        if (!ze) {
            return true;
        }
        double ev = negE ? -e : e;
        double bv = negB ? -b : b;
        double q = ev + bv;
        return twoSumTail(ev, bv, q) != 0.0;
    }

    /**
     * Shewchuk EXPANSION-SUM (O(m*n) repeated grow), used when at least one
     * operand has static length {@code <= 2}. {@code negF} subtracts {@code f}.
     * The output may start at eBegin in the same array. If f also shares
     * the output, fBegin must be at least hBegin + (eEnd - eBegin).
     * Each grow reads one f component before extending the result by at most one.
     * Otherwise use disjoint slices.
     *
     * @return the new end index in {@code h}
     */
    public static int expansionSum(double[] e, int eBegin, int eEnd,
                                   double[] f, int fBegin, int fEnd,
                                   double[] h, int hBegin,
                                   boolean negE, boolean negF, boolean ze) {
        int fLen = fEnd - fBegin;
        int fIt = fBegin;
        int hBeginI = hBegin;
        boolean advance = expansionSumAdvance(e[eBegin], f[fIt], negE, negF, ze);
        int hIt = growExpansion(e, eBegin, eEnd, f[fIt], h, hBegin, negE, negF, ze);
        if (advance) {
            hBeginI++;
        }
        fIt++;
        for (int i = 1; i < fLen; i++) {
            advance = expansionSumAdvance(h[hBeginI], f[fIt], false, negF, ze);
            hIt = growExpansion(h, hBeginI, hIt, f[fIt], h, hBeginI, false, negF, ze);
            if (advance) {
                hBeginI++;
            }
            fIt++;
        }
        return hIt;
    }

    /**
     * Shewchuk FAST-EXPANSION-SUM (merge by magnitude, then one TwoSum sweep),
     * used when both operands have static length {@code > 2}. {@code negE}/
     * {@code negF} negate operands on the fly. Output region must be disjoint
     * from both inputs.
     *
     * @return the new end index in {@code h}
     */
    public static int fastExpansionSum(double[] e, int eBegin, int eEnd,
                                       double[] f, int fBegin, int fEnd,
                                       double[] h, int hBegin,
                                       boolean negE, boolean negF, boolean ze) {
        int eIt = eBegin;
        int fIt = fBegin;
        double q;
        if (Math.abs(f[fIt]) > Math.abs(e[eIt])) {
            q = negE ? -e[eIt] : e[eIt];
            eIt++;
        } else {
            q = negF ? -f[fIt] : f[fIt];
            fIt++;
        }
        int hIt = hBegin;
        if (eIt < eEnd && fIt < fEnd) {
            double qNew;
            double hNew;
            if (Math.abs(f[fIt]) > Math.abs(e[eIt])) {
                double ev = negE ? -e[eIt] : e[eIt];
                qNew = ev + q;
                hNew = fastTwoSumTail(ev, q, qNew);
                eIt++;
            } else {
                double fv = negF ? -f[fIt] : f[fIt];
                qNew = fv + q;
                hNew = fastTwoSumTail(fv, q, qNew);
                fIt++;
            }
            q = qNew;
            hIt = insert(h, hIt, hNew, ze);
            while (eIt < eEnd && fIt < fEnd) {
                if (Math.abs(f[fIt]) > Math.abs(e[eIt])) {
                    double ev = negE ? -e[eIt] : e[eIt];
                    qNew = ev + q;
                    hNew = twoSumTail(ev, q, qNew);
                    eIt++;
                } else {
                    double fv = negF ? -f[fIt] : f[fIt];
                    qNew = fv + q;
                    hNew = twoSumTail(fv, q, qNew);
                    fIt++;
                }
                q = qNew;
                hIt = insert(h, hIt, hNew, ze);
            }
        }
        while (eIt < eEnd) {
            double ev = negE ? -e[eIt] : e[eIt];
            double qNew = ev + q;
            double hNew = twoSumTail(ev, q, qNew);
            hIt = insert(h, hIt, hNew, ze);
            q = qNew;
            eIt++;
        }
        while (fIt < fEnd) {
            double fv = negF ? -f[fIt] : f[fIt];
            double qNew = fv + q;
            double hNew = twoSumTail(fv, q, qNew);
            hIt = insert(h, hIt, hNew, ze);
            q = qNew;
            fIt++;
        }
        return insertFinal(h, hIt, hBegin, q, ze);
    }

    // ------------------------------------------------------------------
    // Expansion * scalar: SCALE-EXPANSION
    // ------------------------------------------------------------------

    /**
     * Multiplies the expansion {@code e[eBegin, eEnd)} by the scalar {@code b}.
     * Output region must be disjoint from the input.
     *
     * @return the new end index in {@code h}
     */
    public static int scaleExpansion(double[] e, int eBegin, int eEnd, double b,
                                     double[] h, int hBegin, boolean ze) {
        int eIt = eBegin;
        int hIt = hBegin;
        double q = e[eIt] * b;
        double hNew = twoProductTail(e[eIt], b, q);
        hIt = insert(h, hIt, hNew, ze);
        eIt++;
        for (; eIt < eEnd; eIt++) {
            double product1 = e[eIt] * b;
            double product0 = twoProductTail(e[eIt], b, product1);
            double s = q + product0;
            hNew = twoSumTail(q, product0, s);
            hIt = insert(h, hIt, hNew, ze);
            q = product1 + s;
            hNew = twoSumTail(product1, s, q);
            hIt = insert(h, hIt, hNew, ze);
        }
        return insertFinal(h, hIt, hBegin, q, ze);
    }

    // ------------------------------------------------------------------
    // Expansion * expansion
    // ------------------------------------------------------------------

    /**
     * Square of a length-2 expansion into at most 6 components.
     *
     * @return the new end index in {@code h}
     */
    public static int twoSquare(double[] e, int eBegin, int eEnd,
                                double[] h, int hBegin, boolean ze) {
        if (eBegin + 1 == eEnd) {
            // Input was zero-eliminated down to a single component.
            return twoProduct(e[eBegin], e[eBegin], h, hBegin, ze);
        }
        double low = e[eBegin], high = e[eBegin + 1];
        double lowSquare = low * low;
        int start = insert(h, hBegin, twoProductTail(low, low, lowSquare), ze);

        // Use the remaining five output slots for the cross product and
        // its three-component sum with the rounded low square.
        twoProduct(high, 2.0 * low, h, start, false);
        growExpansion(h, start, start + 2, lowSquare, h, start + 2, false, false, false);
        int next = insert(h, start, h[start + 2], ze);
        // The high square ends at or before start + 3, where the last
        // two components of the preceding grow still reside.
        twoProduct(high, high, h, next, false);
        return expansionSum(h, next, next + 2, h, start + 3, start + 5, h, next, false, false, ze);
    }

    /**
     * Square an n-component expansion into a disjoint slice of capacity n(n+1).
     * Each diagonal product is used once and each off-diagonal product twice.
     * Doubling is exact in the supported product range.
     *
     * @return the new end index in h
     */
    public static int expansionSquare(double[] e, int eBegin, int eEnd,
                                      double[] h, int hBegin, boolean ze) {
        if (eBegin == eEnd) return hBegin;
        if (eEnd - eBegin <= 2) {
            return twoSquare(e, eBegin, eEnd, h, hBegin, ze);
        }
        return squareRows(e, eBegin, eBegin, eEnd, h, hBegin, ze);
    }

    // Row i is e[i]^2 + 2*e[i]*sum(e[base..i)). Merge rows in a balanced
    // tree, just as expansionTimes merges partial products.
    private static int squareRows(double[] e, int base, int lo, int hi,
                                  double[] h, int start, boolean ze) {
        if (lo == base && hi - lo == 2) {
            return twoSquare(e, lo, hi, h, start, ze);
        }
        if (hi - lo == 1) {
            double x = e[lo];
            if (lo == base) return twoProduct(x, x, h, start, ze);
            int end = scaleExpansion(e, base, lo, 2.0 * x, h, start, ze);
            double square = x * x;
            end = growExpansion(h, start, end, twoProductTail(x, x, square),
                    h, start, false, false, ze);
            return growExpansion(h, start, end, square, h, start, false, false, ze);
        }
        int mid = lo + (hi - lo) / 2;
        // Sum 2*(i-base+1) over the rows in each half.
        int leftSize = (mid - lo) * ((lo - base) + (mid - base) + 1);
        int rightSize = (hi - mid) * ((mid - base) + (hi - base) + 1);
        int split = start + leftSize;
        int leftEnd = squareRows(e, base, lo, mid, h, start, zeDefault(leftSize));
        int rightEnd = squareRows(e, base, mid, hi, h, split, zeDefault(rightSize));
        return mergeProducts(h, start, leftEnd, split, rightEnd, ze);
    }

    /**
     * Default zero-elimination policy: eliminate zeros when the (static)
     * result length exceeds 16.
     */
    public static boolean zeDefault(int length) {
        return length > 16;
    }

    /**
     * Full expansion product by divide-and-conquer over the shorter operand.
     * Intermediate zero-elimination decisions use {@link #zeDefault} on the
     * (dynamic) sub-result lengths; {@code ze} controls the final result. Output region
     * must be disjoint from both inputs and hold {@code 2 * eLen * fLen}
     * components.
     *
     * @return the new end index in {@code h}
     */
    public static int expansionTimes(double[] e, int eBegin, int eEnd,
                                     double[] f, int fBegin, int fEnd,
                                     double[] h, int hBegin, boolean ze) {
        int eLen = eEnd - eBegin;
        int fLen = fEnd - fBegin;
        if (eLen > fLen) {
            return expansionTimes(f, fBegin, fEnd, e, eBegin, eEnd, h, hBegin, ze);
        }
        if (eLen == 0) {
            return hBegin;
        }
        if (eLen == 1) {
            return scaleExpansion(f, fBegin, fEnd, e[eBegin], h, hBegin, ze);
        }
        int eMid = eBegin + eLen / 2;
        int hMid = hBegin + (eMid - eBegin) * fLen * 2;
        boolean zeLow = zeDefault((eMid - eBegin) * fLen * 2);
        boolean zeHigh = zeDefault((eEnd - eMid) * fLen * 2);
        int h1End = expansionTimes(e, eBegin, eMid, f, fBegin, fEnd, h, hBegin, zeLow);
        int h2End = expansionTimes(e, eMid, eEnd, f, fBegin, fEnd, h, hMid, zeHigh);
        return mergeProducts(h, hBegin, h1End, hMid, h2End, ze);
    }

    private static int mergeProducts(double[] h, int hBegin, int h1End,
                                     int hMid, int h2End, boolean ze) {
        // Leave the right product in place. After reading i left and j right
        // components, the merge has emitted at most i+j components. Since
        // i <= hMid-hBegin, writes cannot overtake the unread right input.
        double[] left = Arrays.copyOfRange(h, hBegin, h1End);
        return fastExpansionSum(left, 0, left.length, h, hMid, h2End,
                h, hBegin, false, false, ze);
    }

    // ------------------------------------------------------------------
    // Sign extraction
    // ------------------------------------------------------------------

    /**
     * Sign of a*b +/- c*d after Stage B certified all scalar operands.
     * Rounding is monotone, so only equal rounded products require residuals.
     * Return SIGN_UNCERTAIN when the tied products may have lost residual bits.
     */
    public static int productPairSign(double a, double b, double c, double d, boolean subtract) {
        double p = a * b;
        double other = subtract ? c : -c;
        double q = other * d;
        if (p > q) return 1;
        if (p < q) return -1;
        if (p == 0 && (a == 0 || b == 0) && (c == 0 || d == 0)) return 0;
        // A product has at most 106 significant bits. Even one binade
        // below 2^-968 its lowest bit is at least 2^(-969-105) = 2^-1074.
        if (!Double.isFinite(p) || !Double.isFinite(q) || Math.abs(p) < 0x1p-968) {
            return RobustPredicates.SIGN_UNCERTAIN;
        }
        double pt = twoProductTail(a, b, p);
        double qt = twoProductTail(other, d, q);
        return pt > qt ? 1 : pt < qt ? -1 : 0;
    }

    /**
     * Sign of e +/- f without writing the merged expansion. As in
     * fastExpansionSum, merge by magnitude and accumulate with TwoSum.
     * If cancellation leaves a zero head, the last nonzero tail decides.
     */
    public static int expansionSumSign(double[] e, int ei, int eEnd,
                                       double[] f, int fi, int fEnd, boolean subtract) {
        double q = 0.0, last = 0.0;
        while (ei < eEnd || fi < fEnd) {
            double x;
            if (fi == fEnd || (ei < eEnd && Math.abs(e[ei]) < Math.abs(f[fi]))) {
                x = e[ei++];
            } else {
                x = subtract ? -f[fi++] : f[fi++];
            }
            double next = q + x;
            double tail = twoSumTail(q, x, next);
            if (tail != 0.0) last = tail;
            q = next;
        }
        return (int) Math.signum(q != 0.0 ? q : last);
    }

    /** Sign of e + b, retaining only the last nonzero component of growExpansion. */
    public static int growExpansionSign(double[] e, int begin, int end, double b) {
        double last = 0.0;
        for (int i = begin; i < end; i++) {
            double next = e[i] + b;
            double tail = twoSumTail(e[i], b, next);
            if (tail != 0.0) last = tail;
            b = next;
        }
        return (int) Math.signum(b != 0.0 ? b : last);
    }

    /**
     * Sign of the expansion {@code e[begin, end)}: the sign of its last
     * (largest-magnitude) nonzero component, or 0 if all components are zero.
     */
    public static int signOf(double[] e, int begin, int end) {
        for (int i = end - 1; i >= begin; i--) {
            if (e[i] != 0.0) {
                return e[i] > 0.0 ? 1 : -1;
            }
        }
        return 0;
    }
}
