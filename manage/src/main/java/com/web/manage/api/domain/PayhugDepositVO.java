package com.web.manage.api.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import lombok.Data;

@Data
public class PayhugDepositVO {
    private Long transactionId;
    private String chainNo;
    private Long merchantId;
    private LocalDate tranDate;
    private String tranTime;
    private LocalDateTime tranAt;
    private String direction;
    private Long inAmount;
    private Long outAmount;
    private Long remainAmount;
    private String desc1;
    private String desc2;
    private String method1;
    private String platformCode;
    private String platformName;
}
