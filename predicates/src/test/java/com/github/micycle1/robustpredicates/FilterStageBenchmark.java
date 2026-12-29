package com.github.micycle1.robustpredicates;

import org.openjdk.jmh.annotations.*;

import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;

/** Isolate the generated stages using the same inputs as the complete driver. */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
@State(Scope.Thread)
public class FilterStageBenchmark {
    @Param({"uniform", "grid", "duplicate", "collinear", "ulp", "offset", "inexact"})
    public String dist;

    private final double[][] inputs = new double[4096][6];
    private int index;

    @Setup
    public void setup() {
        var rng = new SplittableRandom(791);
        for (double[] p : inputs) {
            for (int i = 0; i < p.length; i++) {
                p[i] = dist.equals("grid") ? rng.nextInt(8) : rng.nextDouble(-1, 1);
            }
            double x = rng.nextInt(1, 1024);
            switch (dist) {
                case "uniform", "grid" -> { }
                case "duplicate" -> System.arraycopy(p, 0, p, 4, 2);
                case "collinear", "ulp" -> {
                    p[0] = p[1] = 0;
                    p[2] = p[3] = x;
                    p[4] = 2 * x;
                    p[5] = dist.equals("ulp") ? Math.nextUp(p[4]) : p[4];
                }
                case "offset" -> {
                    for (int i = 0; i < p.length; i++) p[i] += 0x1p48;
                }
                case "inexact" -> {
                    // Collinear, with a nonzero subtraction tail on the first check.
                    p[0] = p[1] = 0x1p-80;
                    p[2] = p[3] = x;
                    p[4] = p[5] = 2 * x;
                }
                default -> throw new IllegalArgumentException(dist);
            }
        }
    }

    private double[] next() {
        return inputs[index++ & (inputs.length - 1)];
    }

    @Benchmark
    public int adaptive() {
        double[] p = next();
        return RobustPredicates.orient2d(p[0], p[1], p[2], p[3], p[4], p[5]);
    }

    @Benchmark
    public int stageA() {
        double[] p = next();
        return RobustPredicates.orient2dStageA(p[0], p[1], p[2], p[3], p[4], p[5]);
    }

    @Benchmark
    public int stageB() {
        double[] p = next();
        return RobustPredicates.orient2dStageB(p[0], p[1], p[2], p[3], p[4], p[5]);
    }

    /** The first checked difference is dx - ex, i.e. p[2] - p[0]. */
    @Benchmark
    public int insphereStageB() {
        double[] p = next();
        return RobustPredicates.insphereStageB(1, 0, 0, 0, 1, 0, 0, 0, 1,
                p[2], p[3], p[4], p[0], p[1], p[5]);
    }

    @Benchmark
    public int insphereStageD() {
        double[] p = next();
        return RobustPredicates.insphereStageD(1, 0, 0, 0, 1, 0, 0, 0, 1,
                p[2], p[3], p[4], p[0], p[1], p[5]);
    }

    @Benchmark
    public int diametralStageB() {
        double[] p = next();
        return RobustPredicates.diametralCircle2dStageB(p[0], p[1], p[2], p[3], p[4], p[5]);
    }

    @Benchmark
    public int stageD() {
        double[] p = next();
        return RobustPredicates.orient2dStageD(p[0], p[1], p[2], p[3], p[4], p[5]);
    }
}
