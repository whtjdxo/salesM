package com.web.manage.api.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.web.manage.api.domain.PayhugDepositVO;
import com.web.manage.api.mapper.PayhugDataMapper;

@Service
public class PayhugBankDataService {
    private final PayhugDataMapper payhugDataMapper;

    public PayhugBankDataService(PayhugDataMapper payhugDataMapper) {
        this.payhugDataMapper = payhugDataMapper;
    }

    @Transactional
    public int saveTransactions(List<PayhugDepositVO> transactions) {
        int inserted = 0;
        for (PayhugDepositVO transaction : transactions) {
            inserted += payhugDataMapper.insertPayhugDeposit(transaction);
        }
        return inserted;
    }
}
