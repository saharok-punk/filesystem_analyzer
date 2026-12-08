package ru.bykov.filesystem;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

import static java.nio.file.FileVisitResult.CONTINUE;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static ru.bykov.filesystem.FileEntry.Kind.*;

/** Обход без FOLLOW_LINKS. Содержимое обычных файлов не читается. */
public final class FileScanner {
    private static final Comparator<FileEntry> ORDER = Comparator
            .comparing((FileEntry e) -> e.kind != DIRECTORY)
            .thenComparing(FileEntry::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(FileEntry::name);

    public FileEntry scan(Path selected, BooleanSupplier cancelled) throws IOException {
        Objects.requireNonNull(cancelled);
        Path start = selected.toAbsolutePath().normalize();
        check(cancelled);
        DiskProbe probe = new DiskProbe();
        var visitor = new SimpleFileVisitor<Path>() {
            final Deque<FileEntry> stack = new ArrayDeque<>();
            FileEntry root;

            void attach(FileEntry entry) {
                if (stack.isEmpty()) root = entry;
                else stack.peek().children.add(entry);
            }

            @Override public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attrs) {
                check(cancelled);
                FileEntry entry = describe(path, attrs, probe);
                attach(entry);
                stack.push(entry);
                return CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) {
                check(cancelled);
                attach(describe(path, attrs, probe));
                return CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path path, IOException error)
                    throws IOException {
                check(cancelled);
                if (stack.isEmpty()) throw error;
                FileEntry entry = new FileEntry(path, UNREADABLE);
                entry.incomplete = 1;
                entry.problems.add(describeError(error));
                attach(entry);
                return CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path path, IOException error) {
                check(cancelled);
                FileEntry entry = stack.pop();
                if (error != null) {
                    entry.incomplete++;
                    entry.problems.add(describeError(error));
                }
                for (FileEntry child : entry.children) {
                    check(cancelled);
                    entry.logicalBytes = Math.addExact(entry.logicalBytes, child.logicalBytes);
                    entry.allocatedBytes = Math.addExact(entry.allocatedBytes, child.allocatedBytes);
                    entry.files += child.files;
                    entry.knownAllocation += child.knownAllocation;
                    entry.incomplete += child.incomplete;
                }
                entry.children.sort(ORDER);
                return CONTINUE;
            }
        };
        Files.walkFileTree(start, visitor);
        check(cancelled);
        return Objects.requireNonNull(visitor.root);
    }

    private static FileEntry describe(Path path, BasicFileAttributes attrs, DiskProbe probe) {
        FileEntry.Kind kind = attrs.isDirectory() ? DIRECTORY : attrs.isRegularFile() ? FILE
                : attrs.isSymbolicLink() ? LINK : OTHER;
        var result = new FileEntry(path, kind);
        try {
            result.owner = Files.getOwner(path, NOFOLLOW_LINKS).getName();
        } catch (IOException | UnsupportedOperationException | SecurityException ignored) {
            // Отсутствие владельца не отменяет информацию о типе и размере.
        }
        DiskProbe.Result extra = probe.read(path);
        result.created = probe.usesWindowsTimes() ? attrs.creationTime().toInstant() : extra.created();
        if (kind == FILE) {
            result.files = 1;
            result.logicalBytes = attrs.size();
            if (extra.allocatedBytes() != null) {
                result.allocatedBytes = extra.allocatedBytes();
                result.knownAllocation = 1;
            }
        }
        return result;
    }

    private static void check(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new CancellationException();
    }

    static String describeError(Throwable error) {
        if (error instanceof NoSuchFileException) return "Путь не найден";
        if (error instanceof AccessDeniedException || error instanceof SecurityException)
            return "Доступ запрещён";
        if (error instanceof InvalidPathException) return "Недопустимый путь";
        if (error instanceof ArithmeticException) return "Размер превышает диапазон long";
        return error.getClass().getSimpleName() + ": " + error.getMessage();
    }
}
