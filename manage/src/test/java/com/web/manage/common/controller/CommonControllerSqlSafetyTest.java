package com.web.manage.common.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CommonControllerSqlSafetyTest {

    @Test
    void onlyAllowsKnownLinkChainSortColumns() {
        assertEquals("biz_no", CommonController.getLinkChainSortColumn("biz_no"));
        assertEquals("chain_nm", CommonController.getLinkChainSortColumn("TC.CHAIN_NM; DROP TABLE TB_USER"));
    }

    @Test
    void normalizesLinkChainSortDirection() {
        assertEquals("ASC", CommonController.getLinkChainSortDirection("asc"));
        assertEquals("DESC", CommonController.getLinkChainSortDirection("desc; DROP TABLE TB_USER"));
    }
}
