package com.web.manage;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "payhug.api")
public class PayhugApiProperties {
    private boolean enabled;
    private String baseUrl;
    private String bearerToken;
    private int pageSize = 1000;
    private List<Merchant> merchants = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getBearerToken() {
        return bearerToken;
    }

    public void setBearerToken(String bearerToken) {
        this.bearerToken = bearerToken;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    public List<Merchant> getMerchants() {
        return merchants;
    }

    public void setMerchants(List<Merchant> merchants) {
        this.merchants = merchants;
    }

    public static class Merchant {
        private String id;
        private String chainNo;
        private String bankCd;
        private String accountNo;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getChainNo() {
            return chainNo;
        }

        public void setChainNo(String chainNo) {
            this.chainNo = chainNo;
        }

        public String getBankCd() {
            return bankCd;
        }

        public void setBankCd(String bankCd) {
            this.bankCd = bankCd;
        }

        public String getAccountNo() {
            return accountNo;
        }

        public void setAccountNo(String accountNo) {
            this.accountNo = accountNo;
        }
    }
}
