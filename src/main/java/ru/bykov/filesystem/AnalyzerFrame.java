package ru.bykov.filesystem;

import javax.swing.*;
import javax.swing.event.TreeModelListener;
import javax.swing.tree.TreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

public final class AnalyzerFrame extends JFrame {
    private static final DateTimeFormatter DATE = DateTimeFormatter
            .ofPattern("dd.MM.yyyy HH:mm:ss z").withZone(ZoneId.systemDefault());
    final JTextField path = new JTextField();
    final JButton scan = new JButton("Анализировать");
    final JButton cancel = new JButton("Отменить");
    final JTree tree = new JTree((TreeModel) null);
    final JTextArea info = new JTextArea();
    final JLabel status = new JLabel("Выберите каталог или укажите путь вручную.");
    private SwingWorker<FileEntry, Void> worker;

    public AnalyzerFrame() {
        super("Анализ файловой системы");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(690, 440));
        setSize(1100, 620);
        setLocationRelativeTo(null);
        var outer = new JPanel(new BorderLayout(0, 10));
        outer.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        setContentPane(outer);

        var controls = new JPanel(new BorderLayout(8, 0));
        var label = new JLabel("Путь:");
        label.setLabelFor(path);
        var buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 0));
        var choose = new JButton("Обзор…");
        buttons.add(choose);
        buttons.add(scan);
        buttons.add(cancel);
        controls.add(label, BorderLayout.WEST);
        controls.add(path, BorderLayout.CENTER);
        controls.add(buttons, BorderLayout.EAST);
        outer.add(controls, BorderLayout.NORTH);

        tree.setRootVisible(true);
        tree.setShowsRootHandles(true);
        tree.setLargeModel(true);
        tree.setRowHeight(23);
        info.setEditable(false);
        info.setWrapStyleWord(true);
        info.setLineWrap(true);
        info.setFont(new Font(Font.DIALOG, Font.PLAIN, 15));
        info.setMargin(new Insets(10, 10, 10, 10));
        var left = new JScrollPane(tree);
        left.setBorder(BorderFactory.createTitledBorder("Файлы и каталоги"));
        var right = new JScrollPane(info);
        right.setBorder(BorderFactory.createTitledBorder("Сведения об объекте"));
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.35);
        split.setDividerLocation(360);
        outer.add(split, BorderLayout.CENTER);
        outer.add(status, BorderLayout.SOUTH);

        cancel.setEnabled(false);
        scan.addActionListener(e -> start());
        path.addActionListener(e -> start());
        cancel.addActionListener(e -> { if (worker != null) worker.cancel(true); });
        choose.addActionListener(e -> {
            var picker = new JFileChooser();
            picker.setDialogTitle("Выберите каталог или файл");
            picker.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
            if (picker.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                File selected = picker.getSelectedFile();
                path.setText(selected.getAbsolutePath());
                start();
            }
        });
        tree.addTreeSelectionListener(e -> {
            Object selected = tree.getLastSelectedPathComponent();
            if (selected instanceof FileEntry entry) {
                info.setText(details(entry));
                info.setCaretPosition(0);
            } else info.setText("");
        });
    }

    void start() {
        if (worker != null) return;
        String input = path.getText();
        if (input.isBlank()) {
            status.setText("Ошибка: укажите путь.");
            return;
        }
        final Path selected;
        try {
            selected = Path.of(input);
        } catch (IllegalArgumentException ex) {
            status.setText("Ошибка: " + FileScanner.describeError(ex));
            return;
        }
        tree.setModel(null);
        info.setText("");
        scan.setEnabled(false);
        cancel.setEnabled(true);
        status.setText("Анализ пути…");
        worker = new SwingWorker<>() {
            @Override protected FileEntry doInBackground() throws Exception {
                return new FileScanner().scan(selected, this::isCancelled);
            }

            @Override protected void done() {
                try {
                    FileEntry root = get();
                    tree.setModel(new EntryTreeModel(root));
                    var first = new TreePath(root);
                    tree.expandPath(first);
                    tree.setSelectionPath(first);
                    status.setText("Готово. Обычных файлов: " + root.files
                            + "; недоступных или неполных узлов: " + root.incomplete + ".");
                } catch (CancellationException ex) {
                    status.setText("Анализ отменён.");
                } catch (ExecutionException ex) {
                    status.setText("Ошибка: " + FileScanner.describeError(ex.getCause()));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    status.setText("Анализ прерван.");
                } finally {
                    worker = null;
                    scan.setEnabled(true);
                    cancel.setEnabled(false);
                }
            }
        };
        worker.execute();
    }

    static String details(FileEntry e) {
        String type = switch (e.kind) {
            case DIRECTORY -> "Каталог";
            case FILE -> "Файл";
            case LINK -> "Символическая ссылка (цель не обходится)";
            case OTHER -> "Специальный объект";
            case UNREADABLE -> "Недоступный объект";
        };
        StringBuilder text = new StringBuilder()
                .append("Имя: ").append(e.name())
                .append("\nПуть: ").append(e.path)
                .append("\nТип: ").append(type)
                .append("\nДата создания: ").append(e.created == null ? "нет данных" : DATE.format(e.created))
                .append("\nСоздатель: нет данных (доступные атрибуты не устанавливают автора)")
                .append("\nТекущий владелец: ").append(e.owner == null ? "нет данных" : e.owner);
        if (e.kind == FileEntry.Kind.FILE || e.kind == FileEntry.Kind.DIRECTORY) {
            String suffix = e.incomplete == 0 ? "" : " (неполный итог)";
            text.append("\n\nЛогический объём: ").append(bytes(e.logicalBytes)).append(suffix);
            text.append("\nНа диске (блоки): ");
            if (e.files == 0 && e.incomplete == 0) text.append("0 Б (нет обычных файлов)");
            else if (e.knownAllocation == 0) text.append("нет данных");
            else {
                text.append(bytes(e.allocatedBytes));
                if (e.incomplete > 0 || e.knownAllocation < e.files) {
                    text.append(" (известно для ").append(e.knownAllocation)
                        .append(" из ").append(e.files).append(" прочитанных файлов)");
                }
            }
            if (e.kind == FileEntry.Kind.DIRECTORY) text.append("\nОбычных файлов: ").append(e.files);
        }
        if (e.incomplete > 0) text.append("\nНедоступных или неполных узлов: ").append(e.incomplete);
        for (String message : e.problems) text.append("\nДиагностика: ").append(message);
        return text.toString();
    }

    private static String bytes(long value) { return String.format("%,d Б", value); }

    private record EntryTreeModel(FileEntry root) implements TreeModel {
        @Override public Object getRoot() { return root; }
        @Override public Object getChild(Object p, int i) { return ((FileEntry) p).children.get(i); }
        @Override public int getChildCount(Object p) { return ((FileEntry) p).children.size(); }
        @Override public boolean isLeaf(Object p) { return getChildCount(p) == 0; }
        @Override public void valueForPathChanged(TreePath p, Object value) { }
        @Override public int getIndexOfChild(Object p, Object child) {
            return ((FileEntry) p).children.indexOf(child);
        }
        @Override public void addTreeModelListener(TreeModelListener listener) { }
        @Override public void removeTreeModelListener(TreeModelListener listener) { }
    }
}
