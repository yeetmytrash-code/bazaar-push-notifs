package dev.bazarnotif;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sends native Windows 10/11 toast notifications via PowerShell + the Windows
 * Runtime Library (Windows.UI.Notifications). Falls back to a VBScript balloon
 * notification on older Windows, and to a MessageBox as a last resort.
 *
 * Only Windows is supported; on other OSes this becomes a no-op log line.
 */
public final class WindowsNotifier {
    private static final ExecutorService EXEC =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "BazaarNotify-Toast");
                t.setDaemon(true);
                return t;
            });

    private static final AtomicBoolean POWER_SHELL_OK = new AtomicBoolean(true);
    private static boolean checkedOs = false;
    private static boolean onWindows = false;

    private WindowsNotifier() {}

    public static boolean isSupported() {
        if (!checkedOs) {
            checkedOs = true;
            onWindows = System.getProperty("os.name", "")
                    .toLowerCase(Locale.ROOT).contains("win");
        }
        return onWindows;
    }

    /** Fire-and-forget desktop notification. Safe to call from the client thread. */
    public static void notify(String title, String message) {
        if (!isSupported()) {
            BazaarNotificationsMod.LOGGER
                    .info("[Desktop] (not on Windows) {} — {}", title, message);
            return;
        }
        // Sanitize: strip characters that could break out of the script string.
        String safeTitle = sanitize(title);
        String safeMessage = sanitize(message);

        EXEC.submit(() -> {
            if (POWER_SHELL_OK.get() && tryPowerShellToast(safeTitle, safeMessage)) {
                return;
            }
            POWER_SHELL_OK.set(false);
            if (tryVbsFallback(safeTitle, safeMessage)) return;
            tryMessageBox(safeTitle, safeMessage);
        });
    }

    private static boolean tryPowerShellToast(String title, String message) {
        String script = """
                [Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] | Out-Null
                [Windows.Data.Xml.Dom.XmlDocument, Windows.Data.Xml.Dom, ContentType = WindowsRuntime] | Out-Null
                $template = [Windows.UI.Notifications.ToastTemplateType]::ToastText02
                $xml = [Windows.UI.Notifications.ToastNotificationManager]::GetTemplateContent($template)
                $texts = $xml.GetElementsByTagName("text")
                $texts.Item(0).AppendChild($xml.CreateTextNode("%s")) | Out-Null
                $texts.Item(1).AppendChild($xml.CreateTextNode("%s")) | Out-Null
                $toast = [Windows.UI.Notifications.ToastNotification]::new($xml)
                [Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier("BazaarOrderNotifications").Show($toast)
                """.formatted(title, message);

        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive",
                    "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
                    "-Command", script);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            int exit = p.waitFor();
            return exit == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    private static boolean tryVbsFallback(String title, String message) {
        // mshta popup works on any Windows without PowerShell toast support.
        try {
            new ProcessBuilder(
                    "mshta",
                    "javascript:var sh=new ActiveXObject('WScript.Shell');" +
                            "sh.Popup('" + message + "',0,'" + title + "',64);close();")
                    .redirectErrorStream(true)
                    .start();
            // Don't wait; mshta with Popup blocks until dismissed.
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void tryMessageBox(String title, String message) {
        try {
            new ProcessBuilder("msg", "%username%", message)
                    .redirectErrorStream(true).start();
        } catch (IOException ignored) {
        }
    }

    /** Make text safe to embed inside a PowerShell double-quoted string. */
    private static String sanitize(String s) {
        if (s == null) return "";
        return s.replace("`", "'")     // PS escape char
                .replace("$", "'")     // variable expansion
                .replace("\"", "'")    // string terminator
                .replace("'", "''")    // (harmless here, kept for the VBS path)
                .replaceAll("[\\r\\n]+", " ")
                .trim();
    }
}
