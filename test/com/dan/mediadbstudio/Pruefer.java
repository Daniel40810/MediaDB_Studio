package com.dan.mediadbstudio;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Zählt und protokolliert die Prüfungen eines Prüflaufs (wie in ORD_Studio).
 *
 * <p>Je Prüfung eine Zeile, am Ende „n bestanden, m fehlgeschlagen“. Läuft der
 * Prüflauf im Projektordner (wie in NetBeans), schreibt {@link #ende(String)} das
 * Protokoll nach {@code docs/pruefung/}. Die Konsole bekommt UTF-8.</p>
 */
final class Pruefer {

    /** Konsole in UTF-8, unabhängig von der Codepage. */
    static final PrintStream AUS = new PrintStream(new FileOutputStream(FileDescriptor.out), true,
            StandardCharsets.UTF_8);

    private final StringBuilder protokoll = new StringBuilder();
    private final long start = System.nanoTime();
    private int bestanden;
    private int fehlgeschlagen;
    private int hinweise;

    Pruefer(String titel) {
        zeile(titel);
        zeile("Lauf " + new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY).format(new Date())
                + " · Java " + System.getProperty("java.version")
                + " · MediaDB_Studio " + Version.STUDIO + " (Stufe " + Version.STUFE + ")");
    }

    void abschnitt(String titel) {
        zeile("");
        zeile("== " + titel);
    }

    /** Eine Prüfung; {@code detail} erscheint hinter dem Namen. */
    boolean pruefe(String name, boolean ok, String detail) {
        if (ok) {
            bestanden++;
        } else {
            fehlgeschlagen++;
        }
        zeile((ok ? "  ok      " : "  FEHLER  ") + name
                + (detail == null || detail.isEmpty() ? "" : " – " + detail));
        return ok;
    }

    /** Gleichheit mit Ausgabe von Soll und Ist bei Abweichung. */
    boolean gleich(String name, Object soll, Object ist) {
        boolean ok = soll == null ? ist == null : soll.equals(ist);
        return pruefe(name, ok, ok ? String.valueOf(ist) : "soll " + soll + ", ist " + ist);
    }

    /** Ein Fehler, der keine eigene Prüfung ist (Ausnahme mitten im Ablauf). */
    void ausnahme(String wo, Throwable t) {
        fehlgeschlagen++;
        zeile("  FEHLER  " + wo + ": " + String.valueOf(t).trim());
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(4, st.length); i++) {
            zeile("            bei " + st[i]);
        }
    }

    /** Hinweis ohne Wertung. */
    void info(String text) {
        hinweise++;
        zeile("  info    " + text);
    }

    void zeile(String s) {
        AUS.println(s);
        protokoll.append(s).append(System.lineSeparator());
    }

    /**
     * Schließt den Lauf ab und schreibt das Protokoll.
     *
     * @param datei Dateiname in {@code docs/pruefung/}
     * @return Exit-Code (0 = alles bestanden)
     */
    int ende(String datei) {
        long ms = (System.nanoTime() - start) / 1_000_000L;
        zeile("");
        zeile(bestanden + " bestanden, " + fehlgeschlagen + " fehlgeschlagen"
                + (hinweise > 0 ? ", " + hinweise + " Hinweise" : "") + " · " + ms + " ms");
        File ordner = new File("docs/pruefung");
        if (ordner.isDirectory()) {
            File aus = new File(ordner, datei);
            try {
                Files.write(aus.toPath(), protokoll.toString().getBytes(StandardCharsets.UTF_8));
                AUS.println("Protokoll: " + aus.getAbsolutePath());
            } catch (IOException x) {
                AUS.println("Protokoll nicht geschrieben: " + x);
            }
        }
        return fehlgeschlagen == 0 ? 0 : 1;
    }
}
