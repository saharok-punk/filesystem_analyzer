package ru.bykov.filesystem;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import javax.swing.tree.TreePath;
import java.awt.Rectangle;
import java.awt.Robot;
import java.nio.file.*;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class GuiTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("file-analyzer-gui-");
        Path exhibit = Files.createDirectory(root.resolve("Учебный архив"));
        Path docs = Files.createDirectory(exhibit.resolve("Документы"));
        Files.write(docs.resolve("Задание.txt"), new byte[2048]);
        Files.write(docs.resolve("Описание.txt"), new byte[100]);
        Files.write(exhibit.resolve("Архив.bin"), new byte[8192]);
        var ref = new AtomicReference<AnalyzerFrame>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                var view = new AnalyzerFrame();
                ref.set(view);
                view.setVisible(true);
                view.path.setText(exhibit.toString());
                view.scan.doClick();
            });
            AnalyzerFrame view = ref.get();
            waitUntilIdle(view);
            SwingUtilities.invokeAndWait(() -> {
                if (!view.status.getText().startsWith("Готово.")) throw new AssertionError(view.status.getText());
                TreePath first = view.tree.getSelectionPath();
                Object folder = view.tree.getModel().getChild(first.getLastPathComponent(), 0);
                TreePath branch = first.pathByAddingChild(folder);
                view.tree.expandPath(branch);
                Object file = view.tree.getModel().getChild(folder, 0);
                view.tree.setSelectionPath(branch.pathByAddingChild(file));
                if (!view.info.getText().contains("Задание.txt") || !view.info.getText().contains(String.format("Логический объём: %,d Б", 2048)))
                    throw new AssertionError(view.info.getText());
            });
            if (args.length > 0) {
                var rect = new AtomicReference<Rectangle>();
                SwingUtilities.invokeAndWait(() -> rect.set(view.getBounds()));
                var robot = new Robot(); robot.waitForIdle();
                ImageIO.write(robot.createScreenCapture(rect.get()), "png", Path.of(args[0]).toFile());
            }
            System.out.println("OK GUI: запуск, сканирование, раскрытие каталога и выбор файла");
            SwingUtilities.invokeAndWait(() -> {
                view.path.setText(root.resolve("нет каталога").toString());
                view.scan.doClick();
            });
            waitUntilIdle(view);
            SwingUtilities.invokeAndWait(() -> {
                if (!view.status.getText().equals("Ошибка: Путь не найден"))
                    throw new AssertionError(view.status.getText());
            });
            System.out.println("OK GUI: ошибка несуществующего пути");
        } finally {
            if (ref.get() != null) SwingUtilities.invokeAndWait(ref.get()::dispose);
            try (var paths = Files.walk(root)) {
                for (Path item : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(item);
            }
        }
    }

    private static void waitUntilIdle(AnalyzerFrame frame) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < until) {
            var done = new java.util.concurrent.atomic.AtomicBoolean();
            SwingUtilities.invokeAndWait(() -> done.set(frame.scan.isEnabled()));
            if (done.get()) return;
            Thread.sleep(25);
        }
        throw new AssertionError("Приложение не закончило сканирование");
    }
}
