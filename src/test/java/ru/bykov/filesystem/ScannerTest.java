package ru.bykov.filesystem;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.CancellationException;

public final class ScannerTest {
    private static int passed, skipped;

    public static void main(String[] args) throws Exception {
        Path tmp = Files.createTempDirectory("file-analyzer-test-");
        var scanner = new FileScanner();
        try {
            Path root = Files.createDirectory(tmp.resolve("Каталог"));
            Path inner = Files.createDirectory(root.resolve("Вложенный"));
            Path empty = Files.createDirectory(root.resolve("Пустой"));
            Path first = Files.write(root.resolve("Русское имя.txt"), new byte[123]);
            Path second = Files.write(inner.resolve("data.bin"), new byte[57]);
            FileEntry result = scanner.scan(root, () -> false);
            expect(result.files == 2 && result.logicalBytes == 180, "Сумма вложенных файлов");
            expect(result.children.get(0).kind == FileEntry.Kind.DIRECTORY
                            && result.children.get(2).name().equals(first.getFileName().toString()),
                    "Каталоги перед файлами и имя Unicode");
            FileEntry leaf = scanner.scan(first, () -> false);
            expect(leaf.kind == FileEntry.Kind.FILE && leaf.logicalBytes == 123 && leaf.children.isEmpty(),
                    "Начальный путь к отдельному файлу");
            FileEntry zero = scanner.scan(empty, () -> false);
            expect(zero.logicalBytes == 0 && zero.files == 0 && zero.incomplete == 0, "Пустой каталог");
            expect(leaf.owner == null || !leaf.owner.isBlank(), "Владелец отдельно от создателя");
            expect(AnalyzerFrame.details(leaf).contains("Создатель: нет данных"),
                    "Создатель не подменяется владельцем");
            try {
                scanner.scan(tmp.resolve("отсутствует"), () -> false);
                throw new AssertionError("Ожидался NoSuchFileException");
            } catch (NoSuchFileException expected) { pass("Несуществующий путь"); }
            try {
                var count = new java.util.concurrent.atomic.AtomicInteger();
                scanner.scan(root, () -> count.incrementAndGet() > 2);
                throw new AssertionError("Ожидалась отмена");
            } catch (CancellationException expected) { pass("Отмена во время обхода"); }

            Path link = inner.resolve("назад");
            try {
                Files.createSymbolicLink(link, root);
                FileEntry withLink = scanner.scan(root, () -> false);
                FileEntry linkEntry = withLink.children.stream().filter(x -> x.path.equals(inner))
                        .findFirst().orElseThrow().children.stream().filter(x -> x.path.equals(link))
                        .findFirst().orElseThrow();
                expect(linkEntry.kind == FileEntry.Kind.LINK && withLink.logicalBytes == 180,
                        "Ссылка на предка не обходится, итог не меняется");
            } catch (UnsupportedOperationException | IOException | SecurityException ex) {
                skip("Создание символической ссылки недоступно");
            }
            Path blocked = Files.createDirectory(root.resolve("Закрытый"));
            Files.write(blocked.resolve("data.txt"), new byte[12]);
            try {
                Files.setPosixFilePermissions(blocked, PosixFilePermissions.fromString("---------"));
                if (Files.isReadable(blocked)) skip("Среда не ограничивает доступ к каталогу");
                else {
                    FileEntry partial = scanner.scan(root, () -> false);
                    expect(partial.logicalBytes == 180 && partial.incomplete >= 1
                                    && partial.children.stream().anyMatch(x -> x.kind == FileEntry.Kind.UNREADABLE),
                            "Недоступный каталог: продолжение и отметка неполного итога");
                }
            } catch (UnsupportedOperationException ex) {
                skip("Управление правами POSIX недоступно");
            } finally {
                try { Files.setPosixFilePermissions(blocked, PosixFilePermissions.fromString("rwx------")); }
                catch (UnsupportedOperationException ignored) { }
            }
            if (System.getProperty("os.name").toLowerCase(Locale.ROOT).equals("linux")
                    && Files.isExecutable(Path.of("/usr/bin/stat"))) {
                Path sparse = root.resolve("-разреженный файл.bin");
                try (var file = new RandomAccessFile(sparse.toFile(), "rw")) {
                    file.setLength(1_048_576);
                }
                FileEntry entry = scanner.scan(sparse, () -> false);
                var proc = new ProcessBuilder("/usr/bin/stat", "-c", "%b %B %W", "--", sparse.toString()).start();
                String[] attr = new String(proc.getInputStream().readAllBytes()).strip().split(" +");
                long disk = Long.parseLong(attr[0]) * Long.parseLong(attr[1]);
                expect(proc.waitFor() == 0 && entry.logicalBytes == 1_048_576
                                && entry.knownAllocation == 1 && entry.allocatedBytes == disk,
                        "Разреженный файл: логическая длина и сверка блоков с GNU stat");
                long creation = Long.parseLong(attr[2]);
                expect(creation == 0 ? entry.created == null : entry.created.getEpochSecond() == creation,
                        "Дата создания или отсутствие данных по GNU stat");
            } else skip("Сверка с GNU stat доступна только в Linux");
            expect(Files.size(second) == 57, "Анализ не изменяет файл");
            System.out.printf("Проверки ядра: %d прошло, %d пропущено%n", passed, skipped);
        } finally {
            try (var paths = Files.walk(tmp)) {
                for (Path child : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(child);
            }
        }
    }

    private static void expect(boolean ok, String title) {
        if (!ok) throw new AssertionError(title);
        pass(title);
    }
    private static void pass(String title) { passed++; System.out.println("OK: " + title); }
    private static void skip(String title) { skipped++; System.out.println("SKIP: " + title); }
}
