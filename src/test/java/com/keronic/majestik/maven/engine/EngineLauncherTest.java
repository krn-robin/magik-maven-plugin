package com.keronic.majestik.maven.engine;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.keronic.majestik.maven.engine.EngineLauncher.LaunchResult;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

class EngineLauncherTest {

    @TempDir
    Path tmp;

    @Test
    void commandHasExpectedShape() {
        Path java = Path.of("/jdk/bin/java");
        Path a = Path.of("/x/a.jar");
        Path b = Path.of("/x/b.jar");
        Path driver = Path.of("/w/driver.magik");
        List<String> cmd = EngineLauncher.command(java, List.of(a, b), List.of("-Xmx1g", "-Dk=v"), driver);
        assertEquals(List.of(java.toString(), "-Xmx1g", "-Dk=v", "-cp",
                a + File.pathSeparator + b, EngineLauncher.MAIN_CLASS, driver.toString()), cmd);
    }

    @Test
    void commandRejectsEmptyClasspath() {
        assertThrows(IllegalArgumentException.class, () -> EngineLauncher.command(
                Path.of("java"), List.of(), List.of(), Path.of("d.magik")));
    }

    @Test
    void defaultJavaUnderJavaHome() {
        Path java = EngineLauncher.defaultJava();
        assertTrue(java.startsWith(Path.of(System.getProperty("java.home"))), java.toString());
        assertTrue(java.getFileName().toString().startsWith("java"));
    }

    @Test
    void checkPassesWithSentinelAndZeroExit() {
        LaunchResult r = new LaunchResult(0, List.of("built x", "  MAJESTIK_BUILD_COMPLETE my_mod  "));
        assertDoesNotThrow(() -> EngineLauncher.check(r, "my_mod"));
    }

    @Test
    void checkFailsOnNonZeroExitAndReportsTail() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            lines.add(String.format("L%02d", i));
        }
        lines.add("MAJESTIK_BUILD_COMPLETE my_mod");
        LaunchResult r = new LaunchResult(3, lines);
        EngineFailureException e = assertThrows(EngineFailureException.class,
                () -> EngineLauncher.check(r, "my_mod"));
        assertTrue(e.getMessage().contains("code 3"), e.getMessage());
        assertTrue(e.getMessage().contains("L24"), e.getMessage());
        assertTrue(e.getMessage().contains("L06"), e.getMessage());
        assertFalse(e.getMessage().contains("L05"), e.getMessage());
    }

    @Test
    void checkFailsWithoutSentinel() {
        LaunchResult r = new LaunchResult(0, List.of("built x"));
        EngineFailureException e = assertThrows(EngineFailureException.class,
                () -> EngineLauncher.check(r, "my_mod"));
        assertTrue(e.getMessage().contains("MAJESTIK_BUILD_COMPLETE my_mod"), e.getMessage());
    }

    @Test
    void checkFailsWithSentinelForDifferentModule() {
        LaunchResult r = new LaunchResult(0, List.of("MAJESTIK_BUILD_COMPLETE other_mod"));
        assertThrows(EngineFailureException.class, () -> EngineLauncher.check(r, "my_mod"));
    }

    /** Writes a /bin/sh stand-in for the engine: prints two lines (one to stderr), the sentinel, then exits. */
    private Path fakeEngine(int exitCode, String sentinelModule) throws IOException {
        Path script = tmp.resolve("fake-engine.sh");
        Files.writeString(script, """
                #!/bin/sh
                echo "hello out"
                echo "to err" 1>&2
                echo "MAJESTIK_BUILD_COMPLETE %s"
                exit %d
                """.formatted(sentinelModule, exitCode));
        Set<java.nio.file.attribute.PosixFilePermission> perms = Files.getPosixFilePermissions(script);
        perms.add(java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE);
        Files.setPosixFilePermissions(script, perms);
        return script;
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void runStreamsMergedOutputAndReturnsExitCode() throws Exception {
        Path script = fakeEngine(0, "my_mod");
        List<String> seen = new ArrayList<>();
        LaunchResult r = EngineLauncher.run(List.of("/bin/sh", script.toString()), tmp, seen::add);
        assertEquals(0, r.exitCode());
        assertEquals(List.of("hello out", "to err", "MAJESTIK_BUILD_COMPLETE my_mod"), r.lines());
        assertEquals(r.lines(), seen);
        assertDoesNotThrow(() -> EngineLauncher.check(r, "my_mod"));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void runThenCheckFailsOnNonZeroExit() throws Exception {
        Path script = fakeEngine(7, "my_mod");
        LaunchResult r = EngineLauncher.run(List.of("/bin/sh", script.toString()), tmp, line -> { });
        assertEquals(7, r.exitCode());
        assertThrows(EngineFailureException.class, () -> EngineLauncher.check(r, "my_mod"));
    }
}
