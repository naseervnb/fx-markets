package com.fxmarkets.service;

import com.fxmarkets.model.FxRate;
import com.fxmarkets.model.RatesSnapshot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class S3RatesService {

    private static final DateTimeFormatter UTC_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private final S3Client s3Client;
    private final String bucket;
    private final String csvKey;
    private final String pdfKey;

    public S3RatesService(
            S3Client s3Client,
            @Value("${fx.bucket}") String bucket,
            @Value("${fx.rates.csv-key}") String csvKey,
            @Value("${fx.rates.pdf-key}") String pdfKey
    ) {
        this.s3Client = s3Client;
        this.bucket = bucket;
        this.csvKey = csvKey;
        this.pdfKey = pdfKey;
    }

    public RatesSnapshot getLatestRates() {
        ResponseBytes<GetObjectResponse> responseBytes = fetchObject(csvKey);
        GetObjectResponse metadataResp = responseBytes.response();
        Map<String, String> userMetadata = metadataResp.metadata();
        Instant lastModified = metadataResp.lastModified();

        String csvSha256 = userMetadata.getOrDefault("csv-sha256", "unknown");
        String source = userMetadata.getOrDefault("source", "unknown");
        String lastModifiedUtc = lastModified != null ? UTC_FORMATTER.format(lastModified) : "unknown";
        List<FxRate> rates = parseCsv(responseBytes.asUtf8String());

        return new RatesSnapshot(bucket, csvKey, csvSha256, source, lastModifiedUtc, rates);
    }

    public byte[] getLatestCsvBytes() {
        return fetchObject(csvKey).asByteArray();
    }

    public byte[] getLatestPdfBytes() {
        return fetchObject(pdfKey).asByteArray();
    }

    private ResponseBytes<GetObjectResponse> fetchObject(String key) {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .build();
        return s3Client.getObjectAsBytes(request);
    }

    public static List<FxRate> parseCsv(String csvContent) {
        if (csvContent == null || csvContent.isBlank()) {
            throw new IllegalArgumentException("Rates CSV content is empty");
        }

        String normalized = csvContent.startsWith("\uFEFF") ? csvContent.substring(1) : csvContent;
        String[] lines = normalized.split("\\R");
        List<FxRate> rates = new ArrayList<>();
        boolean headerSeen = false;

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (!headerSeen) {
                if (!"date,base,quote,rate".equalsIgnoreCase(line)) {
                    throw new IllegalArgumentException("Unexpected CSV header: " + line);
                }
                headerSeen = true;
                continue;
            }
            String[] parts = line.split(",", -1);
            if (parts.length != 4) {
                throw new IllegalArgumentException("Expected 4 CSV columns, got " + parts.length + ": " + line);
            }
            String date = parts[0].trim();
            String base = parts[1].trim().toUpperCase(Locale.ROOT);
            String quote = parts[2].trim().toUpperCase(Locale.ROOT);
            BigDecimal rate = new BigDecimal(parts[3].trim());
            rates.add(new FxRate(date, base, quote, rate));
        }

        if (!headerSeen || rates.isEmpty()) {
            throw new IllegalArgumentException("Rates CSV contains no data rows");
        }
        return rates;
    }
}
