package com.web.manage.common.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;

class TotalCodeListFilterParserTest {

    @Test
    void parsesLegacyCodeListFilterIntoBoundValues() {
        Map<String, Object> parameters = TotalCodeListFilterParser.parse(
                "('BANK_CD','CARD_ACQ') AND CHK_CD1 = 'COLL' AND CHK_CD2='M' AND CODE LIKE 'W%'");

        assertEquals(Arrays.asList("BANK_CD", "CARD_ACQ"), parameters.get("codeGroups"));
        assertEquals("COLL", parameters.get("chk_cd1"));
        assertEquals("M", parameters.get("chk_cd2"));
        assertEquals("W%", parameters.get("codeLike"));
    }

    @Test
    void rejectsUnrecognizedSqlExpressions() {
        assertThrows(IllegalArgumentException.class,
                () -> TotalCodeListFilterParser.parse("('BANK_CD') OR 1=1"));
        assertThrows(IllegalArgumentException.class,
                () -> TotalCodeListFilterParser.parse("('BANK_CD') AND CHK_CD1 = 'X' OR 1=1"));
    }
}
