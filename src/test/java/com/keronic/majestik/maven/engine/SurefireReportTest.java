package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SurefireReportTest {

    @TempDir
    Path tmp;

    private static final TestResults RESULTS = TestResults.parse(List.of(
            "RESULT calc_test_case test_add_passes() pass ",
            "RESULT calc_test_case test_add_fails() fail test_add_fails() : 'a < b & \"c\"'",
            "RESULT calc_test_case test_add_errors() error test_add_errors() : 'boom'",
            "SUMMARY tests=3 failures=1 errors=1",
            "MAJESTIK_TESTS_COMPLETE calc_test"), "calc_test");

    @Test
    void writesOneSuiteNamedAfterTheModuleWithStandardAttributes() {
        String xml = SurefireReport.render("calc_test", RESULTS);

        assertTrue(xml.contains("<testsuite name=\"calc_test\" tests=\"3\" errors=\"1\" skipped=\"0\" failures=\"1\""),
                xml);
        assertTrue(xml.contains("<testcase name=\"test_add_passes\" classname=\"calc_test_case\" time=\"0\"/>"), xml);
    }

    @Test
    void failuresAndErrorsCarryTheirDetailEscaped() {
        String xml = SurefireReport.render("calc_test", RESULTS);

        assertTrue(xml.contains("<failure message=\"test_add_fails() : &apos;a &lt; b &amp; &quot;c&quot;&apos;\""), xml);
        assertTrue(xml.contains("<error message=\"test_add_errors() : &apos;boom&apos;\""), xml);
    }

    @Test
    void writesTheFileAndItsDirectory() throws IOException {
        Path file = tmp.resolve("surefire-reports").resolve("TEST-calc_test.xml");
        SurefireReport.write(file, "calc_test", RESULTS);

        assertEquals(SurefireReport.render("calc_test", RESULTS), Files.readString(file));
    }
}
