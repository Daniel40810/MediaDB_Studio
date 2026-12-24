package com.dan.mediadbstudio.ablage;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Properties;

/**
 * Einstellungen des Studios in {@code einstellungen.properties}: Fenster, Dock,
 * Thema, offene Module. Defekte Einstellungen verhindern den Start nicht.
 */
public final class Einstellungen {

    private final File datei;
    private final Properties werte = new Properties();

    public Einstellungen() {
        this(Ablage.datei("einstellungen.properties"));
    }

    public Einstellungen(File datei) {
        this.datei = datei;
        laden();
    }

    private void laden() {
        if (!datei.isFile()) {
            return;
        }
        try (InputStream in = new FileInputStream(datei)) {
            werte.load(in);
        } catch (IOException | IllegalArgumentException x) {
            werte.clear();
        }
    }

    /** Schreibt über eine Zwischendatei, damit ein Abbruch keine halbe Datei hinterlässt. */
    public synchronized void speichern() throws IOException {
        File tmp = new File(datei.getParentFile(), datei.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            werte.store(out, "MediaDB_Studio Einstellungen");
        }
        if (datei.exists() && !datei.delete()) {
            throw new IOException("Alte Einstellungen nicht ersetzbar: " + datei);
        }
        if (!tmp.renameTo(datei)) {
            throw new IOException("Einstellungen nicht speicherbar: " + datei);
        }
    }

    public synchronized String text(String schluessel, String vorgabe) {
        return werte.getProperty(schluessel, vorgabe);
    }

    /** Setzt einen Wert; {@code null} entfernt ihn. */
    public synchronized void setze(String schluessel, String wert) {
        if (wert == null) {
            werte.remove(schluessel);
        } else {
            werte.setProperty(schluessel, wert);
        }
    }

    public synchronized int ganz(String schluessel, int vorgabe) {
        try {
            return Integer.parseInt(werte.getProperty(schluessel, "").trim());
        } catch (NumberFormatException x) {
            return vorgabe;
        }
    }

    public synchronized void setzeGanz(String schluessel, int wert) {
        werte.setProperty(schluessel, Integer.toString(wert));
    }

    public synchronized double zahl(String schluessel, double vorgabe) {
        try {
            return Double.parseDouble(werte.getProperty(schluessel, "").trim());
        } catch (NumberFormatException x) {
            return vorgabe;
        }
    }

    public synchronized void setzeZahl(String schluessel, double wert) {
        werte.setProperty(schluessel, Double.toString(wert));
    }

    public synchronized boolean wahr(String schluessel, boolean vorgabe) {
        String w = werte.getProperty(schluessel);
        return w == null ? vorgabe : Boolean.parseBoolean(w.trim());
    }

    public synchronized void setzeWahr(String schluessel, boolean wert) {
        werte.setProperty(schluessel, Boolean.toString(wert));
    }

    public File datei() {
        return datei;
    }
}
