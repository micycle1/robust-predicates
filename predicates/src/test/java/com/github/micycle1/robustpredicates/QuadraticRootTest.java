package com.github.micycle1.robustpredicates;

import java.math.BigDecimal;
import java.util.Random;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QuadraticRootTest {
    private static QuadraticRoot root(long a, long b, long c, int branch) {
        return new QuadraticRoot(BigDecimal.valueOf(a), BigDecimal.valueOf(b), BigDecimal.valueOf(c), branch);
    }

    @Test
    void comparesAcrossBranchesAndDegrees() {
        var two = root(0, -1, 4, -1);
        assertEquals(0, two.compareTo(root(1, -2, 4, 1)));
        assertEquals(0, two.compareTo(root(-1, 0, 4, -1)));
        assertEquals(0, root(1, 0, -2, 1).compareTo(root(-3, 0, 6, -1)));
        assertEquals(1, root(1, 0, -2, -1).compareTo(root(1, 0, -3, -1)));
        assertEquals(-1, root(1, 0, -2, 1).compareTo(root(1, -1, -1, 1)));
        assertEquals(0, root(1, 1, 0, 1).signum());
        assertThrows(IllegalArgumentException.class, () -> root(0, 1, 2, -1));
        assertThrows(IllegalArgumentException.class, () -> root(1, 0, 2, 1));
        var above = new QuadraticRoot(BigDecimal.ONE, BigDecimal.ZERO, new BigDecimal(-4).subtract(new BigDecimal(Double.MIN_VALUE)), 1);
        assertEquals(1, above.compareTo(two));
    }

    @Test
    void selectedIntegerRoots() {
        Random rng = new Random(1872);
        for (int i = 0; i < 2000; i++) {
            int u = rng.nextInt(41) - 20, v = rng.nextInt(41) - 20;
            int x = rng.nextInt(41) - 20, y = rng.nextInt(41) - 20;
            var first = root(2, -u-v, 2*u*v, u >= v ? 1 : -1);
            var second = root(-2, x+y, -2*x*y, x >= y ? -1 : 1);
            assertEquals(Integer.compare(u, x), first.compareTo(second));
            assertEquals(Integer.signum(u), first.signum());
        }
    }
}
