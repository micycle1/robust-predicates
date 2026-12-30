package com.github.micycle1.robustpredicates.predicates;

import com.github.micycle1.robustpredicates.expansion.StageB;
import com.github.micycle1.robustpredicates.expansion.StageD;
import com.github.micycle1.robustpredicates.expr.Expression;
import com.github.micycle1.robustpredicates.expr.Expressions;
import com.github.micycle1.robustpredicates.filter.SemiStaticFilter;
import com.github.micycle1.robustpredicates.filter.StagedPredicate;
import com.github.micycle1.robustpredicates.filter.ZeroFilter;

/**
 * The standard predicates as interpreted staged chains (stage A semi-static
 * filter, zero-filter, stage B, then exact stage D), built directly from the
 * expression trees at class-load time.
 *
 * <p>Sign conventions are documented on {@link Expressions}. The generated
 * flat routines in the {@code robust-predicates} module
 * ({@code com.github.micycle1.robustpredicates.RobustPredicates}) are the
 * specialization of exactly these chains and agree with them bit for bit.
 */
public final class RobustPredicatesInterpreted {

    public static final StagedPredicate ORIENT2D = chain(Expressions.ORIENT2D);
    public static final StagedPredicate ORIENT3D = chain(Expressions.ORIENT3D);
    public static final StagedPredicate INCIRCLE = chain(Expressions.INCIRCLE);
    public static final StagedPredicate INSPHERE = chain(Expressions.INSPHERE);

    public static final StagedPredicate DIAMETRAL_CIRCLE_2D = chain(Expressions.DIAMETRAL_CIRCLE_2D);

    public static final StagedPredicate APOLLONIUS_SEPARATION_2D = chain(Expressions.APOLLONIUS_SEPARATION_2D);
    public static final StagedPredicate PARALLEL2D = chain(Expressions.PARALLEL2D);
    public static final StagedPredicate PROJECTION2D = chain(Expressions.PROJECTION2D);
    public static final StagedPredicate COMPARE_POINT_POINT = chain(Expressions.COMPARE_POINT_POINT);
    public static final StagedPredicate COMPARE_POINT_LINE = chain(Expressions.COMPARE_POINT_LINE);
    public static final StagedPredicate COMPARE_LINE_LINE = chain(Expressions.COMPARE_LINE_LINE);
    private static final StagedPredicate CURVATURE_MAGNITUDE = new StagedPredicate(
            new SemiStaticFilter(Expressions.CURVATURE_MAGNITUDE), new StageD(Expressions.CURVATURE_MAGNITUDE));

    private RobustPredicatesInterpreted() {
    }

    private static StagedPredicate chain(Expression expression) {
        return new StagedPredicate(
                new SemiStaticFilter(expression),
                new ZeroFilter(expression),
                new StageB(expression),
                new StageD(expression));
    }

    /**
     * Positive iff {@code c} is to the left of the directed line
     * {@code a -> b} (counterclockwise {@code abc}, y axis up); zero iff
     * collinear.
     */
    public static int orient2d(double ax, double ay, double bx, double by,
                               double cx, double cy) {
        return ORIENT2D.apply(new double[] {ax, ay, bx, by, cx, cy});
    }

    /**
     * Positive iff {@code d} lies below the plane through {@code a, b, c},
     * where "below" means {@code a, b, c} appear counterclockwise when viewed
     * from above the plane; zero iff coplanar.
     */
    public static int orient3d(double ax, double ay, double az,
                               double bx, double by, double bz,
                               double cx, double cy, double cz,
                               double dx, double dy, double dz) {
        return ORIENT3D.apply(new double[] {ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz});
    }

    /**
     * Positive iff {@code d} is inside the circle through {@code a, b, c}
     * (counterclockwise {@code abc}, y axis up); zero iff cocircular.
     */
    public static int incircle(double ax, double ay, double bx, double by,
                               double cx, double cy, double dx, double dy) {
        return INCIRCLE.apply(new double[] {ax, ay, bx, by, cx, cy, dx, dy});
    }

    /**
     * Positive iff {@code e} is inside the sphere through {@code a, b, c, d},
     * where the four points are ordered so that {@code orient3d(a, b, c, d)}
     * is positive; zero iff cospherical.
     */
    public static int insphere(double ax, double ay, double az,
                               double bx, double by, double bz,
                               double cx, double cy, double cz,
                               double dx, double dy, double dz,
                               double ex, double ey, double ez) {
        return INSPHERE.apply(new double[] {
                ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, ex, ey, ez});
    }

    /** Sign of squared centre distance minus squared weight difference. */
    public static int apolloniusSeparation2d(double ax, double ay, double aw, double bx, double by, double bw) {
        return APOLLONIUS_SEPARATION_2D.apply(new double[] {ax, ay, aw, bx, by, bw});
    }

    /** Sign of AB cross CD. Zero for parallel line sites. */
    public static int parallel2d(double ax, double ay, double bx, double by,
                                 double cx, double cy, double dx, double dy) {
        return PARALLEL2D.apply(new double[] {ax, ay, bx, by, cx, cy, dx, dy});
    }

    /** Sign of AP dot AB. Negative if P projects behind A. */
    public static int projection2d(double ax, double ay, double bx, double by, double px, double py) {
        return PROJECTION2D.apply(new double[] {ax, ay, bx, by, px, py});
    }

    /** Negative if P is closer to point site A than B. */
    public static int comparePointPoint(double px, double py, double ax, double ay, double bx, double by) {
        return COMPARE_POINT_POINT.apply(new double[] {px, py, ax, ay, bx, by});
    }

    /** Negative if P is closer to point A than line BC. Requires B and C distinct. */
    public static int comparePointLine(double px, double py, double ax, double ay,
                                       double bx, double by, double cx, double cy) {
        return COMPARE_POINT_LINE.apply(new double[] {px, py, ax, ay, bx, by, cx, cy});
    }

    /** Negative if P is closer to line AB than CD. Each line needs two distinct points. */
    public static int compareLineLine(double px, double py, double ax, double ay,
                                      double bx, double by, double cx, double cy, double dx, double dy) {
        return COMPARE_LINE_LINE.apply(new double[] {px, py, ax, ay, bx, by, cx, cy, dx, dy});
    }

    /** Compares signed Voronoi edge curvatures with positive squared speeds na and nb. */
    public static int compareCurvature(double ka, double na, double kb, double nb) {
        int sa = (int) Math.signum(ka);
        int sb = (int) Math.signum(kb);
        if (sa != sb) return Integer.compare(sa, sb);
        if (sa == 0) return 0;
        return sa * CURVATURE_MAGNITUDE.apply(new double[] {ka, na, kb, nb});
    }
}
