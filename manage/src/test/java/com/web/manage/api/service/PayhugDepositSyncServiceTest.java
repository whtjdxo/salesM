package com.web.manage.api.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.web.manage.PayhugApiProperties;
import com.web.manage.api.domain.PayhugChain;
import com.web.manage.api.domain.PayhugDepositProcessVO;
import com.web.manage.api.domain.PayhugDepositVO;
import com.web.manage.api.domain.PayhugMerchant;
import com.web.manage.api.domain.PayhugRemittanceDetailVO;
import com.web.manage.api.domain.PayhugRemittanceVO;
import com.web.manage.api.mapper.PayhugDataMapper;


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

    @Test
    void mapsRemittanceListEntry() throws Exception {
        JsonNode node = objectMapper.readTree(
                "{\"remittanceId\":\"20261208-1\",\"round\":1,"
                + "\"sentAt\":\"2026-12-08T12:00:00\",\"totalAmount\":3403700,"
                + "\"merchantCount\":2}");

        PayhugRemittanceVO result = PayhugDepositSyncService.toPayhugRemittance(
                node, LocalDate.of(2026, 12, 8));

        assertEquals("20261208-1", result.getRemittanceId());
        assertEquals(LocalDate.of(2026, 12, 8), result.getRemittanceDate());
        assertEquals(1, result.getRound());
        assertEquals(3403700L, result.getTotalAmount());
        assertEquals(2, result.getMerchantCount());
    }

    @Test
    void rejectsRemittanceIdForDifferentRequestedDate() throws Exception {
        JsonNode node = objectMapper.readTree(
                "{\"remittanceId\":\"20261208-1\",\"round\":1,"
                + "\"sentAt\":\"2026-12-08T12:00:00\",\"totalAmount\":100,"
                + "\"merchantCount\":1}");

        assertThrows(IllegalStateException.class,
                () -> PayhugDepositSyncService.toPayhugRemittance(
                        node, LocalDate.of(2026, 12, 9)));
    }

    @Test
    void mapsRemittanceMerchantToItsLocalChain() throws Exception {
        JsonNode merchant = objectMapper.readTree(
                "{\"merchantId\":109,\"businessNumber\":\"9990100013\","
                + "\"businessName\":\"테스트분식 1호점\",\"amount\":1213620,\"collectionCount\":1}");

        PayhugRemittanceDetailVO result = PayhugDepositSyncService.toPayhugRemittanceDetail(
                "20261208-1", merchant, Map.of(109L, "CHAIN01"));

        assertEquals("20261208-1", result.getRemittanceId());
        assertEquals("109", result.getMerchantId());
        assertEquals("CHAIN01", result.getChainNo());
        assertEquals("9990100013", result.getBusinessNumber());
        assertEquals("테스트분식 1호점", result.getBusinessName());
        assertEquals(1213620L, result.getAmount());
        assertEquals(1, result.getCollectionCount());
    }

    @Test
    void mapsRemittanceMerchantWithoutLocalChainToNullChainNumber() throws Exception {
        JsonNode merchant = objectMapper.readTree(
                "{\"merchantId\":109,\"businessNumber\":\"9990100013\","
                + "\"businessName\":\"테스트분식 1호점\",\"amount\":1213620,\"collectionCount\":1}");

        PayhugRemittanceDetailVO result = PayhugDepositSyncService.toPayhugRemittanceDetail(
                "20261208-1", merchant, Map.of());

        assertEquals("109", result.getMerchantId());
        assertNull(result.getChainNo());
        assertEquals(1213620L, result.getAmount());
    }

    @Test
    void manualDepositSyncRequestsRemittancesAfterDepositSync() {
        String baseUrl = "https://api.test.payhug.io";
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        PayhugApiProperties properties = new PayhugApiProperties();
        properties.setEnabled(true);
        properties.setBaseUrl(baseUrl);
        properties.setInstitutionCode("institution");

        PayhugChain chain = new PayhugChain();
        chain.setChainNo("CHAIN01");
        chain.setMerchantId("109");
        PayhugDataMapper mapper = mock(PayhugDataMapper.class);
        when(mapper.getHugChainForUser(anyMap())).thenReturn(chain);
        when(mapper.getHugChains()).thenReturn(List.of(chain));
        when(mapper.getPayhugClientSecret()).thenReturn("secret");
        doAnswer(invocation -> {
            PayhugDepositProcessVO process = invocation.getArgument(0);
            process.setResultCode(0);
            process.setResultMsg("success");
            return null;
        }).when(mapper).callProcPayhugDeposit(org.mockito.ArgumentMatchers.any());

        RestClient.Builder restClientBuilder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restClientBuilder).build();
        server.expect(requestTo(baseUrl + "/api/partner/oauth2/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"access_token\":\"token\",\"token_type\":\"Bearer\",\"expires_in\":1800}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(baseUrl
                        + "/api/partner/v1/merchants/109/lock-account/deposits"
                        + "?from=" + today + "&to=" + today + "&page=0&size=1000"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"success\":true,\"data\":{\"deposits\":[],"
                                + "\"pagination\":{\"totalPages\":0}}}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(baseUrl + "/api/partner/v1/remittances?date=" + today))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"success\":true,\"data\":{\"date\":\"" + today
                                + "\",\"remittances\":[]}}",
                        MediaType.APPLICATION_JSON));

        PayhugDepositSyncService service = new PayhugDepositSyncService(
                properties, new PayhugBankDataService(mapper), mapper, restClientBuilder);

        assertEquals(0, service.syncChain("CHAIN01", "CORP01", "OP"));
        ArgumentCaptor<PayhugDepositProcessVO> processCaptor =
                ArgumentCaptor.forClass(PayhugDepositProcessVO.class);
        verify(mapper).callProcPayhugDeposit(processCaptor.capture());
        assertNull(processCaptor.getValue().getChainNo());
        assertEquals("SYSBATCH", processCaptor.getValue().getUserId());
        server.verify();
    }
}
