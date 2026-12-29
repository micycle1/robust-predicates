# Algorithm changelog

This log tracks where the Java implementation differs from or extends
[Bartels, Fisikopoulos and Weiser, *Fast floating-point filters for robust predicates* (2023)](https://doi.org/10.1007/s10543-023-00975-x).
Sections 2.2–2.3 describe expansion arithmetic and sign evaluation. Section 4.1
describes configurable stages in C++. The paper leaves the expansion buffer
layout open, so storage comparisons below use an earlier Java revision.

## Unreleased

### Voronoi predicates

Added `parallel2d`, `projection2d`, `comparePointPoint`, `comparePointLine`,
`compareLineLine` and `compareCurvature` to the generated and interpreted
APIs. The site comparisons use translated coordinates. Signed curvature
uses a polynomial comparison of squared magnitudes after checking signs.

### Expansion storage measurements

The table compares main buffer capacities in doubles from `7941702` to
`e513b19`. Scalar Stage B specialization and reuse of dead intermediates
both contribute. Temporary arrays are included separately in the
[JMH allocation measurements](predicates/BENCHMARKS.md#exact-stages-on-windows-temurin-1901).

| Predicate | Stage B | Stage D |
| --- | ---: | ---: |
| `orient2d` | 8 → 0 | 24 → 20 |
| `orient3d` | 73 → 40 | 434 → 312 |
| `incircle` | 214 → 140 | 2,100 → 1,596 |
| `diametralCircle2d` | 8 → 0 | 24 → 20 |
| `insphere` | 2,972 → 2,108 | 64,664 → 49,088 |
| Degree-six line-distance comparison | 400 → 348 | 13,728 → 13,638 |

### Product merge storage

Recursive products and triangular squares copy only the left partial result
when merging. The right input stays ahead of the write cursor. Two-component
squares reuse their six output slots for intermediate arithmetic. Neither
change requires a larger main buffer.

### Reuse scratch slices

The planner reuses gaps between live expansions after the final consumer
of each value. Every output remains disjoint from both inputs. Generated
methods retain constant offsets and allocate no runtime layout metadata.

### Scalar Stage B operations

Checked differences stay scalar. Products of scalars use TwoProduct and
mixed products use ScaleExpansion. The Stage B methods for orient2d and
diametralCircle2d compare two rounded products and, on ties, their FMA
residuals without allocating expansion arrays. Unsafe ties defer to Stage D.
The supported input range of the complete predicate is unchanged.

### Shared expansion planning

The expansion planner selects kernels, operand order and scratch slices once
per expression. The interpreter and generator consume the same immutable
instruction format for stages B and D.

### Stage A sign extraction

Generated and interpreted filters use a single magnitude comparison and
`Math.copySign` to return the certified sign. The protected comparison
remains strict on both sides of the bound.

### Structural zero-filter

The standard interpreted and generated chains now check for exact zero
after Stage A defers. They use the same rules for leaf comparisons, sums,
differences and products. The interpreted stage indices are now 0 (A),
1 (zero), 2 (B) and 3 (D). Custom stage sequences are unchanged.

### Delay Stage B storage

Stage B checks every difference before allocating scratch space. Generated
methods retain checked differences in locals. The interpreter recomputes
each subtraction when needed. Triangle containment stops on the first
excluding edge and the diametral circle wrapper checks endpoints directly.

### Interval bounds and input range

Interval propagation uses zero as the minimum of a square or absolute value
when its input spans zero. The README and generated API describe the range
conditions for expansion arithmetic.

### Exact filter coefficients

The framework evaluates the error rules at unit roundoff using exact dyadic
arithmetic. It rounds the two root constants separately, with strict rounding
for the first inequality. Only the final binary64 literal reaches generated
code. The framework API now exposes a Dyadic through `ErrorTerm.a()`.

| Generated predicate | Root multiplier |
| --- | --- |
| `orient2d` and `diametralCircle2d` | `0x1.7fffffe95f621p-52` |
| `orient3d` | `0x1.bffffff4afb14p-51` |
| `incircle` | `0x1.3ffffff4afb14p-50` |
| `insphere` | `0x1.fffffff4afb19p-50` |

### Protected filter bounds

Stage A keeps each product guard in evaluation order and adds the smallest
positive subnormal to the final bound. Protected filters accept only strict
separation from zero, following Theorem 1, part 2.

### 2026-12-29 · Reduce expansion storage (`f7bfb9e`)

Both the interpreter and the Java generator use these optimizations in stages B
and D. Stage A, its error bounds and the supported input range are unchanged.

- **Sign-only final sums and differences.** Previously, the evaluator wrote the
  final expansion into a dedicated slice and scanned it for the sign. It now
  keeps the running sum and the last nonzero rounding residual. If the leading
  terms cancel, that residual decides the sign. Intermediate sums still produce
  expansions because later operations need their components.
- **Symmetric squaring.** Previously, only two-component squares had a
  specialized routine. For a repeated operand of length `n`, the evaluator now
  computes each diagonal product once and doubles each distinct off-diagonal
  product. Each product contributes at most two components, so a square reserves
  `n(n + 1)` doubles instead of `2n²`. A 16-component square needs 272 slots
  instead of 512. This relies on exact doubling within the supported range.

#### Main buffer capacity

Each cell gives the number of doubles reserved per invocation of that stage,
before (`d6f5e0b`) and after (`f7bfb9e`). The counts exclude temporary arrays
used to merge partial products. They do not measure runtime or total allocation.

| Predicate | Stage B | Stage D |
| --- | ---: | ---: |
| `orient2d` | 12 → 8 | 40 → 24 |
| `orient3d` | 97 → 73 | 626 → 434 |
| `incircle` | 310 → 214 | 3,252 → 2,100 |
| `diametralCircle2d` | 12 → 8 | 40 → 24 |
| `insphere` | 4,124 → 2,972 | 92,312 → 64,664 |
| Degree-six line-distance comparison (test case) | 1,128 → 400 | 50,304 → 13,728 |

The [arithmetic tests](framework/src/test/java/com/github/micycle1/robustpredicates/expansion/ExpansionArithmeticTest.java)
check cancellation, exact square values and output bounds.
The [degree-six regression test](framework/src/test/java/com/github/micycle1/robustpredicates/expansion/ExpansionOptimizationTest.java)
checks signs against `BigDecimal` and verifies the stage D capacity.

## Java baseline (`d6f5e0b`)

The [Java generator](framework/src/main/java/com/github/micycle1/robustpredicates/codegen/CodeGenerator.java)
emits a fixed sequence for each generated predicate. Stage A applies a semi-static
filter. Stage B uses shorter expansions if the input differences are exact.
Otherwise stage D evaluates the full expression. The framework also supports
[custom stage sequences](framework/src/main/java/com/github/micycle1/robustpredicates/filter/StagedPredicate.java).
