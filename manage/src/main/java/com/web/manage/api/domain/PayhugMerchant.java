package com.web.manage.api.domain;

import lombok.Data;

@Data
public class PayhugMerchant {
    private Long merchantId;
    private String businessNumber;
    private String businessName;
    private Boolean lockAccountLinked;
}
