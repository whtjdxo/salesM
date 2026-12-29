package com.web.manage.common.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TotalCodeListFilterParser {

    private static final Pattern GROUPS = Pattern.compile("^\\s*\\(([^()]*)\\)(.*)$", Pattern.DOTALL);
    private static final Pattern GROUP_VALUES = Pattern.compile("\\s*'[^']+'\\s*(?:,\\s*'[^']+'\\s*)*");
    private static final Pattern QUOTED_VALUE = Pattern.compile("'([^']+)'");
    private static final Pattern FILTER = Pattern.compile(
            "^\\s+AND\\s+(CHK_CD1|CHK_CD2)\\s*=\\s*'([^']*)'|^\\s+AND\\s+CODE\\s+LIKE\\s+'([^']*)'",
            Pattern.CASE_INSENSITIVE);

    private TotalCodeListFilterParser() {
    }

    public static Map<String, Object> parse(String filter) {
        Matcher groupsMatcher = GROUPS.matcher(filter == null ? "" : filter);
        if (!groupsMatcher.matches() || !GROUP_VALUES.matcher(groupsMatcher.group(1)).matches()) {
            throw new IllegalArgumentException("Invalid code-list filter");
        }

        List<String> groups = new ArrayList<>();
        Matcher valueMatcher = QUOTED_VALUE.matcher(groupsMatcher.group(1));
        while (valueMatcher.find()) {
            groups.add(valueMatcher.group(1));
        }

        Map<String, Object> parameters = new HashMap<>();
        parameters.put("codeGroups", groups);

        String remaining = groupsMatcher.group(2);
        while (!remaining.trim().isEmpty()) {
            Matcher filterMatcher = FILTER.matcher(remaining);
            if (!filterMatcher.find()) {
                throw new IllegalArgumentException("Invalid code-list filter");
            }

            if (filterMatcher.group(1) != null) {
                String key = filterMatcher.group(1).toLowerCase(Locale.ROOT);
                if (parameters.putIfAbsent(key, filterMatcher.group(2)) != null) {
                    throw new IllegalArgumentException("Duplicate code-list filter");
                }
            } else if (parameters.putIfAbsent("codeLike", filterMatcher.group(3)) != null) {
                throw new IllegalArgumentException("Duplicate code-list filter");
            }
            remaining = remaining.substring(filterMatcher.end());
        }

        return parameters;
    }
}
