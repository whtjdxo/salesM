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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
import com.web.manage.api.domain.PayhugDepositProcessVO;
import com.web.manage.api.domain.PayhugDepositVO;
import com.web.manage.api.domain.PayhugMerchant;
import com.web.manage.api.domain.PayhugRemittanceDetailVO;
import com.web.manage.api.domain.PayhugRemittanceVO;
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
        syncRemittances(LocalDate.now(KOREA_ZONE), chains);
        processCollectedPayhugDeposits();
    }

    public int syncChain(String chainNo, String userCorpCd, String userCorpType) {
        PayhugChain chain = getAuthorizedChain(chainNo, userCorpCd, userCorpType);
        LocalDate[] dateRange = getDateRange();
        int inserted = syncMerchant(
                chain.getChainNo(),
                parseMerchantId(chain),
                dateRange[0],
                dateRange[1]);
        syncRemittances(LocalDate.now(KOREA_ZONE), payhugDataMapper.getHugChains());
        processCollectedPayhugDeposits();
        return inserted;
    }

    private void processCollectedPayhugDeposits() {
        PayhugDepositProcessVO process = new PayhugDepositProcessVO();
        process.setChainNo(null);
        process.setUserId("SYSBATCH");
        payhugDataMapper.callProcPayhugDeposit(process);

        Integer resultCode = process.getResultCode();
        if (resultCode == null) {
            logger.error("PRC_SCRAP_TRANS_PAYHUG_DEPOSIT returned no O_RESULT_CODE");
        } else if (resultCode != 0) {
            logger.error("PRC_SCRAP_TRANS_PAYHUG_DEPOSIT failed: code={}, message={}",
                    resultCode, process.getResultMsg());
        } else {
            logger.info("PRC_SCRAP_TRANS_PAYHUG_DEPOSIT completed: {}",
                    process.getResultMsg());
        }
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

    private void syncRemittances(LocalDate date, List<PayhugChain> chains) {
        Map<Long, String> chainByMerchantId = new HashMap<>();
        for (PayhugChain chain : chains) {
            long merchantId = parseMerchantId(chain);
            String previousChainNo = chainByMerchantId.putIfAbsent(merchantId, chain.getChainNo());
            if (previousChainNo != null && !previousChainNo.equals(chain.getChainNo())) {
                throw new IllegalStateException(
                        "Payhug merchantId " + merchantId + " is assigned to multiple chains");
            }
        }

        URI uri = UriComponentsBuilder
                .fromUriString(baseUrl())
                .path("/api/partner/v1/remittances")
                .queryParam("date", date)
                .build()
                .encode()
                .toUri();
        JsonNode response = requestGet(uri);
        requireSuccessfulResponse(response, "remittance list");
        JsonNode data = response.path("data");
        if (!data.hasNonNull("date") || !date.equals(LocalDate.parse(data.path("date").asText()))
                || !data.path("remittances").isArray()) {
            throw new IllegalStateException("Payhug remittance list response has an invalid date or remittances list");
        }

        Set<String> seenRemittanceIds = new HashSet<>();
        for (JsonNode remittanceNode : data.path("remittances")) {
            PayhugRemittanceVO remittance = toPayhugRemittance(remittanceNode, date);
            if (!seenRemittanceIds.add(remittance.getRemittanceId())) {
                throw new IllegalStateException(
                        "Payhug remittance list contains duplicate remittanceId "
                                + remittance.getRemittanceId());
            }

            List<PayhugRemittanceDetailVO> details =
                    loadRemittanceDetails(remittance, chainByMerchantId);
            validateRemittanceDetails(remittance, details);

            payhugDataMapper.upsertPayhugRemittance(remittance);
            for (PayhugRemittanceDetailVO detail : details) {
                payhugDataMapper.upsertPayhugRemittanceDetail(detail);
            }
            logger.info("Payhug remittance sync complete for {}: {} merchants, {} won",
                    remittance.getRemittanceId(), details.size(), remittance.getTotalAmount());
        }
    }

    private List<PayhugRemittanceDetailVO> loadRemittanceDetails(
            PayhugRemittanceVO remittance, Map<Long, String> chainByMerchantId) {
        List<PayhugRemittanceDetailVO> details = new ArrayList<>();
        int page = 0;
        int totalPages = -1;
        do {
            URI uri = UriComponentsBuilder
                    .fromUriString(baseUrl())
                    .path("/api/partner/v1/remittances/{remittanceId}")
                    .queryParam("page", page)
                    .queryParam("size", 1000)
                    .buildAndExpand(remittance.getRemittanceId())
                    .encode()
                    .toUri();
            JsonNode response = requestGet(uri);
            requireSuccessfulResponse(response, "remittance detail " + remittance.getRemittanceId());
            JsonNode data = response.path("data");
            PayhugRemittanceVO pageRemittance = toPayhugRemittance(data, remittance.getRemittanceDate());
            if (!remittance.equals(pageRemittance)) {
                throw new IllegalStateException(
                        "Payhug remittance detail metadata does not match "
                                + remittance.getRemittanceId());
            }

            JsonNode merchants = data.path("merchants");
            JsonNode pagination = data.path("pagination");
            if (!merchants.isArray() || !pagination.hasNonNull("totalPages")) {
                throw new IllegalStateException(
                        "Payhug remittance detail is missing merchants or pagination.totalPages for "
                                + remittance.getRemittanceId());
            }
            int responseTotalPages = pagination.path("totalPages").asInt(-1);
            if (responseTotalPages < 1
                    || (totalPages >= 0 && responseTotalPages != totalPages)) {
                throw new IllegalStateException(
                        "Payhug remittance detail returned an invalid totalPages value for "
                                + remittance.getRemittanceId());
            }
            totalPages = responseTotalPages;
            for (JsonNode merchant : merchants) {
                details.add(toPayhugRemittanceDetail(
                        remittance.getRemittanceId(), merchant, chainByMerchantId));
            }
            page++;
        } while (page < totalPages);

        return details;
    }

    private static void validateRemittanceDetails(
            PayhugRemittanceVO remittance, List<PayhugRemittanceDetailVO> details) {
        if (details.size() != remittance.getMerchantCount()) {
            throw new IllegalStateException(
                    "Payhug remittance detail count does not match " + remittance.getRemittanceId());
        }
        Set<String> merchantIds = new HashSet<>();
        long totalAmount = 0;
        for (PayhugRemittanceDetailVO detail : details) {
            if (!merchantIds.add(detail.getMerchantId())) {
                throw new IllegalStateException(
                        "Payhug remittance detail contains duplicate merchantId "
                                + detail.getMerchantId() + " for " + remittance.getRemittanceId());
            }
            totalAmount = Math.addExact(totalAmount, detail.getAmount());
        }
        if (totalAmount != remittance.getTotalAmount()) {
            throw new IllegalStateException(
                    "Payhug remittance detail amounts do not total " + remittance.getRemittanceId());
        }
    }

    private static void requireSuccessfulResponse(JsonNode response, String operation) {
        if (response == null || !response.path("success").asBoolean(false)) {
            String detail = response == null
                    ? "empty response"
                    : response.path("detail").asText(response.path("title").asText("no error detail"));
            throw new IllegalStateException("Payhug " + operation + " failed: " + detail);
        }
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

    static PayhugRemittanceVO toPayhugRemittance(JsonNode remittance, LocalDate expectedDate) {
        String remittanceId = requiredRemittanceText(remittance, "remittanceId");
        if (!remittanceId.matches("\\d{8}-[12]")) {
            throw new IllegalStateException("Payhug returned an invalid remittanceId: " + remittanceId);
        }
        LocalDate remittanceDate;
        try {
            remittanceDate = LocalDate.parse(
                    remittanceId.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException exception) {
            throw new IllegalStateException("Payhug returned an invalid remittanceId date", exception);
        }
        if (!expectedDate.equals(remittanceDate)) {
            throw new IllegalStateException("Payhug remittanceId date does not match the requested date");
        }

        int round = requiredRemittanceInt(remittance, "round");
        if (!remittanceId.endsWith("-" + round)) {
            throw new IllegalStateException("Payhug remittanceId does not match its round");
        }
        LocalDateTime sentAt;
        try {
            sentAt = LocalDateTime.parse(requiredRemittanceText(remittance, "sentAt"));
        } catch (DateTimeParseException exception) {
            throw new IllegalStateException("Payhug returned an invalid remittance sentAt value", exception);
        }
        if (!remittanceDate.equals(sentAt.toLocalDate())) {
            throw new IllegalStateException("Payhug remittance sentAt date does not match its remittanceId");
        }

        long totalAmount = requiredRemittanceLong(remittance, "totalAmount");
        int merchantCount = requiredRemittanceInt(remittance, "merchantCount");
        if (totalAmount < 0 || merchantCount < 1) {
            throw new IllegalStateException("Payhug returned invalid remittance amount or merchantCount");
        }
        PayhugRemittanceVO result = new PayhugRemittanceVO();
        result.setRemittanceId(remittanceId);
        result.setRemittanceDate(remittanceDate);
        result.setRound(round);
        result.setSentAt(sentAt);
        result.setTotalAmount(totalAmount);
        result.setMerchantCount(merchantCount);
        return result;
    }

    static PayhugRemittanceDetailVO toPayhugRemittanceDetail(
            String remittanceId, JsonNode merchant, Map<Long, String> chainByMerchantId) {
        long merchantId = requiredRemittanceLong(merchant, "merchantId");
        String chainNo = chainByMerchantId.get(merchantId);
        if (chainNo == null) {
            logger.warn(
                    "Payhug remittance {} contains merchantId {} without a local chain; saving with null CHAIN_NO",
                    remittanceId, merchantId);
        }
        String businessNumber = requiredRemittanceText(merchant, "businessNumber");
        if (!businessNumber.matches("\\d{10}")) {
            throw new IllegalStateException(
                    "Payhug remittance contains an invalid businessNumber for merchantId " + merchantId);
        }

        long amount = requiredRemittanceLong(merchant, "amount");
        int collectionCount = requiredRemittanceInt(merchant, "collectionCount");
        if (amount < 0 || collectionCount < 1) {
            throw new IllegalStateException(
                    "Payhug returned an invalid amount or collectionCount for merchantId " + merchantId);
        }
        PayhugRemittanceDetailVO result = new PayhugRemittanceDetailVO();
        result.setRemittanceId(remittanceId);
        result.setMerchantId(Long.toString(merchantId));
        result.setChainNo(chainNo);
        result.setBusinessNumber(businessNumber);
        result.setBusinessName(requiredRemittanceText(merchant, "businessName"));
        result.setAmount(amount);
        result.setCollectionCount(collectionCount);
        return result;
    }

    private static long requiredRemittanceLong(JsonNode node, String field) {
        if (!node.path(field).isIntegralNumber() || !node.path(field).canConvertToLong()) {
            throw new IllegalStateException("Payhug remittance is missing a valid " + field);
        }
        return node.path(field).asLong();
    }

    private static int requiredRemittanceInt(JsonNode node, String field) {
        if (!node.path(field).isIntegralNumber() || !node.path(field).canConvertToInt()) {
            throw new IllegalStateException("Payhug remittance is missing a valid " + field);
        }
        return node.path(field).asInt();
    }

    private static String requiredRemittanceText(JsonNode node, String field) {
        if (!node.hasNonNull(field) || !StringUtils.hasText(node.path(field).asText())) {
            throw new IllegalStateException("Payhug remittance is missing " + field);
        }
        return node.path(field).asText();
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
