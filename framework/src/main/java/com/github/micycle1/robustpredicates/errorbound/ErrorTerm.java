package com.github.micycle1.robustpredicates.errorbound;

import com.github.micycle1.robustpredicates.expr.Expression;

/** Forward error bounded by the exact coefficient a times the magnitude. */
public record ErrorTerm(Expression magnitude, Dyadic a) {
}
