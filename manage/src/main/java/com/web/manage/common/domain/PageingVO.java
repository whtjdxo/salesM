package com.web.manage.common.domain;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import lombok.Data;

@Data
public class PageingVO implements Serializable{

    private static final Pattern SQL_SORT_COLUMN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

	/**
	 * 
	 */
	private static final long serialVersionUID = 7227522246573477467L;
	
	/** 현재페이지 */
    private int draw = 1;
    
    /** 페이지갯수 */
    private int total = 0;
    
    /** 전체 갯수 */
    private int records = 0;
    
    /** 전체 갯수 */
    private int start = 0;

    /** 페이지 크기 **/
    private int length = 20;

    private List<HashMap<String, Object>> columns;

    private HashMap<String, Object> search;

    private List<HashMap<String, Object>> order;

    @SuppressWarnings("unchecked")
    public void setPageingVO(HashMap<String, Object> search) {
        this.columns = (List<HashMap<String, Object>>) search.get("columns");
        this.search = (HashMap<String, Object>) search.get("search");
        this.order = (List<HashMap<String, Object>>) search.get("order");
        this.draw = (int) search.get("draw");
        this.length = (int) search.get("length");
        this.start = (int) search.get("start");
        validateSortInput();
    }

    private void validateSortInput() {
        if (order != null && !order.isEmpty()) {
            for (HashMap<String, Object> sort : order) {
                if (sort == null) {
                    throw new IllegalArgumentException("Invalid sort request");
                }

                int columnIndex;
                try {
                    columnIndex = Integer.parseInt(String.valueOf(sort.get("column")));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Invalid sort column index", e);
                }
                if (columns == null || columnIndex < 0 || columnIndex >= columns.size()) {
                    throw new IllegalArgumentException("Sort column index is out of range");
                }

                validateSortColumn(columns.get(columnIndex));

                String direction = String.valueOf(sort.get("dir"));
                if (!"ASC".equalsIgnoreCase(direction) && !"DESC".equalsIgnoreCase(direction)) {
                    throw new IllegalArgumentException("Invalid sort direction");
                }
                sort.put("dir", direction.toUpperCase(Locale.ROOT));
            }
        } else if (columns != null && !columns.isEmpty() && columns.get(0) != null
                && columns.get(0).get("data") != null) {
            validateSortColumn(columns.get(0));
        }
    }

    private void validateSortColumn(HashMap<String, Object> column) {
        if (column == null || !(column.get("data") instanceof String)
                || !SQL_SORT_COLUMN.matcher((String) column.get("data")).matches()) {
            throw new IllegalArgumentException("Invalid sort column");
        }
    }

}
