package com.dan.mediadbstudio.start;

import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.oberflaeche.Ampel;
import com.dan.mediadbstudio.oberflaeche.Ampelliste.Punkt;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Der Umgebungscheck der Startübersicht (Entscheidung 8 zu Stufe B): passt das
 * Schema MEDIADB zu diesem Studio, sind die Quellen erreichbar, ist da, was die
 * späteren Stufen brauchen (VLC, Oracle Text, ORDX)? Reine Bewertung, ohne
 * Oberfläche.
 */
public final class Umgebungscheck {

    /** Was ohne Datenbank feststeht. */
    public record Lokal(int javaFeature, String javaText, File vlc) {
    }

    /** Ab dieser Belegung des Kontingents gibt es eine Warnung. */
    public static final double KONTINGENT_WARNUNG = 0.9;

    /** Der Benutzer, als der das Studio arbeitet (Entscheidung 4 zu Stufe B). */
    public static final String BENUTZER = "MEDIADB";

    private Umgebungscheck() {
    }

    /** Sammelt die lokalen Angaben (Java, VLC). */
    public static Lokal lokal() {
        return new Lokal(Runtime.version().feature(),
                System.getProperty("java.version") + " (" + System.getProperty("java.vendor", "?") + ")", vlc());
    }

    /**
     * Sucht den Ordner von VLC: {@code -Dmediadbstudio.vlc=…}, sonst die üblichen Orte unter Windows.
     * Gebraucht wird er für die Wiedergabe von Film und Ton im Betrachter (seit D2).
     */
    static File vlc() {
        List<File> orte = new ArrayList<>();
        String eigen = System.getProperty("mediadbstudio.vlc");
        if (eigen != null && !eigen.isBlank()) {
            orte.add(new File(eigen));
        }
        for (String v : new String[] {"ProgramFiles", "ProgramW6432", "ProgramFiles(x86)"}) {
            String p = System.getenv(v);
            if (p != null && !p.isBlank()) {
                orte.add(new File(p, "VideoLAN\\VLC"));
            }
        }
        for (File o : orte) {
            if (new File(o, "libvlc.dll").isFile()) {
                return o;
            }
        }
        return null;
    }

    /**
     * Bewertet die Umgebung.
     *
     * @param u die gelesene Übersicht oder {@code null}, wenn keine Sitzung offen ist
     */
    public static List<Punkt> pruefen(Lokal l, Uebersicht u) {
        List<Punkt> p = new ArrayList<>();
        // ------------------------------------------------------------ lokal
        p.add(new Punkt("Java", l.javaFeature() >= 21 ? Ampel.OK : Ampel.FEHLER,
                l.javaText() + (l.javaFeature() >= 21 ? "" : " – das Studio braucht Java 21")));
        p.add(new Punkt("VLC", l.vlc() == null ? Ampel.WARNUNG : Ampel.OK, l.vlc() == null
                ? "nicht gefunden – Film und Ton spielt der Betrachter über VLC 64 Bit ab; ohne gehen sie nur extern"
                : l.vlc().getAbsolutePath()));

        // ------------------------------------------------------------ Datenbank
        if (u == null) {
            p.add(new Punkt("Datenbank", Ampel.OFFEN, "nicht verbunden – Verbinden … (Strg+Umschalt+C)"));
            return p;
        }
        boolean eigner = BENUTZER.equalsIgnoreCase(u.benutzer);
        p.add(new Punkt("Sitzung", eigner && !u.dba ? Ampel.OK : Ampel.WARNUNG, u.benutzer + "@" + u.container
                + (eigner ? "" : " – das Studio arbeitet als " + BENUTZER)
                + (u.dba ? " · mit DBA-Rolle" : "")));
        p.add(schema(u));
        if (u.quellen.isEmpty()) {
            p.add(new Punkt("Quellen", Ampel.FEHLER, "keine gelesen" + problem(u, "Quellen")));
        }
        for (Uebersicht.Quelle q : u.quellen) {
            p.add(new Punkt("Quelle " + q.name(), q.ok() ? Ampel.OK : Ampel.FEHLER,
                    ("SCHREIBEN".equals(q.art()) ? "lesen und schreiben" : "nur lesen")
                            + (q.ok() ? "" : " · " + q.zustand() + (q.hinweis() == null ? "" : ": " + q.hinweis()))
                            + (q.pfad() == null ? "" : " · " + q.pfad())));
        }
        p.add(lauf(u));
        p.add(new Punkt("Oracle Text", u.ctxapp ? Ampel.OK : Ampel.WARNUNG, u.ctxapp
                ? "Rolle CTXAPP vorhanden – Volltextsuche ab Stufe E"
                : "Rolle CTXAPP fehlt – die Volltextsuche (Stufe E) braucht sie" + problem(u, "Oracle Text")));
        p.add(new Punkt("ORDX", u.ordxVersion == null ? Ampel.INFO : Ampel.OK, u.ordxVersion == null
                ? "nicht erreichbar – Eigenschaften aus ORDX (Stufe E) sind wahlweise"
                : "Version " + u.ordxVersion + " – Eigenschaften der Medien ab Stufe E"));
        p.add(platz(u));
        return p;
    }

