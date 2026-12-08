package com.web.manage.api.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.web.manage.api.domain.PayhugDepositVO;
import com.web.manage.api.domain.PayhugMerchant;

class PayhugDepositSyncServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void defaultsUnsetDateRangeToToday() {
        LocalDate today = LocalDate.of(2026, 12, 8);

        assertArrayEquals(
                new LocalDate[] {today, today},
                PayhugDepositSyncService.resolveDateRange(null, null, today));
    }

    @Test
    void mapsDepositResponseIntoPayhugTransaction() throws Exception {
        JsonNode transaction = objectMapper.readTree(
                "{\"id\":8621,\"tranDate\":\"2026-12-04\",\"tranTime\":\"124446\","
                + "\"tranAt\":\"2026-12-04T12:44:46.123\",\"direction\":\"DEPOSIT\","
                + "\"inAmount\":439732,\"outAmount\":0,\"remainAmount\":20275974,"
                + "\"desc1\":\"Yogiyo\",\"desc2\":null,\"method1\":null,"
                + "\"platformCode\":\"YOGIYO\",\"platformName\":\"요기요\"}");

        PayhugDepositVO result = PayhugDepositSyncService.toPayhugDeposit("CHAIN01", 109, transaction);

        assertEquals(8621L, result.getTransactionId());
        assertEquals("CHAIN01", result.getChainNo());
        assertEquals(109L, result.getMerchantId());
        assertEquals("2026-12-04", result.getTranDate().toString());
        assertEquals("124446", result.getTranTime());
        assertEquals("2026-12-04T12:44:46.123", result.getTranAt().toString());
        assertEquals("DEPOSIT", result.getDirection());
        assertEquals(439732L, result.getInAmount());
        assertEquals(0L, result.getOutAmount());
        assertEquals(20275974L, result.getRemainAmount());
        assertEquals("Yogiyo", result.getDesc1());
        assertNull(result.getDesc2());
        assertNull(result.getMethod1());
        assertEquals("YOGIYO", result.getPlatformCode());
        assertEquals("요기요", result.getPlatformName());
    }

    @Test
    void derivesDateAndMidnightWhenOnlyTranDateIsReturned() throws Exception {
        JsonNode transaction = objectMapper.readTree(
                "{\"id\":8618,\"tranDate\":\"2026-12-03\",\"direction\":\"WITHDRAWAL\","
                + "\"inAmount\":0,\"outAmount\":300,\"remainAmount\":null}");

        PayhugDepositVO result = PayhugDepositSyncService.toPayhugDeposit("CHAIN02", 110, transaction);

        assertEquals("2026-12-03", result.getTranDate().toString());
        assertEquals("000000", result.getTranTime());
        assertEquals("2026-12-03T00:00", result.getTranAt().toString());
        assertEquals("WITHDRAWAL", result.getDirection());
        assertEquals(0L, result.getInAmount());
        assertEquals(300L, result.getOutAmount());
        assertNull(result.getRemainAmount());
    }

    @Test
    void rejectsUnknownTransactionDirection() throws Exception {
        JsonNode transaction = objectMapper.readTree(
                "{\"id\":1,\"direction\":\"TRANSFER\",\"inAmount\":0,\"outAmount\":0,"
                + "\"tranDate\":\"2026-12-04\"}");

        assertThrows(IllegalStateException.class,
                () -> PayhugDepositSyncService.toPayhugDeposit("CHAIN01", 109, transaction));
    }

    @Test
    void mapsMatchingMerchantSearchResult() throws Exception {
        JsonNode merchantNode = objectMapper.readTree(
                "{\"merchantId\":109,\"businessNumber\":\"999-010-0013\","
                + "\"businessName\":\"테스트분식 1호점\",\"lockAccountLinked\":true}");

        PayhugMerchant merchant = PayhugDepositSyncService.toPayhugMerchant(merchantNode, "9990100013");

        assertEquals(109L, merchant.getMerchantId());
        assertEquals("999-010-0013", merchant.getBusinessNumber());
        assertEquals("테스트분식 1호점", merchant.getBusinessName());
        assertEquals(Boolean.TRUE, merchant.getLockAccountLinked());
    }

    @Test
    void ignoresMerchantResultForDifferentBusinessNumber() throws Exception {
        JsonNode merchantNode = objectMapper.readTree(
                "{\"merchantId\":109,\"businessNumber\":\"9990100027\","
                + "\"businessName\":\"테스트카페 2호점\"}");

        assertNull(PayhugDepositSyncService.toPayhugMerchant(merchantNode, "9990100013"));
    }
}
