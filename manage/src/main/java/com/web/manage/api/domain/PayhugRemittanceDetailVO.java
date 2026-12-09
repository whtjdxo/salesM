package com.web.manage.api.domain;

import lombok.Data;

@Data
public class PayhugRemittanceDetailVO {
    private String remittanceId;
    private String merchantId;
    private String chainNo;
    private String businessNumber;
    private String businessName;
    private long amount;
    private int collectionCount;
}
