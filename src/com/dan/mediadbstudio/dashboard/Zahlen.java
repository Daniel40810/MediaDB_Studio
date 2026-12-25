package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.start.Umgebungscheck;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Wie das Dashboard Zahlen schreibt – in den Ansichten und im Bericht gleich. */
final class Zahlen {

    static final DateTimeFormatter ZEIT = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm");
    static final DateTimeFormatter TAG = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    static final DateTimeFormatter UHR = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Zahlen() {
    }

    static String zahl(long n) {
        return String.format(Locale.GERMANY, "%,d", n);
    }

    /** „1 Medium“, „40 Medien“. */
    static String mit(long n, String eins, String viele) {
        return zahl(n) + " " + (n == 1 ? eins : viele);
    }

    static String groesse(long bytes) {
        return Umgebungscheck.groesse(bytes);
    }

    static String prozent(long teil, long alle) {
        return alle == 0 ? "–" : String.format(Locale.GERMANY, "%.0f %%", 100.0 * teil / alle);
    }

    static String anteil(long teil, long alle) {
        return alle == 0 || teil == 0 ? null : String.format(Locale.GERMANY, "%.1f %%", 100.0 * teil / alle);
    }

    /** „17 ms“, „8,5 s“, „3:12 min“. */
    static String dauer(Long ms) {
        if (ms == null) {
            return "–";
        }
        if (ms < 1000) {
            return ms + " ms";
        }
        if (ms < 100_000) {
            return String.format(Locale.GERMANY, "%.1f s", ms / 1000.0);
        }
        return String.format(Locale.GERMANY, "%d:%02d min", ms / 60_000, ms / 1000 % 60);
    }

    /** Laufzeit von Filmen und Tönen: „45:29“, „3:07:12“. */
    static String laufzeit(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d",
                s / 60, s % 60);
    }

    static String zeit(LocalDateTime t) {
        return t == null ? "–" : t.format(ZEIT);
    }
}
