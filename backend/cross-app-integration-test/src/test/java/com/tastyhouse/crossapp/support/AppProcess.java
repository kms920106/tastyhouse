package com.tastyhouse.crossapp.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class AppProcess {

    private static final Duration POLL_INTERVAL = Duration.ofMillis(500);
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);
    private static final int TAIL_LINES = 50;

    private final String name;
    private final Process process;
    private final Path logFile;
    private final int port;

    private AppProcess(String name, Process process, Path logFile, int port) {
        this.name = name;
        this.process = process;
        this.logFile = logFile;
        this.port = port;
    }

    static AppProcess start(String name, Path jar, Path workDir, Map<String, String> environment, List<String> arguments) {
        try {
            Files.createDirectories(workDir);
            Path runJar = workDir.resolveSibling(name + "-app.jar");
            Files.copy(jar, runJar, StandardCopyOption.REPLACE_EXISTING);
            int port = freePort();
            Path logFile = workDir.resolveSibling(name + ".log");
            Files.deleteIfExists(logFile);
            List<String> command = new ArrayList<>();
            command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            command.add("-jar");
            command.add(runJar.toString());
            command.add("--server.port=" + port);
            command.addAll(arguments);
            ProcessBuilder builder = new ProcessBuilder(command)
                .directory(workDir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(logFile.toFile());
            Map<String, String> env = builder.environment();
            String path = env.get("PATH");
            String home = env.get("HOME");
            env.clear();
            if (path != null) {
                env.put("PATH", path);
            }
            if (home != null) {
                env.put("HOME", home);
            }
            env.putAll(environment);
            return new AppProcess(name, builder.start(), logFile, port);
        } catch (IOException e) {
            throw new UncheckedIOException(name + " 프로세스 기동 실패", e);
        }
    }

    void awaitLog(String marker, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (readLog().contains(marker)) {
                return;
            }
            if (!process.isAlive()) {
                throw new IllegalStateException(
                    name + " 프로세스가 [" + marker + "] 전에 종료됨(exit " + process.exitValue() + ")\n" + tail());
            }
            sleep(POLL_INTERVAL);
        }
        throw new IllegalStateException(name + " 로그에 " + timeout.toSeconds() + "초 안에 [" + marker + "]가 없음\n" + tail());
    }

    void assertAlive() {
        if (!process.isAlive()) {
            throw new IllegalStateException(name + " 프로세스가 종료됨(exit " + process.exitValue() + ")\n" + tail());
        }
    }

    public int countLogOccurrences(String marker) {
        String log = readLog();
        int occurrences = 0;
        int from = log.indexOf(marker);
        while (from >= 0) {
            occurrences++;
            from = log.indexOf(marker, from + marker.length());
        }
        return occurrences;
    }

    String baseUrl() {
        return "http://localhost:" + port;
    }

    String tail() {
        String[] lines = readLog().split("\n");
        int from = Math.max(0, lines.length - TAIL_LINES);
        StringBuilder builder = new StringBuilder("---- " + name + " 로그 마지막 " + TAIL_LINES + "줄 (" + logFile + ") ----\n");
        for (int i = from; i < lines.length; i++) {
            builder.append(lines[i]).append('\n');
        }
        return builder.toString();
    }

    void stop() {
        if (!process.isAlive()) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(STOP_TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    private String readLog() {
        try {
            if (!Files.exists(logFile)) {
                return "";
            }
            return new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("기동 대기 중 인터럽트", e);
        }
    }
}
