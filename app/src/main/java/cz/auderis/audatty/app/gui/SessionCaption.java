package cz.auderis.audatty.app.gui;

import java.awt.FontMetrics;

/** Keep the distinguishing end of a profile and the start of its host in the visible area. */
public record SessionCaption(String profile, String endpoint) {
    public String full() {
        return endpoint.isBlank() ? profile : profile + " · " + endpoint;
    }

    public String fit(FontMetrics metrics, int width) {
        if (endpoint.isBlank()) return shorten(profile, metrics, width);
        if (metrics.stringWidth(full()) <= width) return full();
        String host = endpoint.substring(endpoint.lastIndexOf('@') + 1);
        int room = width - metrics.stringWidth(" · ");
        int hostWidth = Math.min(metrics.stringWidth(host), Math.max(room / 2, room - metrics.stringWidth(profile)));
        if (hostWidth < metrics.stringWidth("ab…:22")) return shorten(profile, metrics, width);
        return shorten(profile, metrics, room - hostWidth) + " · " + shorten(host, metrics, hostWidth, true);
    }

    public static String destination(String text, FontMetrics metrics, int width) {
        return shorten(text, metrics, width, true);
    }

    public static String shorten(String text, FontMetrics metrics, int width) {
        return shorten(text, metrics, width, false);
    }

    private static String shorten(String text, FontMetrics metrics, int width, boolean host) {
        if (metrics.stringWidth(text) <= width) return text;
        int count = text.codePointCount(0, text.length());
        int low = 0, high = count;
        String result = "…";
        while (low + 1 < high) {
            int keep = (low + high) / 2;
            int prefix = host ? Math.max(0, keep - Math.max(6, keep / 3)) : keep < 15 ? 0 : keep / 5;
            String candidate = text.substring(0, text.offsetByCodePoints(0, prefix)) + "…"
                    + text.substring(text.offsetByCodePoints(text.length(), prefix - keep));
            if (metrics.stringWidth(candidate) <= width) {
                low = keep;
                result = candidate;
            } else high = keep;
        }
        return result;
    }
}
