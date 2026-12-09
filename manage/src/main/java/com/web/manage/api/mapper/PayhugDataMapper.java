package com.web.manage.api.mapper;

import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Mapper;

import com.web.manage.api.domain.PayhugChain;
import com.web.manage.api.domain.PayhugDepositVO;
import com.web.manage.api.domain.PayhugDepositProcessVO;
import com.web.manage.api.domain.PayhugRemittanceDetailVO;
import com.web.manage.api.domain.PayhugRemittanceVO;

@Mapper
public interface PayhugDataMapper {
    List<PayhugChain> getHugChains();

    PayhugChain getHugChainForUser(Map<String, String> params);

    String getPayhugClientSecret();

    int insertPayhugDeposit(PayhugDepositVO deposit);

    void callProcPayhugDeposit(PayhugDepositProcessVO process);

    int upsertPayhugRemittance(PayhugRemittanceVO remittance);

    int upsertPayhugRemittanceDetail(PayhugRemittanceDetailVO detail);
}
