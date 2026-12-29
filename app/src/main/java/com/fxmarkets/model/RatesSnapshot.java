package com.fxmarkets.model;

import java.util.List;

public record RatesSnapshot(
        String bucket,
        String csvKey,
        String csvSha256,
        String source,
        String lastModifiedUtc,
        List<FxRate> rates
) {
}
