package com.web.manage.api.service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.web.manage.PayhugApiProperties;
import com.web.manage.api.domain.PayhugChain;
import com.web.manage.api.domain.PayhugDepositVO;
import com.web.manage.api.domain.PayhugMerchant;
import com.web.manage.api.mapper.PayhugDataMapper;

@Service
@ConditionalOnProperty(name = "payhug.api.enabled", havingValue = "true")
public class PayhugDepositSyncService {
    private static final Logger logger = LoggerFactory.getLogger(PayhugDepositSyncService.class);
    private static final ZoneId KOREA_ZONE = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter API_TIME_FORMAT = DateTimeFormatter.ofPattern("HHmmss");
    private static final long TOKEN_EXPIRY_BUFFER_SECONDS = 60;

    private final PayhugApiProperties properties;
    private final PayhugBankDataService bankDataService;
    private final PayhugDataMapper payhugDataMapper;
    private final RestClient restClient;
    private volatile String accessToken;
    private volatile Instant accessTokenExpiresAt = Instant.MIN;

    public PayhugDepositSyncService(
            PayhugApiProperties properties,
            PayhugBankDataService bankDataService,
            PayhugDataMapper payhugDataMapper,
            RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.bankDataService = bankDataService;
        this.payhugDataMapper = payhugDataMapper;
        this.restClient = restClientBuilder.build();
    }

    @Scheduled(cron = "${payhug.api.cron.morning:0 30 11 * * *}", zone = "Asia/Seoul")
    @Scheduled(cron = "${payhug.api.cron.evening:0 40 18 * * *}", zone = "Asia/Seoul")
    public void syncDeposits() {
        validateConfiguration();
        LocalDate[] dateRange = getDateRange();
        List<PayhugChain> chains = payhugDataMapper.getHugChains();
        for (PayhugChain chain : chains) {
            long merchantId = parseMerchantId(chain);
            syncMerchant(chain.getChainNo(), merchantId, dateRange[0], dateRange[1]);
        }
    }

    public int syncChain(String chainNo, String userCorpCd, String userCorpType) {
        PayhugChain chain = getAuthorizedChain(chainNo, userCorpCd, userCorpType);
        LocalDate[] dateRange = getDateRange();
        return syncMerchant(
                chain.getChainNo(),
                parseMerchantId(chain),
                dateRange[0],
                dateRange[1]);
    }

    public List<PayhugMerchant> findMerchantsForChain(
            String chainNo, String userCorpCd, String userCorpType) {
        PayhugChain chain = getAuthorizedChain(chainNo, userCorpCd, userCorpType);
        String businessNumber = chain.getBusinessNumber() == null
                ? ""
                : chain.getBusinessNumber().replaceAll("\\D", "");
        if (!businessNumber.matches("\\d{10}")) {
            throw new IllegalStateException("가맹점 사업자번호가 숫자 10자리가 아닙니다.");
        }

        List<PayhugMerchant> merchants = new ArrayList<>();
        int page = 0;
        int totalPages;
        do {
            URI uri = UriComponentsBuilder
                    .fromUriString(baseUrl())
                    .path("/api/partner/v1/merchants")
                    .queryParam("businessNumber", businessNumber)
                    .queryParam("page", page)
                    .queryParam("size", 100)
                    .build()
                    .encode()
                    .toUri();
            JsonNode response = requestGet(uri);
            if (response == null || !response.path("success").asBoolean(false)) {
                String detail = response == null
                        ? "empty response"
                        : response.path("detail").asText(response.path("title").asText("no error detail"));
                throw new IllegalStateException("Payhug merchant lookup failed: " + detail);
            }

            JsonNode data = response.path("data");
            JsonNode merchantNodes = data.path("merchants");
            JsonNode pagination = data.path("pagination");
            if (!merchantNodes.isArray() || !pagination.hasNonNull("totalPages")) {
                throw new IllegalStateException(
                        "Payhug merchant response is missing merchants or pagination.totalPages");
            }
            totalPages = pagination.path("totalPages").asInt(-1);
            if (totalPages < 0) {
                throw new IllegalStateException("Payhug merchant response has an invalid totalPages value");
            }

            for (JsonNode merchantNode : merchantNodes) {
                PayhugMerchant merchant = toPayhugMerchant(merchantNode, businessNumber);
                if (merchant != null) {
                    merchants.add(merchant);
                }
            }
            page++;
        } while (page < totalPages);

        return merchants;
    }

