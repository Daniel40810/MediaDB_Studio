package com.dan.mediadbstudio.verbindung;

import com.dan.mediadbstudio.ablage.Ablage;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;

/**
 * Die Verbindungsprofile in {@code ~/.mediadbstudio/verbindungen.properties}, ohne
 * Passwörter (nach {@code ProfileStore} aus Oracle_Developer).
 *
 * <p>Gibt es noch kein Profil, legt {@link #ersterStart()} eines an: aus der
 * Verbindung der Prüfklassen ({@code pruefung.properties}, seit A0), sonst den
 * Vorschlag MEDIADB an {@code localhost:1521/PDBORCL}.</p>
 */
public final class ProfilAblage {

    private static final String KENNUNGEN = "profile";

    private final File datei;
    private final List<Profil> profile = new ArrayList<>();

    public ProfilAblage() {
        this(Ablage.datei("verbindungen.properties"));
    }

    public ProfilAblage(File datei) {
        this.datei = datei;
        laden();
    }

    /**
     * Legt beim ersten Start ein Profil an, wenn es noch keines gibt.
     *
     * @return das neue Profil oder {@code null}, wenn schon Profile da waren
     */
    public synchronized Profil ersterStart() throws IOException {
        if (!profile.isEmpty()) {
            return null;
        }
        Profil p = Profil.vorschlag();
        File pruefung = new File(datei.getParentFile(), "pruefung.properties");
        if (pruefung.isFile()) {
            Properties pr = new Properties();
            try (InputStream in = new FileInputStream(pruefung)) {
                pr.load(in);
            }
            p.ausUrl(pr.getProperty("url"));
            String b = pr.getProperty("benutzer");
            if (b != null && !b.trim().isEmpty()) {
                p.benutzer(b.trim());
            }
        }
        speichern(p);
        return p.kopie();
    }

    /** Alle Profile, nach Namen sortiert (Kopien). */
    public synchronized List<Profil> liste() {
        List<Profil> l = new ArrayList<>();
        for (Profil p : profile) {
            l.add(p.kopie());
        }
        l.sort(Comparator.comparing(p -> p.name().toLowerCase(java.util.Locale.ROOT)));
        return l;
    }

    public synchronized Profil finde(String kennung) {
        for (Profil p : profile) {
            if (p.kennung().equals(kennung)) {
                return p.kopie();
            }
        }
        return null;
    }

    public synchronized boolean nameVergeben(String name, String ausser) {
        for (Profil p : profile) {
            if (p.name().equalsIgnoreCase(name) && !p.kennung().equals(ausser)) {
                return true;
            }
        }
        return false;
    }

    /** Legt ein Profil an oder ersetzt das mit derselben Kennung. */
    public synchronized void speichern(Profil profil) throws IOException {
        String problem = profil.pruefen();
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        if (nameVergeben(profil.name(), profil.kennung())) {
            throw new IllegalArgumentException("Name schon vergeben: " + profil.name());
        }
        int i = stelle(profil.kennung());
        if (i >= 0) {
            profile.set(i, profil.kopie());
        } else {
            profile.add(profil.kopie());
        }
        schreiben();
    }

    public synchronized boolean loeschen(String kennung) throws IOException {
        int i = stelle(kennung);
        if (i < 0) {
            return false;
        }
        profile.remove(i);
        schreiben();
        return true;
    }

    public File datei() {
        return datei;
    }

    private int stelle(String kennung) {
        for (int i = 0; i < profile.size(); i++) {
            if (profile.get(i).kennung().equals(kennung)) {
                return i;
            }
        }
        return -1;
    }

    private void laden() {
        profile.clear();
        if (!datei.isFile()) {
            return;
        }
        Properties p = new Properties();
        try (InputStream in = new FileInputStream(datei)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException x) {
            return;
        }
        for (String k : p.getProperty(KENNUNGEN, "").split(",")) {
            k = k.trim();
            if (k.isEmpty()) {
                continue;
            }
            Profil c = new Profil(k);
            c.name(p.getProperty(k + ".name", ""));
            c.host(p.getProperty(k + ".host", "localhost"));
            c.port(ganz(p.getProperty(k + ".port"), 1521));
            c.dienst(p.getProperty(k + ".dienst", ""));
            c.sid(Boolean.parseBoolean(p.getProperty(k + ".sid", "false")));
            c.benutzer(p.getProperty(k + ".benutzer", ""));
            c.farbe(p.getProperty(k + ".farbe", Profil.FARBEN[0]));
            c.passwortMerken(Boolean.parseBoolean(p.getProperty(k + ".passwortMerken", "false")));
            profile.add(c);
        }
    }

    private void schreiben() throws IOException {
        Properties p = new Properties();
        StringBuilder k = new StringBuilder();
        for (Profil c : profile) {
            String id = c.kennung();
            k.append(k.length() == 0 ? "" : ",").append(id);
            p.setProperty(id + ".name", c.name());
            p.setProperty(id + ".host", c.host());
            p.setProperty(id + ".port", Integer.toString(c.port()));
            p.setProperty(id + ".dienst", c.dienst());
            p.setProperty(id + ".sid", Boolean.toString(c.sid()));
            p.setProperty(id + ".benutzer", c.benutzer());
            p.setProperty(id + ".farbe", c.farbe());
            p.setProperty(id + ".passwortMerken", Boolean.toString(c.passwortMerken()));
        }
        p.setProperty(KENNUNGEN, k.toString());
        File tmp = new File(datei.getParentFile(), datei.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            p.store(out, "MediaDB_Studio Verbindungsprofile (ohne Passwoerter)");
        }
        if (datei.exists() && !datei.delete()) {
            throw new IOException("Profildatei nicht ersetzbar: " + datei);
        }
        if (!tmp.renameTo(datei)) {
            throw new IOException("Profildatei nicht speicherbar: " + datei);
        }
    }

    private static int ganz(String s, int vorgabe) {
        try {
            return Integer.parseInt(s.trim());
        } catch (RuntimeException x) {
            return vorgabe;
        }
    }
}
