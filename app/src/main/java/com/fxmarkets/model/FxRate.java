package com.fxmarkets.model;

import java.math.BigDecimal;

public record FxRate(String date, String base, String quote, BigDecimal rate) {
}
