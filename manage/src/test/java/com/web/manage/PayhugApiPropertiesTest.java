package com.web.manage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class PayhugApiPropertiesTest {
    @Test
    void blankDateSettingsBindAsNullAndTrueIsEnabled() {
        PayhugApiProperties properties = bind(Map.of(
                "payhug.api.enabled", "True",
                "payhug.api.from", "",
                "payhug.api.to", ""));

        assertTrue(properties.isEnabled());
        assertNull(properties.getFrom());
        assertNull(properties.getTo());
    }

    @Test
    void dateSettingsUseIsoLocalDateFormat() {
        PayhugApiProperties properties = bind(Map.of(
                "payhug.api.from", "2026-12-01",
                "payhug.api.to", "2026-12-04"));

        assertEquals(LocalDate.of(2026, 12, 1), properties.getFrom());
        assertEquals(LocalDate.of(2026, 12, 4), properties.getTo());
    }

    @Test
    void rejectsNonIsoDateSettings() {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(
                Map.of("payhug.api.from", "2026/12/01"));
        Binder binder = new Binder(source);

        assertThrows(BindException.class,
                () -> binder.bind("payhug.api", Bindable.of(PayhugApiProperties.class)));
    }

    private PayhugApiProperties bind(Map<String, String> values) {
        Binder binder = new Binder(new MapConfigurationPropertySource(values));
        return binder.bind("payhug.api", Bindable.of(PayhugApiProperties.class)).get();
    }
}
