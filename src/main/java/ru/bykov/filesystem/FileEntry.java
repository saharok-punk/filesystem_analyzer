package ru.bykov.filesystem;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Модель одной позиции дерева. Изменяется сканером до передачи в интерфейс. */
public final class FileEntry {
    public enum Kind { DIRECTORY, FILE, LINK, OTHER, UNREADABLE }

    final Path path;
    final Kind kind;
    final List<FileEntry> children = new ArrayList<>();
    final List<String> problems = new ArrayList<>();
    Instant created;
    String owner;
    long logicalBytes;
    long allocatedBytes;
    long files;
    long knownAllocation;
    long incomplete;
    FileEntry(Path path, Kind kind) {
        this.path = path;
        this.kind = kind;
    }

    public String name() {
        return path.getFileName() == null ? path.toString() : path.getFileName().toString();
    }

    @Override public String toString() { return name(); }
}
