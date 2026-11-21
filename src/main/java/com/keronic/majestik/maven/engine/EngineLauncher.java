package com.keronic.majestik.maven.engine;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/** Forks the Majestik engine JVM on a driver file and checks its outcome. */
public final class EngineLauncher {

    public static final String MAIN_CLASS = "com.keronic.majestik.runtime.Main";

    private static final String SENTINEL = "MAJESTIK_BUILD_COMPLETE ";
    private static final int TAIL_LINES = 20;

    /** Exit code plus every output line (stdout and stderr merged), in order. */
    public record LaunchResult(int exitCode, List<String> lines) {
        public LaunchResult {
            lines = List.copyOf(lines);
        }
    }

    private EngineLauncher() {}

    /** The {@code java} binary of the JVM running this plugin. */
    public static Path defaultJava() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        return Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java");
    }

    /** {@code java [jvmArgs...] -cp <classpath> com.keronic.majestik.runtime.Main <driver>}. */
    public static List<String> command(Path java, List<Path> classpath, List<String> jvmArgs, Path driver) {
        if (classpath == null || classpath.isEmpty()) {
            throw new IllegalArgumentException("classpath must not be empty");
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(java.toString());
        cmd.addAll(jvmArgs);
        cmd.add("-cp");
        cmd.add(String.join(File.pathSeparator, classpath.stream().map(Path::toString).toList()));
        cmd.add(MAIN_CLASS);
        cmd.add(driver.toString());
        return cmd;
    }

    /** Runs {@code command} in {@code workingDir}, passing each output line to {@code lineSink} as it arrives. */
    public static LaunchResult run(List<String> command, Path workingDir, Consumer<String> lineSink)
            throws IOException, InterruptedException {
        Objects.requireNonNull(lineSink, "lineSink");
        ProcessBuilder pb = new ProcessBuilder(command).redirectErrorStream(true);
        if (workingDir != null) {
            pb.directory(workingDir.toFile());
        }
        Process process = pb.start();
        process.getOutputStream().close();
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lineSink.accept(line);
                lines.add(line);
            }
        }
        return new LaunchResult(process.waitFor(), lines);
    }

    /** Fails unless the exit code is 0 and the output has a {@code MAJESTIK_BUILD_COMPLETE <moduleName>} line. */
    public static void check(LaunchResult r, String moduleName) throws EngineFailureException {
        String sentinel = SENTINEL + moduleName;
        boolean sentinelSeen = r.lines().stream().anyMatch(l -> l.strip().equals(sentinel));
        if (r.exitCode() == 0 && sentinelSeen) {
            return;
        }
        List<String> causes = new ArrayList<>();
        if (r.exitCode() != 0) {
            causes.add("engine exited with code " + r.exitCode());
        }
        if (!sentinelSeen) {
            causes.add("sentinel '" + sentinel + "' was not printed");
        }
        int from = Math.max(0, r.lines().size() - TAIL_LINES);
        StringBuilder msg = new StringBuilder("Engine build of module '").append(moduleName).append("' failed: ")
                .append(String.join("; ", causes))
                .append("\nlast ").append(r.lines().size() - from).append(" output lines:");
        for (String line : r.lines().subList(from, r.lines().size())) {
            msg.append('\n').append(line);
        }
        throw new EngineFailureException(msg.toString());
    }
}