    static PayhugMerchant toPayhugMerchant(JsonNode merchantNode, String businessNumber) {
        if (!merchantNode.path("merchantId").isIntegralNumber()
                || !merchantNode.path("merchantId").canConvertToLong()
                || !merchantNode.hasNonNull("businessName")) {
            throw new IllegalStateException("Payhug merchant response contains an invalid merchant");
        }
        String resultBusinessNumber = textOrNull(merchantNode, "businessNumber");
        if (resultBusinessNumber == null
                || !businessNumber.equals(resultBusinessNumber.replaceAll("\\D", ""))) {
            return null;
        }

        PayhugMerchant merchant = new PayhugMerchant();
        merchant.setMerchantId(merchantNode.path("merchantId").asLong());
        merchant.setBusinessNumber(resultBusinessNumber);
        merchant.setBusinessName(merchantNode.path("businessName").asText());
        if (merchantNode.hasNonNull("lockAccountLinked")) {
            merchant.setLockAccountLinked(merchantNode.path("lockAccountLinked").asBoolean());
        }
        return merchant;
    }

    private PayhugChain getAuthorizedChain(String chainNo, String userCorpCd, String userCorpType) {
        if (!properties.isEnabled()) {
            throw new IllegalStateException("페이허그 API가 비활성화되어 있습니다.");
        }
        validateConfiguration();

        Map<String, String> params = new HashMap<>();
        params.put("chainNo", chainNo);
        params.put("userCorpCd", userCorpCd);
        params.put("userCorpType", userCorpType);
        PayhugChain chain = payhugDataMapper.getHugChainForUser(params);
        if (chain == null) {
            throw new IllegalArgumentException("선택한 가맹점을 찾을 수 없거나 페이허그 입금은행이 아닙니다.");
        }
        return chain;
    }

    private int syncMerchant(String chainNo, long merchantId, LocalDate from, LocalDate to) {
        int page = 0;
        int totalInserted = 0;
        int totalPages;
        do {
            JsonNode response = requestPage(merchantId, from, to, page);
            if (response == null || response.isNull()) {
                throw new IllegalStateException("Payhug API returned an empty response for merchant " + merchantId);
            }
            if (!response.path("success").asBoolean(false)) {
                String detail = response.path("detail").asText(
                        response.path("title").asText("no error detail"));
                throw new IllegalStateException(
                        "Payhug API returned success=false for merchant " + merchantId + ": " + detail);
            }

            JsonNode data = response.path("data");
            JsonNode deposits = data.path("deposits");
            JsonNode pagination = data.path("pagination");
            if (!deposits.isArray() || !pagination.hasNonNull("totalPages")) {
                throw new IllegalStateException(
                        "Payhug API response is missing deposits or pagination.totalPages for merchant "
                                + merchantId);
            }

            totalPages = pagination.path("totalPages").asInt(-1);
            if (totalPages < 0) {
                throw new IllegalStateException("Payhug API returned an invalid totalPages value");
            }

            List<PayhugDepositVO> transactions = new ArrayList<>();
            for (JsonNode deposit : deposits) {
                transactions.add(toPayhugDeposit(chainNo, merchantId, deposit));
            }
            totalInserted += bankDataService.saveTransactions(transactions);
            page++;
        } while (page < totalPages);

        logger.info("Payhug sync complete for chain {} (merchant {}): {} new transactions",
                chainNo, merchantId, totalInserted);
        return totalInserted;
    }

    private JsonNode requestPage(long merchantId, LocalDate from, LocalDate to, int page) {
        URI uri = UriComponentsBuilder
                .fromUriString(baseUrl())
                .path("/api/partner/v1/merchants/{merchantId}/lock-account/deposits")
                .queryParam("from", from)
                .queryParam("to", to)
                .queryParam("page", page)
                .queryParam("size", properties.getPageSize())
                .buildAndExpand(merchantId)
                .encode()
                .toUri();
        return requestGet(uri);
    }

