package com.github.micycle1.robustpredicates.errorbound;

import java.math.BigInteger;

/** Exact construction-time number, significand times two to the exponent. */
public record Dyadic(BigInteger significand, int exponent) implements Comparable<Dyadic> {
    static final Dyadic ZERO = of(0);
    static final Dyadic ONE = of(1);
    static final Dyadic U = new Dyadic(BigInteger.ONE, -53);

    public Dyadic {
        if (significand.signum() == 0) {
            exponent = 0;
        } else {
            int zeros = significand.getLowestSetBit();
            significand = significand.shiftRight(zeros);
            exponent = Math.addExact(exponent, zeros);
        }
    }

    static Dyadic of(long n) {
        return new Dyadic(BigInteger.valueOf(n), 0);
    }

    private BigInteger units(int scale) {
        return significand.shiftLeft(Math.subtractExact(exponent, scale));
    }

    Dyadic add(Dyadic other) {
        int scale = Math.min(exponent, other.exponent);
        return new Dyadic(units(scale).add(other.units(scale)), scale);
    }

    Dyadic multiply(Dyadic other) {
        return new Dyadic(significand.multiply(other.significand), Math.addExact(exponent, other.exponent));
    }

    @Override
    public int compareTo(Dyadic other) {
        int scale = Math.min(exponent, other.exponent);
        return units(scale).compareTo(other.units(scale));
    }

    Dyadic max(Dyadic other) {
        return compareTo(other) >= 0 ? this : other;
    }

    /** Smallest nonnegative binary64 x with x * divisor >= this (or > if strict). */
    Dyadic upperQuotient(Dyadic divisor, boolean strict) {
        if (significand.signum() < 0 || divisor.significand.signum() <= 0) {
            throw new IllegalArgumentException("expected a nonnegative bound and positive divisor");
        }
        if (significand.signum() == 0) {
            return strict ? new Dyadic(BigInteger.ONE, -1074) : ZERO;
        }
        // Locate the binade by comparing the normalized significands. The
        // exponent estimate from the bit lengths can be one too large.
        int power = Math.subtractExact(exponent, divisor.exponent);
        int bits = significand.bitLength() - divisor.significand.bitLength();
        int binade = Math.addExact(power, bits);
        if (significand.shiftLeft(Math.max(0, -bits))
                .compareTo(divisor.significand.shiftLeft(Math.max(0, bits))) < 0) {
            binade--;
        }
        int spacing = Math.max(-1074, binade - 52);
        int shift = Math.subtractExact(power, spacing);
        BigInteger[] qr = significand.shiftLeft(Math.max(0, shift))
                .divideAndRemainder(divisor.significand.shiftLeft(Math.max(0, -shift)));
        BigInteger rounded = strict || qr[1].signum() != 0 ? qr[0].add(BigInteger.ONE) : qr[0];
        return new Dyadic(rounded, spacing);
    }

    /** Only used after rounding to a binary64 grid, so the significand fits exactly. */
    double asDouble() {
        double value = Math.scalb((double) significand.longValueExact(), exponent);
        if (!Double.isFinite(value)) throw new ArithmeticException("error coefficient exceeds binary64");
        return value;
    }
}
