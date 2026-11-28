package com.web.manage.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.web.manage.PayhugApiProperties.Merchant;
import com.web.manage.api.domain.ScrapBankDataVO;

class PayhugDepositSyncServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void mapsDepositIntoBankData() throws Exception {
        Merchant merchant = merchant();
        JsonNode transaction = objectMapper.readTree(
                "{\"id\":1048213,\"tranDate\":\"2026-11-25\",\"tranTime\":\"091244\","
                + "\"direction\":\"DEPOSIT\",\"inAmount\":352400,\"outAmount\":0,"
                + "\"remainAmount\":1204500,\"desc1\":\"Card\",\"desc2\":\"Transfer\","
                + "\"platformName\":\"Card Platform\",\"platformCode\":\"HANA_CARD\","
                + "\"method1\":\"Hana Bank\"}");

        ScrapBankDataVO result = PayhugDepositSyncService.toScrapBankData(merchant, transaction);

        assertEquals(1048213L, result.getPayhugTransId());
        assertEquals("CHAIN01", result.getChainNo());
        assertEquals("2026-11-25 09:12:44", result.getTradeDttm());
        assertEquals("입금", result.getTradeGb());
        assertEquals("352400", result.getInAmt());
        assertEquals("0", result.getOutAmt());
        assertEquals("Card Transfer Card Platform HANA_CARD", result.getRemark());
        assertEquals("Hana Bank", result.getCenterNm());
    }

    @Test
    void mapsWithdrawalAndDefaultsMissingTimeToMidnight() throws Exception {
        JsonNode transaction = objectMapper.readTree(
                "{\"id\":12,\"tranDate\":\"2026-11-25\",\"direction\":\"WITHDRAWAL\","
                + "\"outAmount\":300,\"remainAmount\":null}");

        ScrapBankDataVO result = PayhugDepositSyncService.toScrapBankData(merchant(), transaction);

        assertEquals("2026-11-25 00:00:00", result.getTradeDttm());
        assertEquals("출금", result.getTradeGb());
        assertEquals("0", result.getInAmt());
        assertEquals("300", result.getOutAmt());
        assertNull(result.getRemainAmt());
    }

    private Merchant merchant() {
        Merchant merchant = new Merchant();
        merchant.setId("987");
        merchant.setChainNo("CHAIN01");
        merchant.setBankCd("HANA");
        merchant.setAccountNo("1234567890");
        return merchant;
    }
}
