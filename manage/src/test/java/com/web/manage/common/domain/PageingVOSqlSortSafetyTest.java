package com.web.manage.common.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.Test;

class PageingVOSqlSortSafetyTest {

    @Test
    void acceptsIdentifierAndNormalizesDirection() {
        HashMap<String, Object> order = new HashMap<>();
        order.put("column", 0);
        order.put("dir", "asc");

        PageingVO pageing = createPageing("chain_nm", order);

        assertEquals("ASC", pageing.getOrder().get(0).get("dir"));
    }

    @Test
    void rejectsSqlInSortColumnAndDirection() {
        HashMap<String, Object> validOrder = new HashMap<>();
        validOrder.put("column", 0);
        validOrder.put("dir", "asc");
        assertThrows(IllegalArgumentException.class,
                () -> createPageing("chain_nm, (SELECT SLEEP(5))", validOrder));

        HashMap<String, Object> invalidDirection = new HashMap<>();
        invalidDirection.put("column", 0);
        invalidDirection.put("dir", "asc; DROP TABLE TB_USER");
        assertThrows(IllegalArgumentException.class,
                () -> createPageing("chain_nm", invalidDirection));
    }

    @Test
    void rejectsInvalidSortIndexesAndDefaultColumns() {
        HashMap<String, Object> invalidIndex = new HashMap<>();
        invalidIndex.put("column", 1);
        invalidIndex.put("dir", "asc");
        assertThrows(IllegalArgumentException.class,
                () -> createPageing("chain_nm", invalidIndex));

        assertThrows(IllegalArgumentException.class,
                () -> createPageing("chain_nm DESC; SELECT 1", null));
    }

    @Test
    void allowsUnsortableDefaultColumnWhenItHasNoDataKey() {
        PageingVO pageing = createPageing(null, null);

        assertEquals(0, pageing.getOrder().size());
    }

    private PageingVO createPageing(String sortColumn, HashMap<String, Object> order) {
        HashMap<String, Object> column = new HashMap<>();
        column.put("data", sortColumn);
        List<HashMap<String, Object>> columns = new ArrayList<>();
        columns.add(column);

        List<HashMap<String, Object>> orders = new ArrayList<>();
        if (order != null) {
            orders.add(order);
        }

        HashMap<String, Object> request = new HashMap<>();
        request.put("columns", columns);
        request.put("order", orders);
        request.put("draw", 1);
        request.put("length", 20);
        request.put("start", 0);

        PageingVO pageing = new PageingVO();
        pageing.setPageingVO(request);
        return pageing;
    }
}
