package com.github.micycle1.robustpredicates;

import com.github.micycle1.robustpredicates.predicates.RobustPredicatesInterpreted;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VoronoiPredicateTest {
    @Test
    void internalTangencyAndCancellation() {
        for (int exponent : new int[] {-400, 0, 400}) {
            double s = Math.scalb(1.0, exponent);
            double w = 3 * s;
            for (double bw : new double[] {Math.nextDown(w), w, Math.nextUp(w)}) {
                checkSeparation(0, 0, -2 * s, 3 * s, 4 * s, bw);
            }
        }
        double x = 1 + 0x1p-27;
        checkSeparation(0, 0, 0, x, 0x1p-60, x);
        checkSeparation(0x1p-60, 0, 0, 1, 0, 1);
        checkSeparation(1, 2, 0x1p50, 4, 6, 0x1p50 + 5);
        checkSeparation(1, 1, -1, 1, 1, -1);
    }

    private static void checkSeparation(double ax, double ay, double aw, double bx, double by, double bw) {
        BigDecimal dw = new BigDecimal(bw).subtract(new BigDecimal(aw));
        int sign = new Point(ax, ay).dist2(new Point(bx, by)).compareTo(dw.pow(2));
        assertEquals(sign, RobustPredicates.apolloniusSeparation2d(ax, ay, aw, bx, by, bw));
        assertEquals(sign, RobustPredicates.apolloniusSeparation2d(bx, by, bw, ax, ay, aw));
        assertEquals(sign, RobustPredicatesInterpreted.apolloniusSeparation2d(ax, ay, aw, bx, by, bw));
    }

    @Test
    void lineDirectionsAndEndpointProjections() {
        // Opposite directions, then a one-ulp change of slope.
        double y = 0.75;
        assertEquals(0, RobustPredicates.parallel2d(0, 0, 0.5, 0.5, 1, 1, 0.75, y));
        assertEquals(1, RobustPredicates.parallel2d(0, 0, 0.5, 0.5, 1, 1, 0.75, Math.nextUp(y)));
        assertEquals(-1, RobustPredicates.parallel2d(0, 0, 0.5, 0.5, 1, 1, 0.75, Math.nextDown(y)));
        assertEquals(0, RobustPredicates.projection2d(0, 0, 0.5, 0.5, -y, y));
        assertEquals(1, RobustPredicates.projection2d(0, 0, 0.5, 0.5, -y, Math.nextUp(y)));
        assertEquals(-1, RobustPredicates.projection2d(0, 0, 0.5, 0.5, -y, Math.nextDown(y)));
    }

    @Test
    void bisectorsAtLargeOffsets() {
        double x = 900_000_000.125;
        double y = -x;
        for (double px : new double[]{Math.nextDown(x), x, Math.nextUp(x)}) {
            int expected = Double.compare(px, x);
            double a = x - 0.25, b = x + 0.25;
            assertEquals(expected, RobustPredicates.comparePointPoint(px, y, a, y, b, y));
            // P projects outside both defining segments. The sites are infinite lines.
            assertEquals(expected, RobustPredicates.comparePointLine(px, y, a, y, b, y + 1, b, y + 2));
            assertEquals(expected, RobustPredicates.compareLineLine(px, y,
                    a, y - 2, a, y - 0.5, b, y + 1, b, y + 2));
        }
        assertEquals(0, RobustPredicates.comparePointPoint(x, y, 0.1, 0.2, 0.1, 0.2));
    }

    @Test
    void inexactDifferencesReachTheFullFallback() {
        // Subtracting this offset from 1 loses its low bit. Stage B must defer.
        double t = 0x1p-60;
        int uncertain = RobustPredicates.SIGN_UNCERTAIN;
        assertEquals(uncertain, RobustPredicates.parallel2dStageB(t, t, 1, 1, 0, 0, 0.5, 0.5));
        assertEquals(0, RobustPredicates.parallel2d(t, t, 1, 1, 0, 0, 0.5, 0.5));
        assertEquals(uncertain, RobustPredicates.projection2dStageB(0, t, 1, 1, -1, 1));
        assertEquals(-1, RobustPredicates.projection2d(0, t, 1, 1, -1, 1));
        assertEquals(uncertain, RobustPredicates.comparePointPointStageB(0, 1, -0.5, t, 0.5, t));
        assertEquals(0, RobustPredicates.comparePointPoint(0, 1, -0.5, t, 0.5, t));
        assertEquals(uncertain, RobustPredicates.comparePointLineStageB(0, 1, -0.5, 1, 0.5, t, 0.5, 2));
        assertEquals(0, RobustPredicates.comparePointLine(0, 1, -0.5, 1, 0.5, t, 0.5, 2));
        assertEquals(uncertain, RobustPredicates.compareLineLineStageB(0, 1, -0.5, t, -0.5, 3, 0.5, t, 0.5, 2));
        assertEquals(0, RobustPredicates.compareLineLine(0, 1, -0.5, t, -0.5, 3, 0.5, t, 0.5, 2));
    }

    @Test
    void fractionalCoordinatesMatchExactArithmetic() {
        Random rng = new Random(482);
        for (int i = 0; i < 600; i++) {
            double origin = i % 2 == 0 ? 0 : 9e8;
            double span = i % 2 == 0 ? 1e9 : 100;
            double[] v = rng.doubles(10, -span, span).map(x -> x + origin).toArray();
            double px = v[0], py = v[1], ax = v[2], ay = v[3], bx = v[4], by = v[5];
            double cx = v[6], cy = v[7], dx = v[8], dy = v[9];
            Point p = new Point(px, py), a = new Point(ax, ay), b = new Point(bx, by);
            Point c = new Point(cx, cy), d = new Point(dx, dy);
            Point ab = b.minus(a), cd = d.minus(c);
            checkSeparation(ax, ay, px, bx, by, py);
            int parallel = ab.x.multiply(cd.y).compareTo(ab.y.multiply(cd.x));
            int projection = ab.dot(p.minus(a)).signum();
            int points = p.dist2(a).compareTo(p.dist2(b));
            int pointLine = p.dist2(a).multiply(b.dist2(c)).compareTo(p.lineValue(b, c).pow(2));
            int lines = p.lineValue(a, b).pow(2).multiply(c.dist2(d))
                    .compareTo(p.lineValue(c, d).pow(2).multiply(a.dist2(b)));

            assertEquals(parallel, RobustPredicates.parallel2d(ax, ay, bx, by, cx, cy, dx, dy));
            assertEquals(parallel, RobustPredicatesInterpreted.parallel2d(ax, ay, bx, by, cx, cy, dx, dy));
            assertEquals(projection, RobustPredicates.projection2d(ax, ay, bx, by, px, py));
            assertEquals(projection, RobustPredicatesInterpreted.projection2d(ax, ay, bx, by, px, py));
            assertEquals(points, RobustPredicates.comparePointPoint(px, py, ax, ay, bx, by));
            assertEquals(points, RobustPredicatesInterpreted.comparePointPoint(px, py, ax, ay, bx, by));
            assertEquals(pointLine, RobustPredicates.comparePointLine(px, py, ax, ay, bx, by, cx, cy));
            assertEquals(pointLine, RobustPredicatesInterpreted.comparePointLine(px, py, ax, ay, bx, by, cx, cy));
            assertEquals(lines, RobustPredicates.compareLineLine(px, py, ax, ay, bx, by, cx, cy, dx, dy));
            assertEquals(lines, RobustPredicatesInterpreted.compareLineLine(px, py, ax, ay, bx, by, cx, cy, dx, dy));
        }
    }

    private record Point(BigDecimal x, BigDecimal y) {
        Point(double x, double y) {
            this(new BigDecimal(x), new BigDecimal(y));
        }

        Point minus(Point b) {
            return new Point(x.subtract(b.x), y.subtract(b.y));
        }

        BigDecimal dot(Point b) {
            return x.multiply(b.x).add(y.multiply(b.y));
        }

        BigDecimal dist2(Point b) {
            Point d = minus(b);
            return d.dot(d);
        }

        // Evaluate the implicit line using unshifted coordinates.
        BigDecimal lineValue(Point a, Point b) {
            return x.multiply(a.y.subtract(b.y)).add(y.multiply(b.x.subtract(a.x)))
                    .add(a.x.multiply(b.y)).subtract(a.y.multiply(b.x));
        }
    }

    @Test
    void signedCurvaturePreservesNegativeOrderingAndTies() {
        for (double ka : new double[]{-0.7, -0.0, 0.0, 0.7}) {
            // Quadrupling the squared speed multiplies the denominator by eight.
            for (double kb : new double[]{-0.3, 0.0, 0.3, 8 * ka, Math.nextUp(8 * ka), Math.nextDown(8 * ka)}) {
                checkCurvature(ka, 0.9, kb, 3.6);
            }
        }
        Random rng = new Random(614);
        for (int i = 0; i < 500; i++) {
            checkCurvature(rng.nextGaussian(), 0.1 + rng.nextDouble(),
                    rng.nextGaussian(), 0.1 + rng.nextDouble());
        }
    }

    private static void checkCurvature(double ka, double na, double kb, double nb) {
        // k * |k| is strictly increasing and avoids extracting square roots.
        BigDecimal a = new BigDecimal(ka), b = new BigDecimal(kb);
        int expected = a.multiply(a.abs()).multiply(new BigDecimal(nb).pow(3))
                .compareTo(b.multiply(b.abs()).multiply(new BigDecimal(na).pow(3)));
        assertEquals(expected, RobustPredicates.compareCurvature(ka, na, kb, nb));
        assertEquals(expected, RobustPredicatesInterpreted.compareCurvature(ka, na, kb, nb));
    }
}
