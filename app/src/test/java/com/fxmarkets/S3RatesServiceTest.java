package com.fxmarkets;

import com.fxmarkets.model.FxRate;
import com.fxmarkets.service.S3RatesService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class S3RatesServiceTest {

    @Test
    void parseCsvParsesValidRowsAndHandlesBomAndCrlf() {
        String csv = "\uFEFFdate,base,quote,rate\r\n"
                + "2026-12-29,usd,eur,0.93681\r\n"
                + "2026-12-29,USD,INR,93.41\r\n\r\n";

        List<FxRate> rates = S3RatesService.parseCsv(csv);

        assertEquals(2, rates.size());
        assertEquals(new FxRate("2026-12-29", "USD", "EUR", new BigDecimal("0.93681")), rates.get(0));
        assertEquals(new FxRate("2026-12-29", "USD", "INR", new BigDecimal("93.41")), rates.get(1));
    }

    @Test
    void parseCsvRejectsInvalidHeader() {
        assertThrows(IllegalArgumentException.class, () ->
                S3RatesService.parseCsv("day,from,to,price\n2026-12-29,USD,EUR,0.93681\n"));
    }

    @Test
    void parseCsvRejectsHeaderWithoutRows() {
        assertThrows(IllegalArgumentException.class, () ->
                S3RatesService.parseCsv("date,base,quote,rate\n"));
    }

    @Test
    void parseCsvRejectsMalformedColumnCount() {
        assertThrows(IllegalArgumentException.class, () ->
                S3RatesService.parseCsv("date,base,quote,rate\n2026-12-29,USD,EUR\n"));
    }
}
