package com.keronic.majestik.maven.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a test run printed: one {@code RESULT <class> <test> <status> <detail>} line per test, a
 * {@code SUMMARY tests=N failures=N errors=N} line and the {@code MAJESTIK_TESTS_COMPLETE <module>} sentinel
 * (written by the test run driver, see {@link TestDrivers}).
 */
public final class TestResults {

    static final String SENTINEL = "MAJESTIK_TESTS_COMPLETE ";
    private static final Pattern RESULT =
            Pattern.compile("RESULT (\\S+) (\\S+) (pass|fail|error)(?: (.*))?");
    private static final Pattern SUMMARY =
            Pattern.compile("SUMMARY tests=(\\d+) failures=(\\d+) errors=(\\d+)");

    /** Outcome of one test. */
    public enum Status { PASS, FAIL, ERROR }

    /** One test case. {@code name} has no trailing {@code ()}; {@code detail} is the failure text, empty on a pass. */
    public record Case(String className, String name, Status status, String detail) {
        public Case {
            detail = detail == null ? "" : detail;
        }
    }

    /** The counts printed on the SUMMARY line. */
    public record Summary(int tests, int failures, int errors) {}

    private final List<Case> cases;
    private final Optional<Summary> summary;
    private final boolean sentinelSeen;

    private TestResults(List<Case> cases, Optional<Summary> summary, boolean sentinelSeen) {
        this.cases = List.copyOf(cases);
        this.summary = summary;
        this.sentinelSeen = sentinelSeen;
    }

    /** Parses the output lines of a test run of {@code moduleName}. Unrelated lines are ignored. */
    public static TestResults parse(List<String> lines, String moduleName) {
        String sentinel = SENTINEL + moduleName;
        List<Case> cases = new ArrayList<>();
        Summary summary = null;
        boolean sentinelSeen = false;
        for (String raw : lines) {
            String line = raw.strip();
            Matcher r = RESULT.matcher(line);
            if (r.matches()) {
                cases.add(new Case(r.group(1), stripParens(r.group(2)), Status.valueOf(r.group(3).toUpperCase(Locale.ROOT)),
                        r.group(4)));
                continue;
            }
            Matcher s = SUMMARY.matcher(line);
            if (s.matches()) {
                summary = new Summary(Integer.parseInt(s.group(1)), Integer.parseInt(s.group(2)),
                        Integer.parseInt(s.group(3)));
                continue;
            }
            if (line.equals(sentinel)) {
                sentinelSeen = true;
            }
        }
        return new TestResults(cases, Optional.ofNullable(summary), sentinelSeen);
    }

    /** The test cases in the order printed. */
    public List<Case> cases() {
        return cases;
    }

    /** The SUMMARY counts, when the run printed them. */
    public Optional<Summary> summary() {
        return summary;
    }

    /** True when the completion sentinel was printed. */
    public boolean sentinelSeen() {
        return sentinelSeen;
    }

    public int failures() {
        return count(Status.FAIL);
    }

    public int errors() {
        return count(Status.ERROR);
    }

    /**
     * True when the run finished and its SUMMARY agrees with the RESULT lines: sentinel printed, SUMMARY present, the
     * same test count and the same failure and error counts.
     */
    public boolean completed() {
        if (!sentinelSeen || summary.isEmpty()) {
            return false;
        }
        Summary s = summary.get();
        return s.tests() == cases.size() && s.failures() == failures() && s.errors() == errors();
    }

    /** Why the run is not a clean success, one phrase per cause; empty when every test passed and the run completed. */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        if (!sentinelSeen) {
            problems.add("completion sentinel '" + SENTINEL.strip() + "' was not printed");
        }
        if (summary.isEmpty()) {
            problems.add("SUMMARY line was not printed");
        } else if (!completed()) {
            problems.add("SUMMARY " + summary.get() + " disagrees with the " + cases.size() + " RESULT lines");
        }
        if (failures() + errors() > 0) {
            problems.add(failures() + " failure(s), " + errors() + " error(s)");
        }
        return problems;
    }

    private int count(Status status) {
        int n = 0;
        for (Case c : cases) {
            if (c.status() == status) {
                n++;
            }
        }
        return n;
    }

    private static String stripParens(String name) {
        return name.endsWith("()") ? name.substring(0, name.length() - 2) : name;
    }
}
