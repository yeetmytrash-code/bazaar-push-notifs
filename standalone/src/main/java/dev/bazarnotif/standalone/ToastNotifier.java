package dev.bazarnotif.standalone;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Native Windows 10/11 toast notifications via PowerShell + WinRT, with an
 * mshta popup fallback. Self-contained copy of the mod's notifier so the
 * standalone jar has zero Minecraft dependencies.
 */
public final class ToastNotifier {

    private static final AtomicBoolean POWER_SHELL_OK = new AtomicBoolean(true);
    private static boolean checkedOs;
    private static boolean onWindows;

    private ToastNotifier() {}

    public static boolean isSupported() {
        if (!checkedOs) {
            checkedOs = true;
            onWindows = System.getProperty("os.name", "")
                    .toLowerCase(Locale.ROOT).contains("win");
        }
        return onWindows;
    }

    public static void notify(String title, String message) {
        String safeTitle = sanitize(title);
        String safeMessage = sanitize(message);
        if (!isSupported()) {
            System.out.println("[notify] " + safeTitle + " — " + safeMessage);
            return;
        }
        if (POWER_SHELL_OK.get() && tryPowerShellToast(safeTitle, safeMessage)) return;
        POWER_SHELL_OK.set(false);
        tryVbsFallback(safeTitle, safeMessage);
    }

    private static boolean tryPowerShellToast(String title, String message) {
        String script = """
                [Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] | Out-Null
                [Windows.Data.Xml.Dom.XmlDocument, Windows.Data.Xml.Dom, ContentType = WindowsRuntime] | Out-Null
                $xml = [Windows.UI.Notifications.ToastNotificationManager]::GetTemplateContent([Windows.UI.Notifications.ToastTemplateType]::ToastText02)
                $texts = $xml.GetElementsByTagName("text")
                $texts.Item(0).AppendChild($xml.CreateTextNode("%s")) | Out-Null
                $texts.Item(1).AppendChild($xml.CreateTextNode("%s")) | Out-Null
                $toast = [Windows.UI.Notifications.ToastNotification]::new($xml)
                [Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier("BazaarOrderWatcher").Show($toast)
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
        try {
            new ProcessBuilder(
                    "mshta",
                    "javascript:var sh=new ActiveXObject('WScript.Shell');"
                            + "sh.Popup('" + jsEscape(message) + "',5,'" + jsEscape(title) + "',64);close();")
                    .redirectErrorStream(true)
                    .start();
            return true;
        } catch (IOException e) {
            System.out.println("[notify] " + title + " — " + message);
            return false;
        }
    }

    private static String jsEscape(String s) {
        return s.replace("\\", "\\\\").replace("'", "\u2019").replaceAll("[\\r\\n]+", " ");
    }

    private static String sanitize(String s) {
        if (s == null) return "";
        return s.replace("`", "'")
                .replace("$", "'")
                .replace("\"", "'")
                .replaceAll("[\\r\\n]+", " ")
                .trim();
    }
}
