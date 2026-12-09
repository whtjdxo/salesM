package com.web.manage.api.domain;

import lombok.Data;

@Data
public class PayhugDepositProcessVO {
    private String chainNo;
    private String userId;
    private Integer resultCode;
    private String resultMsg;
}