    private static Punkt schema(Uebersicht u) {
        if (!u.schemaDa()) {
            return new Punkt("Schema MEDIADB", Ampel.FEHLER, "MDB_INFO nicht erreichbar – als SYSTEM @db/install.sql"
                    + " ausführen" + problem(u, "Schema"));
        }
        String text = "Version " + u.schemaVersion + ", Stufe " + u.schemaStufe + ", Stand " + u.schemaStand;
        if (!u.schemaPasst()) {
            return new Punkt("Schema MEDIADB", Ampel.FEHLER, text + " · dieses Studio erwartet "
                    + Version.SCHEMA_ERWARTET + " – die Skripte unter db/ einspielen");
        }
        if (!u.standPasst()) {
            return new Punkt("Schema MEDIADB", Ampel.WARNUNG, text + " · die Skripte unter db/ haben den Stand "
                    + Version.SCHEMA_STAND);
        }
        return new Punkt("Schema MEDIADB", Ampel.OK, text + " wie erwartet");
    }

    private static Punkt lauf(Uebersicht u) {
        Uebersicht.Ladelauf r = u.lauf;
        if (r == null) {
            return new Punkt("Letzter Ladelauf", Ampel.INFO, "noch keiner" + problem(u, "Ladelauf"));
        }
        Ampel a = !"FERTIG".equals(r.zustand()) ? Ampel.WARNUNG : r.fehler() > 0 ? Ampel.WARNUNG : Ampel.OK;
        return new Punkt("Letzter Ladelauf", a, "Lauf " + r.id() + " vom " + r.beginn() + " in " + r.tabelle() + ": "
                + ("FERTIG".equals(r.zustand()) ? r.dateien() + " Dateien, " + r.fehler() + " Fehler" : "nicht beendet"));
    }

    private static Punkt platz(Uebersicht u) {
        if (u.jeTablespace.isEmpty()) {
            return new Punkt("Belegter Platz", Ampel.INFO, "keine Segmente" + problem(u, "Platz"));
        }
        Ampel a = Ampel.OK;
        StringBuilder t = new StringBuilder(groesse(u.belegtBytes));
        for (Map.Entry<String, Long> e : u.jeTablespace.entrySet()) {
            Long k = u.kontingent.get(e.getKey());
            t.append(" · ").append(e.getKey()).append(' ').append(groesse(e.getValue()));
            if (k == null || k < 0) {
                t.append(k == null ? "" : " (unbegrenzt)");
            } else if (k > 0) {
                double anteil = e.getValue() / (double) k;
                t.append(String.format(Locale.GERMANY, " von %s (%.0f %%)", groesse(k), anteil * 100));
                if (anteil >= KONTINGENT_WARNUNG) {
                    a = Ampel.WARNUNG;
                }
            }
        }
        return new Punkt("Belegter Platz", a, t.toString());
    }

    private static String problem(Uebersicht u, String teil) {
        for (String s : u.probleme) {
            if (s.startsWith(teil + ":")) {
                return " – " + s.substring(teil.length() + 1).trim();
            }
        }
        return "";
    }

    /** Bytes lesbar: „132,7 MB“. */
    public static String groesse(long b) {
        if (b < 1024) {
            return b + " Byte";
        }
        double kb = b / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.GERMANY, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        if (mb < 1024) {
            return String.format(Locale.GERMANY, "%.1f MB", mb);
        }
        return String.format(Locale.GERMANY, "%.2f GB", mb / 1024.0);
    }
}
