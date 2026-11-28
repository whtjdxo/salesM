package com.web.manage.api.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.web.manage.api.domain.ScrapBankDataVO;
import com.web.manage.api.domain.ScrapProcTransVO;
import com.web.manage.api.mapper.ScrapMapper;

@Service
public class PayhugBankDataService {
    private final ScrapMapper scrapMapper;

    public PayhugBankDataService(ScrapMapper scrapMapper) {
        this.scrapMapper = scrapMapper;
    }

    @Transactional
    public int saveTransactions(String chainNo, List<ScrapBankDataVO> transactions) {
        int inserted = 0;
        for (ScrapBankDataVO transaction : transactions) {
            inserted += scrapMapper.scrapUploadPayhugBankData(transaction);
        }

        if (inserted > 0) {
            ScrapProcTransVO proc = new ScrapProcTransVO();
            proc.setChainNo(chainNo);
            proc.setUserId("SCRAPSYS");
            scrapMapper.callProcTransBankDeposit(proc);
            if (proc.getResultCode() != 0) {
                throw new IllegalStateException("Payhug bank transaction processing failed: " + proc.getResultMsg());
            }
        }
        return inserted;
    }
}
