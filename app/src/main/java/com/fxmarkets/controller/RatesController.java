package com.fxmarkets.controller;

import com.fxmarkets.model.RatesSnapshot;
import com.fxmarkets.service.S3RatesService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.time.Instant;
import java.util.Map;

@RestController
public class RatesController {

    private static final MediaType CSV_MEDIA_TYPE = MediaType.parseMediaType("text/csv; charset=utf-8");

    private final S3RatesService ratesService;
    private final String bucket;

    public RatesController(S3RatesService ratesService, @Value("${fx.bucket}") String bucket) {
        this.ratesService = ratesService;
        this.bucket = bucket;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of(
                "status", "UP",
                "app", "fx-markets",
                "bucket", bucket,
                "timestampUtc", Instant.now().toString()
        );
    }

    @GetMapping("/api/rates")
    public ResponseEntity<RatesSnapshot> latestRates() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ratesService.getLatestRates());
    }

    @GetMapping("/api/rates/csv")
    public ResponseEntity<byte[]> latestCsv() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(CSV_MEDIA_TYPE);
        headers.setContentDisposition(ContentDisposition.attachment().filename("latest.csv").build());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .headers(headers)
                .body(ratesService.getLatestCsvBytes());
    }

    @GetMapping("/api/rates/pdf")
    public ResponseEntity<byte[]> latestPdf() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.inline().filename("latest.pdf").build());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .headers(headers)
                .body(ratesService.getLatestPdfBytes());
    }

    @ExceptionHandler(NoSuchKeyException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(NoSuchKeyException ex) {
        String detail = ex.awsErrorDetails() != null ? ex.awsErrorDetails().errorMessage() : ex.getMessage();
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Rates artifact not found in S3", "detail", detail != null ? detail : "Not found"));
    }

    @ExceptionHandler(S3Exception.class)
    public ResponseEntity<Map<String, String>> handleS3Error(S3Exception ex) {
        String detail = ex.awsErrorDetails() != null ? ex.awsErrorDetails().errorMessage() : ex.getMessage();
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("error", "Failed to read rates from S3", "detail", detail != null ? detail : "S3 error"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadCsv(IllegalArgumentException ex) {
        String detail = ex.getMessage() != null ? ex.getMessage() : "Invalid CSV";
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Invalid rates CSV format", "detail", detail));
    }
}
