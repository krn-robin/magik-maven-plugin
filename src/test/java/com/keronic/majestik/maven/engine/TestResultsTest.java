package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class TestResultsTest {

    // Output of the test run driver for calc_test (docs/reports/2026-11-24-munit-test-spike.md, step 3).
    private static final List<String> CLEAN_RUN = List.of(
            "RESULT calc_test_case test_add_errors() error test_add_errors() [user:calc_test_case] : 'boom'",
            "RESULT calc_test_case test_add_passes() pass ",
            "RESULT calc_test_case test_add_fails() fail test_add_fails() [user:calc_test_case] : 'wrong'",
            "SUMMARY tests=3 failures=1 errors=1",
            "MAJESTIK_TESTS_COMPLETE calc_test");

    @Test
    void parsesEachResultLineAndTheSummary() {
        TestResults r = TestResults.parse(CLEAN_RUN, "calc_test");

        assertEquals(3, r.cases().size());
        TestResults.Case pass = r.cases().get(1);
        assertEquals("calc_test_case", pass.className());
        assertEquals("test_add_passes", pass.name());
        assertEquals(TestResults.Status.PASS, pass.status());
        assertEquals("", pass.detail());
        assertEquals(TestResults.Status.ERROR, r.cases().get(0).status());
        assertEquals("test_add_fails() [user:calc_test_case] : 'wrong'", r.cases().get(2).detail());
        assertEquals(new TestResults.Summary(3, 1, 1), r.summary().orElseThrow());
        assertTrue(r.sentinelSeen());
        assertEquals(1, r.failures());
        assertEquals(1, r.errors());
    }

    @Test
    void aRunWithFailuresIsCompleteButNotClean() {
        TestResults r = TestResults.parse(CLEAN_RUN, "calc_test");

        assertTrue(r.completed());
        assertEquals(List.of("1 failure(s), 1 error(s)"), r.problems());
    }

    @Test
    void aCleanRunHasNoProblems() {
        TestResults r = TestResults.parse(List.of(
                "RESULT c t1 pass ",
                "SUMMARY tests=1 failures=0 errors=0",
                "MAJESTIK_TESTS_COMPLETE c"), "c");

        assertTrue(r.completed());
        assertTrue(r.problems().isEmpty());
    }

    @Test
    void aMissingSummaryIsNotCompleteEvenWhenEveryTestPassed() {
        TestResults r = TestResults.parse(List.of("RESULT c t1 pass ", "MAJESTIK_TESTS_COMPLETE c"), "c");

        assertFalse(r.completed());
        assertTrue(r.problems().contains("SUMMARY line was not printed"));
    }

    @Test
    void aMissingSentinelIsNotComplete() {
        TestResults r = TestResults.parse(List.of("RESULT c t1 pass ", "SUMMARY tests=1 failures=0 errors=0"), "c");

        assertFalse(r.completed());
        assertTrue(r.problems().stream().anyMatch(p -> p.contains("sentinel")));
    }

    @Test
    void aSummaryThatDisagreesWithTheResultLinesIsNotComplete() {
        TestResults r = TestResults.parse(List.of("RESULT c t1 pass ", "SUMMARY tests=2 failures=0 errors=0",
                "MAJESTIK_TESTS_COMPLETE c"), "c");

        assertFalse(r.completed());
    }

    @Test
    void sentinelOfAnotherModuleDoesNotCount() {
        TestResults r = TestResults.parse(List.of("SUMMARY tests=0 failures=0 errors=0",
                "MAJESTIK_TESTS_COMPLETE other"), "c");

        assertFalse(r.sentinelSeen());
        assertFalse(r.completed());
    }

    @Test
    void ignoresLoadNoiseAndTrimsCarriageReturns() {
        TestResults r = TestResults.parse(List.of("Removing exemplar match", "RESULT c t1 pass ",
                "SUMMARY tests=1 failures=0 errors=0\r", "MAJESTIK_TESTS_COMPLETE c\r"), "c");

        assertEquals(1, r.cases().size());
        assertTrue(r.completed());
    }
}
