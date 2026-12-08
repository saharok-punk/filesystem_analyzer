package ru.bykov.filesystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** GNU stat — дополнительный источник атрибутов в Linux, не обязательный для запуска. */
final class DiskProbe {
    record Result(Long allocatedBytes, Instant created) {}
    private static final Result UNKNOWN = new Result(null, null);
    private static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    private final Path command;
    DiskProbe() {
        command = OS.equals("linux") && Files.isExecutable(Path.of("/usr/bin/stat"))
                ? Path.of("/usr/bin/stat") : null;
    }
    boolean usesWindowsTimes() { return OS.startsWith("windows"); }

    Result read(Path path) {
        if (command == null || Thread.currentThread().isInterrupted()) return UNKNOWN;
        Process process = null;
        try {
            // Без оболочки. Имя файла всегда передаётся одним аргументом после --.
            process = new ProcessBuilder(command.toString(), "-c", "%b %B %W", "--", path.toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!process.waitFor(2, TimeUnit.SECONDS) || process.exitValue() != 0) return UNKNOWN;
            try (var stream = process.getInputStream()) {
                String[] values = new String(stream.readNBytes(128), StandardCharsets.US_ASCII)
                        .strip().split(" +");
                if (values.length != 3) return UNKNOWN;
                long blocks = Long.parseLong(values[0]), unit = Long.parseLong(values[1]);
                long seconds = Long.parseLong(values[2]);
                Long bytes = blocks >= 0 && unit > 0 ? Math.multiplyExact(blocks, unit) : null;
                return new Result(bytes, seconds == 0 ? null : Instant.ofEpochSecond(seconds));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return UNKNOWN;
        } catch (IOException | RuntimeException e) {
            return UNKNOWN;
        } finally {
            if (process != null) process.destroyForcibly();
        }
    }
}
