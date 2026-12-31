[![](https://jitpack.io/v/micycle1/robust-predicates.svg)](https://jitpack.io/#micycle1/robust-predicates)

# Robust Predicates

This is a Java library of exact geometric predicates, together with the code generator that produces them.

A geometric predicate, such as an orientation or in-circle test, is the sign of a polynomial in the input coordinates. Evaluated naively in `double`, that sign can be wrong for nearly degenerate inputs, which is enough to break a Delaunay triangulation or a convex hull. The predicates here are adaptive: most calls are decided by an ordinary floating-point evaluation with an error bound, and exact arithmetic is used only when that is inconclusive.

To define a predicate you write its polynomial, and the framework derives the error bound and the exact fallback from it. The method follows [*Fast Floating-Point Filters for Robust Predicates*](https://doi.org/10.1007/s10543-023-00975-x) (Bartels, Fisikopoulos and Weiser, 2023), using [Shewchuk](https://www.cs.cmu.edu/~quake/robust.html)'s expansion arithmetic for the exact stages. Differences from the paper are recorded in the [algorithm changelog](CHANGELOG.md).

## Modules

| Module | Contents | You need it to |
| --- | --- | --- |
| `predicates` | The generated `RobustPredicates` class and its expansion arithmetic. No dependencies. | Use the predicates. |
| `framework` | Expression parser, error-bound derivation, filters, exact stages, code generator. | Define or modify predicates. |

Both require Java 17 or later.

## Using the predicates

```java
import com.github.micycle1.robustpredicates.RobustPredicates;

int turn = RobustPredicates.orient2d(ax, ay, bx, by, cx, cy);        // 1, 0 or -1
int side = RobustPredicates.incircle(ax, ay, bx, by, cx, cy, dx, dy);
```

Every predicate takes points as consecutive `double` coordinates and returns `1`, `0` or `-1`. The sign is exact for finite inputs within the [supported arithmetic range](#supported-arithmetic-range).

### Core predicates

Sign conventions follow Shewchuk's `predicates.c`.

| Method | Positive | Negative | Zero |
| --- | --- | --- | --- |
| `orient2d(a, b, c)` | `c` left of the line `a → b` | right | collinear |
| `orient3d(a, b, c, d)` | `d` below the plane `abc` ¹ | above | coplanar |
| `incircle(a, b, c, d)` | `d` inside the circle `abc` ² | outside | cocircular |
| `insphere(a, b, c, d, e)` | `e` inside the sphere `abcd` ³ | outside | cospherical |
| `diametralCircle2d(a, b, p)` | `p` outside the circle with diameter `ab` | **inside** | on the circle |

1. "Below" means that `a`, `b`, `c` appear counterclockwise when seen from above.
2. For counterclockwise `a`, `b`, `c`.
3. When `orient3d(a, b, c, d)` is positive.

The 2D descriptions assume the y-axis points up. With screen coordinates (y down), left and right swap, as do clockwise and counterclockwise.

### Voronoi predicates

These compare Voronoi sites (points and lines) and edges. A line site is the infinite line through two distinct points.

| Method | Result |
| --- | --- |
| `apolloniusSeparation2d(ax, ay, aw, bx, by, bw)` | Sign of squared centre distance minus squared weight difference. At zero or below, the larger weight dominates. Identical sites tie. |
| `parallel2d(A, B, C, D)` | Sign of AB × CD. Zero if the lines are parallel. |
| `projection2d(A, B, P)` | Sign of AP · AB. Negative if P projects behind A, zero if onto A. |
| `comparePointPoint(P, A, B)` | Which is closer to P: point A or point B? |
| `comparePointLine(P, A, B, C)` | Which is closer to P: point A or line BC? |
| `compareLineLine(P, A, B, C, D)` | Which is closer to P: line AB or line CD? |
| `compareCurvature(ka, na, kb, nb)` | Compares the signed curvatures of edges A and B. |

The comparisons return `-1` if the first is smaller (closer), `0` for a tie and `1` if the second is smaller.

For `compareCurvature`, `k` is the signed cross product of the edge's first and second derivatives and `n` is its squared speed (positive). It compares `k / n^(3/2)` without taking a square root, and is exact for the `double` values of `k` and `n` that you pass in.

### Comparing constructed roots

`QuadraticRoot(a, b, c, branch)` selects a real root of `a*t*t + 2*b*t + c` by the sign of its derivative (`-1` or `+1`). Either branch selects a repeated root. For a linear equation the branch must match the sign of `b`. Use `compareTo` to order two roots and `signum` to compare one with zero.

The coefficients are `BigDecimal` values. To retain the exact binary input values, construct them with `new BigDecimal(double)` before computing differences or products. The comparison uses exact arithmetic and avoids taking square roots.

## Installing

The library is published on [JitPack](https://jitpack.io/#micycle1/robust-predicates):

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>

<dependency>
  <groupId>com.github.micycle1.robust-predicates</groupId>
  <artifactId>robust-predicates</artifactId>
  <version>VERSION</version>
</dependency>
```

Replace `VERSION` with a [release tag](https://github.com/micycle1/robust-predicates/tags) or a commit hash.

- For the framework, use the artifact `robust-predicates-framework` in the same group. It brings `robust-predicates` with it.
- For both modules through one dependency, use `com.github.micycle1:robust-predicates` (note the shorter `groupId`).

## How it works

A predicate is evaluated in up to four stages, and returns as soon as one of them can determine the sign.

- **Stage A** evaluates the polynomial in `double` and compares the result with a forward error bound derived from the expression. This decides most inputs.
- **The zero filter** looks for inputs that are exactly zero for a simple reason, such as two coincident points.
- **Stage B** applies when the coordinate differences (`ax - dx` and so on) can be computed without rounding error. It evaluates the rest of the polynomial exactly, using shorter expansions than stage D.
- **Stage D** evaluates the whole polynomial in expansion arithmetic.

The names A, B and D come from Shewchuk. There is no stage C here.

The generated methods are straight-line Java, with the error-bound constants and scratch buffer offsets written in as literals. The framework can also interpret the same stages at run time, and the tests compare the two.

`compareCurvature` is slightly different. It first compares the signs of `ka` and `kb`. If they are equal and nonzero, it compares the squared magnitudes using stages A and D.

## Adding a predicate

A predicate is defined by a method name, a parameter list and a polynomial. As an example, here is how to add a test of a point against the sphere with diameter `ab`.

**1. Define it** in [`Expressions`](framework/src/main/java/com/github/micycle1/robustpredicates/expr/Expressions.java) and add it to the `SPECS` list in the same file:

```java
public static final PredicateSpec DIAMETRAL_SPHERE_3D_SPEC = new PredicateSpec(
        "diametralSphere3d",
        List.of("ax", "ay", "az", "bx", "by", "bz", "px", "py", "pz"),
        """
        apx = ax - px
        apy = ay - py
        apz = az - pz
        bpx = bx - px
        bpy = by - py
        bpz = bz - pz
        apx * bpx + apy * bpy + apz * bpz
        """,
        "Negative iff p lies inside the sphere with diameter ab; zero iff on it.");
```

**2. Generate** the Java, from the repository root:

```sh
mvn -Pcodegen -pl framework -am process-classes
```

This rewrites `RobustPredicates.java`, which now contains `RobustPredicates.diametralSphere3d(...)`. The file is checked in, so commit the new version and don't edit it by hand.

**3. Test it** against exact `BigDecimal` arithmetic, including degenerate and nearly degenerate inputs ([`VoronoiPredicateTest`](framework/src/test/java/com/github/micycle1/robustpredicates/VoronoiPredicateTest.java) is an example). Then run `mvn test`, which also checks that the generated file is up to date.

You can also add the predicate to [`RobustPredicatesInterpreted`](framework/src/main/java/com/github/micycle1/robustpredicates/predicates/RobustPredicatesInterpreted.java).

### The expression language

An expression is any number of `name = expression` lines followed by a final line giving the result. It may use `+`, `-`, `*`, parentheses, non-negative numbers and `//` comments, plus two shorthands:

- `det2(a, b, c, d)` for `a * d - b * c`
- `sumSq(x, y)` for `x * x + y * y` (also accepts three arguments)

There is no division or unary minus.

### Restrictions and advice

- The result must be a sum or difference at the top level. For a product, evaluate the factors as separate predicates and multiply their signs.
- Nothing is simplified or reordered. The way you write the polynomial affects both the error bound and the cost of the exact stages.
- Subtract a common point from the coordinates first (`ax - px`) if you can. This tightens the error bound and lets stage B apply.
- The cost of the exact stages grows quickly with the degree of the polynomial. For scale, stage D of `insphere` uses a buffer of 49,088 doubles.
- Parameter names are copied into the generated Java. Avoid `s`, `buf`, and `v`, `d` or `e` followed by digits, which can clash with local variables there.

## Using the framework without generating code

You can also build the stages at run time and call them directly. This is much slower than generated code, but convenient for trying out an expression.

```java
Expression e = ExpressionParser.parse(
        "(bx - ax) * (cy - ay) - (cx - ax) * (by - ay)",
        List.of("ax", "ay", "bx", "by", "cx", "cy"));

StagedPredicate orient = new StagedPredicate(
        new SemiStaticFilter(e), new ZeroFilter(e), new StageB(e), new StageD(e));

int sign = orient.apply(new double[] {0, 0, 1, 0, 0, 1});   // 1
```

To generate a separate class instead of extending `RobustPredicates`, call `CodeGenerator.generateClass(packageName, className, specs)`. If you use a package other than `com.github.micycle1.robustpredicates`, add an import for `ExpansionArithmetic` to the output.

The framework also has static filters, for when you know bounds on the coordinates in advance. They compute one error bound for the whole domain instead of one per call. `StaticFilter` takes fixed bounds, and `AlmostStaticFilter` widens its bounds as you give it points. Put either one before `StageD` in a `StagedPredicate`. The code generator does not use them.

## Supported arithmetic range

Coordinates must be finite. Stage A guards against underflow, but stages B and D are exact only if no intermediate value overflows and no product, or its rounding error, underflows. The predicates do not check for this.

For example, with `m = Double.MIN_NORMAL`, `orient2d(0, 0, m, 0, 0, m)` should be positive, but `m * m` is too small to represent as a `double` and the sign is lost.

## Building and benchmarks

```sh
mvn test
```

[predicates/BENCHMARKS.md](predicates/BENCHMARKS.md) compares performance with [JTS](https://github.com/locationtech/jts) and [ProGAL](https://github.com/Bio7/ProGAL) and describes how to run the benchmarks.

## License

[MIT](LICENSE)
