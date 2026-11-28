package com.web.manage.api.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.web.manage.PayhugApiProperties;
import com.web.manage.PayhugApiProperties.Merchant;
import com.web.manage.api.domain.ScrapBankDataVO;

@Service
@ConditionalOnProperty(name = "payhug.api.enabled", havingValue = "true")
public class PayhugDepositSyncService {
    private static final Logger logger = LoggerFactory.getLogger(PayhugDepositSyncService.class);
    private static final ZoneId KOREA_ZONE = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter BANK_DATETIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter API_TIME_FORMAT = DateTimeFormatter.ofPattern("HHmmss");

    private final PayhugApiProperties properties;
    private final PayhugBankDataService bankDataService;
    private final RestClient restClient;

    public PayhugDepositSyncService(
            PayhugApiProperties properties,
            PayhugBankDataService bankDataService,
            RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.bankDataService = bankDataService;
        this.restClient = restClientBuilder.build();
    }

    @Scheduled(cron = "${payhug.api.cron:0 30 10,18 * * *}", zone = "Asia/Seoul")
    public void syncDeposits() {
        validateConfiguration();

        LocalDate to = LocalDate.now(KOREA_ZONE);
        LocalDate from = to.minusMonths(1);
        for (Merchant merchant : properties.getMerchants()) {
            syncMerchant(merchant, from, to);
        }
    }

    private void syncMerchant(Merchant merchant, LocalDate from, LocalDate to) {
        int page = 0;
        int totalInserted = 0;
        int totalPages;
        do {
            JsonNode response = requestPage(merchant.getId(), from, to, page);
            if (response == null || response.isNull()) {
                throw new IllegalStateException("Payhug API returned an empty response");
            }
            if (!response.path("success").asBoolean(false)) {
                throw new IllegalStateException("Payhug API returned success=false for merchant " + merchant.getId()
                        + ": " + response.path("message").asText("no error message"));
            }

            JsonNode data = response.path("data");
            JsonNode deposits = data.path("deposits");
            JsonNode pagination = data.path("pagination");
            if (!deposits.isArray() || !pagination.hasNonNull("totalPages")) {
                throw new IllegalStateException("Payhug API response is missing deposits or pagination.totalPages");
            }

            totalPages = pagination.path("totalPages").asInt(-1);
            if (totalPages < 0) {
                throw new IllegalStateException("Payhug API returned an invalid totalPages value");
            }

            List<ScrapBankDataVO> transactions = new ArrayList<>();
            for (JsonNode deposit : deposits) {
                transactions.add(toScrapBankData(merchant, deposit));
            }
            totalInserted += bankDataService.saveTransactions(merchant.getChainNo(), transactions);
            page++;
        } while (page < totalPages);

        logger.info("Payhug sync complete for merchant {}: {} new transactions", merchant.getId(), totalInserted);
    }

    private JsonNode requestPage(String merchantId, LocalDate from, LocalDate to, int page) {
        UriComponentsBuilder uriBuilder = UriComponentsBuilder
                .fromUriString(properties.getBaseUrl().replaceAll("/+$", ""))
                .path("/api/v1/admin/merchants/{id}/lock-account/deposits")
                .queryParam("from", from)
                .queryParam("to", to)
                .queryParam("page", page)
                .queryParam("size", properties.getPageSize());

        return restClient.get()
                .uri(uriBuilder.buildAndExpand(merchantId).encode().toUri())
                .headers(headers -> {
                    if (StringUtils.hasText(properties.getBearerToken())) {
                        headers.setBearerAuth(properties.getBearerToken());
                    }
                })
                .retrieve()
                .body(JsonNode.class);
    }

    private void validateConfiguration() {
        String baseUrl = properties.getBaseUrl();
        if (!StringUtils.hasText(baseUrl)
                || !(baseUrl.toLowerCase(Locale.ROOT).startsWith("https://")
                        || baseUrl.toLowerCase(Locale.ROOT).startsWith("http://"))) {
            throw new IllegalStateException("Set payhug.api.base-url to an HTTP(S) URL before enabling Payhug sync");
        }
        if (properties.getMerchants() == null || properties.getMerchants().isEmpty()) {
            throw new IllegalStateException("Configure at least one payhug.api.merchants entry");
        }
        if (properties.getPageSize() < 1 || properties.getPageSize() > 1000) {
            throw new IllegalStateException("payhug.api.page-size must be between 1 and 1000");
        }
        for (Merchant merchant : properties.getMerchants()) {
            if (merchant == null
                    || !StringUtils.hasText(merchant.getId())
                    || !StringUtils.hasText(merchant.getChainNo())
                    || !StringUtils.hasText(merchant.getBankCd())
                    || !StringUtils.hasText(merchant.getAccountNo())) {
                throw new IllegalStateException(
                        "Each Payhug merchant entry requires id, chain-no, bank-cd, and account-no");
            }
        }
    }

    static ScrapBankDataVO toScrapBankData(Merchant merchant, JsonNode deposit) {
        if (!deposit.path("id").isIntegralNumber() || !deposit.path("id").canConvertToLong()) {
            throw new IllegalStateException("Payhug transaction is missing id");
        }

        String direction = deposit.path("direction").asText();
        if (!"DEPOSIT".equals(direction) && !"WITHDRAWAL".equals(direction)) {
            throw new IllegalStateException("Unsupported Payhug transaction direction: " + direction);
        }

        ScrapBankDataVO bankData = new ScrapBankDataVO();
        bankData.setPayhugTransId(deposit.path("id").asLong());
        bankData.setChainNo(merchant.getChainNo());
        bankData.setBankCd(merchant.getBankCd());
        bankData.setAccountNo(merchant.getAccountNo());
        bankData.setTradeDttm(toBankDateTime(deposit));
        bankData.setTradeGb("DEPOSIT".equals(direction) ? "입금" : "출금");
        bankData.setInAmt(amount(deposit, "inAmount"));
        bankData.setOutAmt(amount(deposit, "outAmount"));
        bankData.setRemainAmt(deposit.hasNonNull("remainAmount")
                ? deposit.path("remainAmount").asText()
                : null);
        bankData.setRemark(Stream.of(
                        textOrNull(deposit, "desc1"),
                        textOrNull(deposit, "desc2"),
                        textOrNull(deposit, "platformName"),
                        textOrNull(deposit, "platformCode"))
                .filter(StringUtils::hasText)
                .collect(Collectors.joining(" ")));
        bankData.setCenterNm(textOrNull(deposit, "method1"));
        return bankData;
    }

    private static String toBankDateTime(JsonNode deposit) {
        if (deposit.hasNonNull("tranAt")) {
            return LocalDateTime.parse(deposit.path("tranAt").asText())
                    .format(BANK_DATETIME_FORMAT);
        }
        if (!deposit.hasNonNull("tranDate")) {
            throw new IllegalStateException("Payhug transaction is missing tranDate and tranAt");
        }

        LocalDate date = LocalDate.parse(deposit.path("tranDate").asText());
        LocalTime time = deposit.hasNonNull("tranTime")
                ? LocalTime.parse(deposit.path("tranTime").asText(), API_TIME_FORMAT)
                : LocalTime.MIDNIGHT;
        return LocalDateTime.of(date, time).format(BANK_DATETIME_FORMAT);
    }

    private static String amount(JsonNode deposit, String field) {
        return deposit.hasNonNull(field) ? deposit.path(field).asText() : "0";
    }

    private static String textOrNull(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.path(field).asText() : null;
    }
}
