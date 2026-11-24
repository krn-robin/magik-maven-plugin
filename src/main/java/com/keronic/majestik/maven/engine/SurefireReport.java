package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes {@link TestResults} as one Surefire/JUnit XML suite, {@code TEST-<module>.xml}. */
public final class SurefireReport {

    private SurefireReport() {}

    /** Writes the report to {@code file}, creating its directory. The suite is named {@code suiteName}. */
    public static Path write(Path file, String suiteName, TestResults results) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(file, render(suiteName, results), UTF_8);
        return file;
    }

    /** The XML text of the report. Failures and errors carry the detail as their {@code message}. */
    public static String render(String suiteName, TestResults results) {
        StringBuilder x = new StringBuilder();
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<testsuite name=\"").append(escape(suiteName)).append("\" tests=\"")
                .append(results.cases().size()).append("\" errors=\"").append(results.errors())
                .append("\" skipped=\"0\" failures=\"").append(results.failures()).append("\" time=\"0\">\n");
        x.append("  <properties/>\n");
        for (TestResults.Case c : results.cases()) {
            x.append("  <testcase name=\"").append(escape(c.name())).append("\" classname=\"")
                    .append(escape(c.className())).append("\" time=\"0\"");
            switch (c.status()) {
                case PASS -> x.append("/>\n");
                case FAIL -> x.append(">\n    <failure message=\"").append(escape(c.detail()))
                        .append("\" type=\"assertion_failed\"/>\n  </testcase>\n");
                case ERROR -> x.append(">\n    <error message=\"").append(escape(c.detail()))
                        .append("\" type=\"error\"/>\n  </testcase>\n");
            }
        }
        x.append("</testsuite>\n");
        return x.toString();
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&apos;");
                case '\r', '\n', '\t' -> b.append("&#").append((int) ch).append(';');
                default -> b.append(ch);
            }
        }
        return b.toString();
    }
}
