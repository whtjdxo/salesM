package com.web.manage.api.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import lombok.Data;

@Data
public class PayhugRemittanceVO {
    private String remittanceId;
    private LocalDate remittanceDate;
    private int round;
    private LocalDateTime sentAt;
    private long totalAmount;
    private int merchantCount;
}
