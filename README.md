[![](https://jitpack.io/v/micycle1/robust-predicates.svg)](https://jitpack.io/#micycle1/robust-predicates)

# Robust Predicates

A Java framework for generating **adaptive exact geometric predicates**.

This project implements the approach described in [*Fast Floating-Point Filters for Robust Predicates*](https://doi.org/10.1007/s10543-023-00975-x): predicates are evaluated first with fast floating-point filters, then fall back to expansion arithmetic only when the sign cannot be certified.

For finite inputs within the [supported arithmetic range](#supported-arithmetic-range),
the generated predicates return the exact sign of their defining expression:

- `1` — positive
- `0` — exactly zero
- `-1` — negative

This is useful for geometric algorithms such as Delaunay triangulation, convex hull construction, and mesh generation, where an incorrect sign near a degeneracy can cause failures.

See the [algorithm changelog](CHANGELOG.md) for differences from the paper and changes to the expansion algorithms.

## What this repository contains

The repository has two Maven modules.

`predicates` is the dependency-free runtime library. It contains the generated `RobustPredicates` class and its expansion-arithmetic support code. This is the only module needed when using the predicates in an application.

`framework` is the predicate-generation framework. It parses predicate expressions, derives floating-point error bounds, builds exact expansion-arithmetic fallbacks, and generates the flat Java routines included in `predicates`. Use it when defining or modifying predicates.

## Included predicates

The generated `RobustPredicates` class provides the following core predicates and [Voronoi predicates](#voronoi-predicates).

- `orient2d`
- `orient3d`
- `incircle`
- `insphere`
- `diametralCircle2d`

```java
import com.github.micycle1.robustpredicates.RobustPredicates;

int orientation = RobustPredicates.orient2d(ax, ay, bx, by, cx, cy);
int circle = RobustPredicates.incircle(ax, ay, bx, by, cx, cy, dx, dy);
int sphere = RobustPredicates.insphere(
    ax, ay, az,
    bx, by, bz,
    cx, cy, cz,
    dx, dy, dz,
    ex, ey, ez
);
```

Sign conventions follow Shewchuk's `predicates.c` conventions:

- `orient2d(a, b, c)` is positive when `c` is to the left of the directed line `a → b`; zero means the points are collinear.
- `orient3d(a, b, c, d)` is positive when `d` lies below the oriented plane through `a`, `b`, and `c`; zero means the points are coplanar.
- `incircle(a, b, c, d)` is positive when `d` lies inside the circumcircle of counterclockwise `a`, `b`, and `c`; zero means cocircular.
- `insphere(a, b, c, d, e)` is positive when `e` lies inside the sphere through `a`, `b`, `c`, and `d`, provided `orient3d(a, b, c, d)` is positive; zero means cospherical.
- `diametralCircle2d(a, b, p)` is negative when `p` lies inside the circle with diameter `ab`; zero means `p` lies on that circle.

The 2D descriptions assume a conventional coordinate system with the y-axis pointing upward. For screen coordinates, where y increases downward, the geometric interpretation of positive and negative orientation is reversed.

### Voronoi predicates

Pass each point as two `double` coordinates in x, y order. For distance
comparisons, `-1` means the first site is closer to P, `0` means a tie,
and `1` means the second site is closer. A line site extends infinitely
through two distinct points.

| Method | Meaning |
| --- | --- |
| `apolloniusSeparation2d(ax, ay, aw, bx, by, bw)` | Sign of squared centre distance minus squared weight difference. At zero or below, the larger weight dominates. Identical sites tie. |
| `parallel2d(A, B, C, D)` | Sign of AB × CD. Zero for parallel line sites. |
| `projection2d(A, B, P)` | Sign of AP · AB. Negative if P projects behind A, zero if it projects onto A. |
| `comparePointPoint(P, A, B)` | Compare distances to point sites A and B. |
| `comparePointLine(P, A, B, C)` | Compare distances to point A and line BC. |
| `compareLineLine(P, A, B, C, D)` | Compare distances to lines AB and CD. |
| `compareCurvature(ka, na, kb, nb)` | Compare signed edge curvatures. Negative if A has smaller signed curvature. |

For curvature, `k` is the signed cross product of the first and second
derivatives and `n` is the positive squared speed. The predicate compares
values of `k / n^(3/2)` without computing a square root.

```java
// Zero places P on the bisector of point A and the supporting line of BC.
int side = RobustPredicates.comparePointLine(px, py, ax, ay, bx, by, cx, cy);
```

### Comparing constructed roots

`QuadraticRoot(a, b, c, branch)` selects a real root of `a*t*t + 2*b*t + c` by the sign of its derivative (`-1` or `+1`). Either branch selects a repeated root. For a linear equation the branch must match the sign of `b`. Use `compareTo` to order two roots and `signum` to compare one with zero.

The coefficients are `BigDecimal` values. To retain the exact binary input values, construct them with `new BigDecimal(double)` before computing differences or products. The comparison uses exact arithmetic and avoids taking square roots.

## How it works

The framework derives a staged evaluator from each polynomial expression tree.

1. **Floating-point filter**  
   Evaluates the expression in `double` arithmetic and compares the result with an automatically derived forward error bound. Most inputs are resolved here.

2. **Zero-filter**
   Checks input equalities that prove exact zero without expansion arithmetic.

3. **Exact-difference expansion stage**
   Checks coordinate differences for rounding. With exact differences,
   `orient2d`, `diametralCircle2d`, `parallel2d` and `projection2d` compare the two products directly,
   using fused multiply-add residuals for ties when their range permits.
   Other predicates can use shorter expansions.

4. **Full expansion-arithmetic stage**
   Uses Shewchuk-style floating-point expansions to determine the exact sign.

Signed curvature first compares the signs of the two cross products.
For equal nonzero signs it compares squared magnitudes, reversing the order
for negative curvatures. This polynomial needs only stages A and D.

Only uncertain inputs proceed to the next stage. Within the supported range, the final stage is exact and returns `-1`, `0`, or `1`.

The generated implementation is straight-line Java with embedded error-bound
constants. The interpreter and generator share an expansion plan. It selects
arithmetic routines and assigns each intermediate a buffer slice that can be
reused after the final operation that reads it.

## Benchmarks

JMH micro-benchmarks compare these predicates against the equivalent robust predicates in [JTS](https://github.com/locationtech/jts) and [ProGAL](https://github.com/Bio7/ProGAL). See [predicates/BENCHMARKS.md](predicates/BENCHMARKS.md) for methodology, results, and how to run them.

## Defining a predicate

Predicates are written as simple expressions with optional named intermediate values.

```java
PredicateSpec spec = new PredicateSpec(
    "incircle",
    List.of("ax", "ay", "bx", "by", "cx", "cy", "dx", "dy"),
    """
    adx = ax - dx
    ady = ay - dy
    bdx = bx - dx
    bdy = by - dy
    cdx = cx - dx
    cdy = cy - dy
    alift = sumSq(adx, ady)
    blift = sumSq(bdx, bdy)
    clift = sumSq(cdx, cdy)
    bcdet = det2(bdx, bdy, cdx, cdy)
    acdet = det2(adx, ady, cdx, cdy)
    abdet = det2(adx, ady, bdx, bdy)
    alift * bcdet - blift * acdet + clift * abdet
    """,
    "Positive iff d lies inside the circumcircle through a, b, and c."
);
```

Expressions support `+`, `-`, `*`, and parentheses. Two helpers are also available:

- `det2(a, b, c, d)` expands to `a * d - b * c`
- `sumSq(x, y)` expands to `x * x + y * y`
- `sumSq(x, y, z)` expands to `(x * x + y * y) + z * z`

The written operation order is preserved. Expressions are not algebraically simplified or reassociated, because evaluation order affects both the derived error bound and the exact fallback structure.

Add a specification to `Expressions.SPECS`, then regenerate the runtime predicates:

```sh
mvn -Pcodegen -pl framework -am process-classes
```

This writes the generated `RobustPredicates.java` file into the `predicates` module.

## Static filters

The framework also supports static filters for algorithms with known coordinate bounds.

A `StaticFilter` computes one error bound for a known coordinate domain. An `AlmostStaticFilter` maintains coordinate extrema incrementally and refreshes that bound as needed. These filters can reduce per-call work in batch or incremental geometric algorithms.

## Building

```sh
mvn test
```

Regenerate the checked-in predicate source:

```sh
mvn -Pcodegen -pl framework -am process-classes
```

## Using via JitPack

This repository is published on [JitPack](https://jitpack.io/#micycle1/robust-predicates). Add JitPack's repository once:

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>
```

Then add one of the dependencies below. Replace `VERSION` with a [release tag](https://github.com/micycle1/robust-predicates/tags) (recommended) or a commit hash.

**Predicates only** (the usual choice; no runtime dependencies):

```xml
<dependency>
  <groupId>com.github.micycle1.robust-predicates</groupId>
  <artifactId>robust-predicates</artifactId>
  <version>VERSION</version>
</dependency>
```

**Framework only** (for defining or generating predicates; it depends on `robust-predicates`, so that comes with it):

```xml
<dependency>
  <groupId>com.github.micycle1.robust-predicates</groupId>
  <artifactId>robust-predicates-framework</artifactId>
  <version>VERSION</version>
</dependency>
```

**Both modules** through one dependency (note the shorter `groupId`):

```xml
<dependency>
  <groupId>com.github.micycle1</groupId>
  <artifactId>robust-predicates</artifactId>
  <version>VERSION</version>
</dependency>
```

## Supported arithmetic range

Use finite coordinates. Stage A protects its sign comparison against
underflow and can defer to expansion arithmetic. For stages B and D, all
intermediates must stay finite, and products and their rounding residuals
must be representable without loss to underflow. The driver does not detect
violations of these conditions.

For example, with `m = Double.MIN_NORMAL`, the exact determinant of
`orient2d(0, 0, m, 0, 0, m)` is positive, but `m * m` is smaller than
the smallest positive binary64 value. Stage A defers and the expansion
fallback cannot recover that sign.

Runtime arithmetic uses `double` and `Math.fma` for product tails. The
framework derives filter coefficients with exact arithmetic during generation.
