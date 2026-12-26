package com.openggf;

import java.awt.AWTError;
import java.awt.Desktop;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.io.Console;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URI;
import javax.swing.JOptionPane;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;

/** Compiled for Java 8 so an old VM can explain why it cannot load Engine. */
public final class JarLauncher {
    private static final int REQUIRED_JAVA = 25;
    private static final String DOWNLOAD = "https://adoptium.net/temurin/releases/?version=" + REQUIRED_JAVA;

    private JarLauncher() { }

    public static void main(String[] args) {
        // Java 8 reports "1.8". From Java 9 onwards this is just the feature number.
        String version = System.getProperty("java.specification.version");
        int current = Integer.parseInt(version.startsWith("1.") ? version.substring(2) : version);
        if (current >= REQUIRED_JAVA) {
            Engine.main(args);
            return;
        }

        String message = "OpenGGF needs Java " + REQUIRED_JAVA + " or later.\n"
                + "This JAR opened with Java " + current + ".\n\n"
                + "Install Java " + REQUIRED_JAVA + " and open the JAR again.";
        System.err.println(message + "\n" + DOWNLOAD);
        if (!hasTerminal()) {
            try {
                UpgradeDialog.show(message);
            } catch (LinkageError ignored) {
                // Some runtimes omit java.desktop entirely. Keep the message on stderr.
            }
        }
        System.exit(1);
    }

    private static boolean hasTerminal() {
        Console console = System.console();
        if (console == null) {
            return false;
        }
        // JDK 22-24 can supply a console even without a terminal. Java 8 lacks isTerminal().
        try {
            return (boolean) Console.class.getMethod("isTerminal").invoke(console);
        } catch (ReflectiveOperationException ignored) {
            return true;
        }
    }

    // Keep desktop classes out of the launcher's verification and the normal startup path.
    private static final class UpgradeDialog {
        static void show(String message) {
            try {
                if (!GraphicsEnvironment.isHeadless()) {
                    EventQueue.invokeAndWait(() -> prompt(message));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (AWTError | InvocationTargetException | RuntimeException ignored) {
                // The display or toolkit is unavailable. We already printed the instructions.
            }
        }

        private static void prompt(String message) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException | UnsupportedLookAndFeelException ignored) {
                // Keep Swing's default theme if the system theme is unavailable.
            }
            String[] options = {"Get Java " + REQUIRED_JAVA, "Close"};
            int choice = JOptionPane.showOptionDialog(null,
                    message + "\nAlready installed it? Use \"Open with\" to choose Java " + REQUIRED_JAVA + ".",
                    "OpenGGF", JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null, options, options[1]);
            if (choice == 0) {
                try {
                    Desktop.getDesktop().browse(URI.create(DOWNLOAD));
                } catch (IOException | UnsupportedOperationException | SecurityException e) {
                    JTextField link = new JTextField(DOWNLOAD);
                    link.setEditable(false);
                    JOptionPane.showMessageDialog(null, new Object[]{"Copy this link into your browser.", link},
                            options[0], JOptionPane.INFORMATION_MESSAGE);
                }
            }
        }
    }
}
