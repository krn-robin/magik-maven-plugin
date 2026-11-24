package com.keronic.majestik.maven;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class PluginDefaultsTest {

    @Test
    void engineAndPluginVersionsAreFilteredIn() {
        assertNotNull(PluginDefaults.engineVersion());
        assertEquals("2026.11.18.3", PluginDefaults.engineVersion());
        assertNotNull(PluginDefaults.pluginVersion());
        assertNull(PluginDefaults.known("${project.version}"));
    }

    @Test
    void blankOrUnresolvedConfiguredValuesFallBackToTheDefault() {
        assertEquals("2026.11.18.3", PluginDefaults.orDefaultEngineVersion(null));
        assertEquals("2026.11.18.3", PluginDefaults.orDefaultEngineVersion("  "));
        assertEquals("2026.11.18.3", PluginDefaults.orDefaultEngineVersion("${majestik.engine.version}"));
        assertEquals("2026.1.1", PluginDefaults.orDefaultEngineVersion(" 2026.1.1 "));
    }
}
