package ru.bykov.filesystem;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;

public final class Main {
    private Main() { }

    public static void main(String[] args) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("Для запуска необходим графический сеанс.");
            return;
        }
        SwingUtilities.invokeLater(() -> {
            var frame = new AnalyzerFrame();
            frame.setVisible(true);
            if (args.length > 0) {
                frame.path.setText(args[0]);
                frame.start();
            }
        });
    }
}
