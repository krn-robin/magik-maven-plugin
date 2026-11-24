package com.keronic.majestik.maven;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import org.apache.maven.plugin.MojoExecutionException;

/**
 * Values baked into the plugin at build time ({@code src/main/resources-filtered}, see the pom). They supply the
 * defaults that Maven would otherwise take from a project's {@code majestik.engine.version} property, which stays
 * unresolved (the literal {@code ${...}} text) when a goal runs outside any project.
 */
public final class PluginDefaults {

    static final String RESOURCE = "com/keronic/majestik/maven/defaults.properties";
    private static final String ENGINE_VERSION = "engine.version";
    private static final String PLUGIN_VERSION = "plugin.version";

    private static final Properties VALUES = load();

    private PluginDefaults() {
    }

    /** The engine release the plugin was built to use, or null when the build did not filter it in. */
    public static String engineVersion() {
        return known(VALUES.getProperty(ENGINE_VERSION));
    }

    /** The version of this plugin, or null when the build did not filter it in. */
    public static String pluginVersion() {
        return known(VALUES.getProperty(PLUGIN_VERSION));
    }

    /**
     * The configured engine version, or the plugin default when {@code configured} is blank or still an unresolved
     * {@code ${...}} expression. Null when neither is usable.
     */
    public static String orDefaultEngineVersion(String configured) {
        String value = known(configured == null ? null : configured.strip());
        return value != null ? value : engineVersion();
    }

    /** {@link #orDefaultEngineVersion} that fails the goal when no engine version is known at all. */
    public static String requireEngineVersion(String configured) throws MojoExecutionException {
        String value = orDefaultEngineVersion(configured);
        if (value == null) {
            throw new MojoExecutionException("no engine version: set -Dmagik.engineVersion=<release>"
                    + " or the majestik.engine.version property");
        }
        return value;
    }

    /** Null for blank or unresolved {@code ${...}} text, else the value itself. */
    static String known(String value) {
        if (value == null) {
            return null;
        }
        String v = value.strip();
        if (v.isEmpty() || v.startsWith("${")) {
            return null;
        }
        return v;
    }

    private static Properties load() {
        Properties properties = new Properties();
        try (InputStream in = PluginDefaults.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + RESOURCE, e);
        }
        return properties;
    }
}