    private JsonNode requestGet(URI uri) {
        boolean retriedUnauthorized = false;
        boolean retriedTooManyRequests = false;
        while (true) {
            String token = getAccessToken();
            try {
                return requestGet(uri, token);
            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();
                if (status == 401 && !retriedUnauthorized) {
                    accessToken = null;
                    accessTokenExpiresAt = Instant.MIN;
                    retriedUnauthorized = true;
                    continue;
                }
                if (status == 429 && !retriedTooManyRequests) {
                    waitBeforeRetry(exception);
                    retriedTooManyRequests = true;
                    continue;
                }
                throw exception;
            }
        }
    }

    private JsonNode requestGet(URI uri, String token) {
        return restClient.get()
                .uri(uri)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .body(JsonNode.class);
    }

    private synchronized String getAccessToken() {
        if (StringUtils.hasText(accessToken)
                && accessTokenExpiresAt.isAfter(Instant.now())) {
            return accessToken;
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        String clientSecret = payhugDataMapper.getPayhugClientSecret();
        if (!StringUtils.hasText(clientSecret)) {
            throw new IllegalStateException(
                    "TB_SYS_CONFIG must contain a PAYHUG_CLIENT_SECRET value");
        }
        JsonNode response = restClient.post()
                .uri(baseUrl() + "/api/partner/oauth2/token")
                .headers(headers -> {
                    headers.setBasicAuth(
                            properties.getInstitutionCode(),
                            clientSecret,
                            StandardCharsets.UTF_8);
                    headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
                })
                .body(form)
                .retrieve()
                .body(JsonNode.class);

        if (response == null || !response.hasNonNull("access_token")) {
            throw new IllegalStateException("Payhug token response is missing access_token");
        }
        String tokenType = response.path("token_type").asText();
        if (!"Bearer".equalsIgnoreCase(tokenType)) {
            throw new IllegalStateException("Payhug token response has an unsupported token_type");
        }
        long expiresIn = response.path("expires_in").asLong(0);
        if (expiresIn <= 0) {
            throw new IllegalStateException("Payhug token response has an invalid expires_in value");
        }

        accessToken = response.path("access_token").asText();
        accessTokenExpiresAt = Instant.now().plusSeconds(
                Math.max(0, expiresIn - TOKEN_EXPIRY_BUFFER_SECONDS));
        return accessToken;
    }

    private void waitBeforeRetry(RestClientResponseException exception) {
        String retryAfter = exception.getResponseHeaders() == null
                ? null
                : exception.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        long retrySeconds;
        try {
            retrySeconds = Long.parseLong(retryAfter);
        } catch (NumberFormatException | NullPointerException parseException) {
            throw new IllegalStateException("Payhug returned 429 without a valid Retry-After header", exception);
        }
        if (retrySeconds < 0) {
            throw new IllegalStateException("Payhug returned a negative Retry-After value", exception);
        }
        try {
            Thread.sleep(Math.multiplyExact(retrySeconds, 1000L));
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to retry the Payhug API", interruptedException);
        } catch (ArithmeticException arithmeticException) {
            throw new IllegalStateException("Payhug Retry-After value is too large", arithmeticException);
        }
    }

    private LocalDate[] getDateRange() {
        return resolveDateRange(
                properties.getFrom(),
                properties.getTo(),
                LocalDate.now(KOREA_ZONE));
    }

    static LocalDate[] resolveDateRange(LocalDate from, LocalDate to, LocalDate today) {
        if (from == null && to == null) {
            return new LocalDate[] {today, today};
        }
        if (from == null || to == null) {
            throw new IllegalStateException("Set both payhug.api.from and payhug.api.to, or leave both empty");
        }
        if (from.isAfter(to)) {
            throw new IllegalStateException("payhug.api.from must not be after payhug.api.to");
        }
        return new LocalDate[] {from, to};
    }

    private void validateConfiguration() {
        String baseUrl = properties.getBaseUrl();
        if (!StringUtils.hasText(baseUrl)
                || !(baseUrl.toLowerCase(Locale.ROOT).startsWith("https://")
                        || baseUrl.toLowerCase(Locale.ROOT).startsWith("http://"))) {
            throw new IllegalStateException("Set payhug.api.base-url to an HTTP(S) URL before enabling Payhug sync");
        }
        if (!StringUtils.hasText(properties.getInstitutionCode())) {
            throw new IllegalStateException(
                    "Set payhug.api.institution-code before enabling Payhug sync");
        }
        if (properties.getPageSize() < 1 || properties.getPageSize() > 1000) {
            throw new IllegalStateException("payhug.api.page-size must be between 1 and 1000");
        }
    }

    private String baseUrl() {
        return properties.getBaseUrl().replaceAll("/+$", "");
    }

    private static long parseMerchantId(PayhugChain chain) {
        if (chain == null || !StringUtils.hasText(chain.getChainNo())
                || !StringUtils.hasText(chain.getMerchantId())) {
            throw new IllegalStateException("A HUG chain is missing its chain number or ABANK_ACCOUNT_NO merchantId");
        }
        try {
            long merchantId = Long.parseLong(chain.getMerchantId().trim());
            if (merchantId <= 0) {
                throw new NumberFormatException("merchantId must be positive");
            }
            return merchantId;
        } catch (NumberFormatException exception) {
            throw new IllegalStateException(
                    "ABANK_ACCOUNT_NO must contain a numeric Payhug merchantId for chain " + chain.getChainNo(),
                    exception);
        }
    }

    static PayhugDepositVO toPayhugDeposit(String chainNo, long merchantId, JsonNode deposit) {
        long transactionId = requiredLong(deposit, "id");
        String direction = requiredText(deposit, "direction");
        if (!"DEPOSIT".equals(direction) && !"WITHDRAWAL".equals(direction)) {
            throw new IllegalStateException("Unsupported Payhug transaction direction: " + direction);
        }

        PayhugDepositVO result = new PayhugDepositVO();
        result.setTransactionId(transactionId);
        result.setChainNo(chainNo);
        result.setMerchantId(merchantId);
        result.setDirection(direction);
        result.setInAmount(requiredLong(deposit, "inAmount"));
        result.setOutAmount(requiredLong(deposit, "outAmount"));
        result.setRemainAmount(optionalLong(deposit, "remainAmount"));
        result.setDesc1(textOrNull(deposit, "desc1"));
        result.setDesc2(textOrNull(deposit, "desc2"));
        result.setMethod1(textOrNull(deposit, "method1"));
        result.setPlatformCode(textOrNull(deposit, "platformCode"));
        result.setPlatformName(textOrNull(deposit, "platformName"));

        LocalDateTime transactionAt = parseTransactionAt(deposit);
        result.setTranDate(deposit.hasNonNull("tranDate")
                ? LocalDate.parse(deposit.path("tranDate").asText())
                : transactionAt.toLocalDate());
        result.setTranAt(transactionAt);
        result.setTranTime(deposit.hasNonNull("tranTime")
                ? deposit.path("tranTime").asText()
                : transactionAt.format(API_TIME_FORMAT));
        return result;
    }

    private static LocalDateTime parseTransactionAt(JsonNode deposit) {
        if (deposit.hasNonNull("tranAt")) {
            try {
                return LocalDateTime.parse(deposit.path("tranAt").asText());
            } catch (DateTimeParseException exception) {
                throw new IllegalStateException("Payhug transaction has an invalid tranAt value", exception);
            }
        }
        if (!deposit.hasNonNull("tranDate")) {
            throw new IllegalStateException("Payhug transaction is missing tranDate and tranAt");
        }
        LocalDate date = LocalDate.parse(deposit.path("tranDate").asText());
        LocalTime time = deposit.hasNonNull("tranTime")
                ? LocalTime.parse(deposit.path("tranTime").asText(), API_TIME_FORMAT)
                : LocalTime.MIDNIGHT;
        return LocalDateTime.of(date, time);
    }

    private static long requiredLong(JsonNode node, String field) {
        if (!node.path(field).isIntegralNumber() || !node.path(field).canConvertToLong()) {
            throw new IllegalStateException("Payhug transaction is missing a valid " + field);
        }
        return node.path(field).asLong();
    }

    private static Long optionalLong(JsonNode node, String field) {
        if (!node.hasNonNull(field)) {
            return null;
        }
        return requiredLong(node, field);
    }

    private static String requiredText(JsonNode node, String field) {
        if (!node.hasNonNull(field) || !StringUtils.hasText(node.path(field).asText())) {
            throw new IllegalStateException("Payhug transaction is missing " + field);
        }
        return node.path(field).asText();
    }

    private static String textOrNull(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.path(field).asText() : null;
    }
}
