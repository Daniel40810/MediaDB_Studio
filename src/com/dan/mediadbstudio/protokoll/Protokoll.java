package com.dan.mediadbstudio.protokoll;

import com.dan.mediadbstudio.ablage.Ablage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Das Protokoll des Studios: jede Anweisung, die das Studio
 * an die Datenbank schickt, mit gekürzten Bindewerten, Dauer, Zeilen und Fehler –
 * dazu Meldungen in den Stufen INFO, OK, WARNUNG, FEHLER.
 *
 * <p>Die Einträge liegen im Speicher (die letzten {@value #MAX}) und zusätzlich je
 * Tag in {@code ~/.mediadbstudio/protokoll/mediadbstudio-JJJJ-MM-TT.log}. Die Anweisungen
 * lassen sich als SQL-Skript ausgeben ({@link #alsSkript()}).</p>
 */
public final class Protokoll {

    /** Stufe eines Eintrags. */
    public enum Stufe { INFO, SQL, OK, WARNUNG, FEHLER }

    /** Ein Eintrag; bei Stufe SQL mit Anweisung, Bindewerten, Dauer und Zeilen. */
    public static final class Eintrag {
        public final long zeit;
        public final Stufe stufe;
        public final String text;
        /** Nur bei SQL: die Anweisung im Wortlaut. */
        public final String sql;
        /** Nur bei SQL: Bindewerte, gekürzt; leer, wenn keine. */
        public final List<String> bindewerte;
        /** Nur bei SQL: Dauer in ms, sonst -1. */
        public final long dauerMs;
        /** Nur bei SQL: gelesene oder geänderte Zeilen, -1 wenn unbekannt. */
        public final long zeilen;
        /** Nur bei SQL: Fehlertext, wenn die Anweisung scheiterte. */
        public final String fehler;

        Eintrag(Stufe stufe, String text, String sql, List<String> binde, long dauerMs, long zeilen, String fehler) {
            this.zeit = System.currentTimeMillis();
            this.stufe = stufe;
            this.text = text == null ? "" : text;
            this.sql = sql;
            this.bindewerte = binde == null ? Collections.<String>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(binde));
            this.dauerMs = dauerMs;
            this.zeilen = zeilen;
            this.fehler = fehler;
        }

        /** Ist das eine Anweisung an die Datenbank? */
        public boolean istSql() {
            return sql != null;
        }

        @Override
        public String toString() {
            return stufe + " " + text;
        }
    }

    /** Wird bei jedem neuen Eintrag gerufen, auf dem Faden des Aufrufers. */
    public interface Beobachter {
        void eingetragen(Eintrag e);
    }

    /** So viele Einträge bleiben im Speicher. */
    public static final int MAX = 2000;

    private static final int BINDE_LAENGE = 60;
    private static final List<Eintrag> EINTRAEGE = new ArrayList<>();
    private static final List<Beobachter> BEOBACHTER = new CopyOnWriteArrayList<>();
    private static final Object DATEI_SPERRE = new Object();
    private static File datei;
    private static boolean dateiAus;

    private Protokoll() {
    }

    public static void info(String text) {
        neu(new Eintrag(Stufe.INFO, text, null, null, -1, -1, null));
    }

    public static void ok(String text) {
        neu(new Eintrag(Stufe.OK, text, null, null, -1, -1, null));
    }

    public static void warnung(String text) {
        neu(new Eintrag(Stufe.WARNUNG, text, null, null, -1, -1, null));
    }

    public static void fehler(String text) {
        neu(new Eintrag(Stufe.FEHLER, text, null, null, -1, -1, null));
    }

    /** Fehler mit Ursache: im Protokoll die Meldung, in der Datei auch der Stapel. */
    public static void fehler(String text, Throwable ursache) {
        Eintrag e = new Eintrag(Stufe.FEHLER, text + (ursache == null ? "" : ": " + kurz(ursache)),
                null, null, -1, -1, null);
        neu(e, ursache);
    }

    /**
     * Eine Anweisung an die Datenbank.
     *
     * @param sql      die Anweisung im Wortlaut
     * @param binde    Bindewerte in ihrer Reihenfolge (werden gekürzt)
     * @param dauerMs  Dauer
     * @param zeilen   gelesene oder geänderte Zeilen, -1 wenn unbekannt
     * @param fehler   die Ausnahme, wenn sie scheiterte, sonst {@code null}
     */
    public static Eintrag sql(String sql, List<?> binde, long dauerMs, long zeilen, Throwable fehler) {
        return sql(sql, binde, dauerMs, zeilen, fehler, null);
    }

    /**
     * Wie oben, mit einem Zusatz hinter Dauer und Zeilen (etwa der Größe eines
     * gelesenen LOBs).
     */
    public static Eintrag sql(String sql, List<?> binde, long dauerMs, long zeilen, Throwable fehler, String zusatz) {
        List<String> b = new ArrayList<>();
        if (binde != null) {
            for (Object o : binde) {
                b.add(bindewert(o));
            }
        }
        String einzeilig = sql.trim().replaceAll("\\s+", " ");
        StringBuilder t = new StringBuilder(einzeilig);
        if (!b.isEmpty()) {
            t.append("  ‹").append(String.join(", ", b)).append('›');
        }
        t.append("  · ").append(dauerMs).append(" ms");
        if (zeilen >= 0) {
            t.append(" · ").append(zeilen).append(zeilen == 1 ? " Zeile" : " Zeilen");
        }
        if (zusatz != null && !zusatz.isEmpty()) {
            t.append(" · ").append(zusatz);
        }
        String f = fehler == null ? null : kurz(fehler);
        if (f != null) {
            t.append(" · ").append(f);
        }
        Eintrag e = new Eintrag(Stufe.SQL, t.toString(), sql.trim(), b, dauerMs, zeilen, f);
        neu(e, null);
        return e;
    }

    /** Ein Bindewert, wie ihn Protokoll und Skript zeigen: Texte in Hochkommas und gekürzt. */
    public static String bindewert(Object o) {
        if (o == null) {
            return "NULL";
        }
        if (o instanceof String) {
            String s = (String) o;
            if (s.length() > BINDE_LAENGE) {
                s = s.substring(0, BINDE_LAENGE) + "…";
            }
            return "'" + s.replace("'", "''") + "'";
        }
        if (o instanceof Number || o instanceof Boolean) {
            return o.toString();
        }
        if (o instanceof java.sql.Blob) {
            try {
                return "<BLOB " + ((java.sql.Blob) o).length() + " Byte>";
            } catch (Exception x) {
                return "<BLOB>";
            }
        }
        if (o instanceof java.sql.Clob) {
            return "<CLOB>";
        }
        if (o instanceof byte[]) {
            return "<" + ((byte[]) o).length + " Byte>";
        }
        if (o instanceof java.sql.SQLData) {
            try {
                return "<" + ((java.sql.SQLData) o).getSQLTypeName() + ">";
            } catch (Exception x) {
                return "<Objekt>";
            }
        }
        if (o instanceof Date) {
            return "'" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format((Date) o) + "'";
        }
        String s = o.toString();
        return s.length() > BINDE_LAENGE ? s.substring(0, BINDE_LAENGE) + "…" : s;
    }

    private static void neu(Eintrag e) {
        neu(e, null);
    }

    private static void neu(Eintrag e, Throwable ursache) {
        synchronized (EINTRAEGE) {
            EINTRAEGE.add(e);
            if (EINTRAEGE.size() > MAX) {
                EINTRAEGE.remove(0);
            }
        }
        for (Beobachter b : BEOBACHTER) {
            try {
                b.eingetragen(e);
            } catch (RuntimeException x) {
                // ein fehlerhafter Beobachter darf das Protokoll nicht aufhalten
            }
        }
        inDatei(e, ursache);
    }

    /** Kopie aller Einträge im Speicher, älteste zuerst. */
    public static List<Eintrag> eintraege() {
        synchronized (EINTRAEGE) {
            return new ArrayList<>(EINTRAEGE);
        }
    }

    /** Leert den Speicher (die Datei bleibt). */
    public static void leeren() {
        synchronized (EINTRAEGE) {
            EINTRAEGE.clear();
        }
    }

    public static void beobachten(Beobachter b) {
        BEOBACHTER.add(b);
    }

    public static void nichtMehrBeobachten(Beobachter b) {
        BEOBACHTER.remove(b);
    }

    /**
     * Alle Anweisungen im Speicher als SQL-Skript: je Anweisung ein Kommentar mit
     * Zeit, Dauer, Zeilen und Bindewerten, dann die Anweisung mit {@code ;} oder,
     * bei PL/SQL-Blöcken, mit {@code /}.
     */
    public static String alsSkript() {
        SimpleDateFormat uhr = new SimpleDateFormat("HH:mm:ss", Locale.GERMANY);
        StringBuilder s = new StringBuilder();
        s.append("-- MediaDB_Studio · Protokoll als SQL-Skript\n");
        s.append("-- erzeugt ").append(new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY).format(new Date()))
                .append('\n');
        s.append("-- Bindewerte stehen im Kommentar über der Anweisung (:1, :2 …).\n\n");
        for (Eintrag e : eintraege()) {
            if (!e.istSql()) {
                continue;
            }
            s.append("-- ").append(uhr.format(new Date(e.zeit))).append(" · ").append(e.dauerMs).append(" ms");
            if (e.zeilen >= 0) {
                s.append(" · ").append(e.zeilen).append(e.zeilen == 1 ? " Zeile" : " Zeilen");
            }
            if (e.fehler != null) {
                s.append(" · FEHLER ").append(e.fehler.replace('\n', ' '));
            }
            s.append('\n');
            for (int i = 0; i < e.bindewerte.size(); i++) {
                s.append("--   :").append(i + 1).append(" = ").append(e.bindewerte.get(i)).append('\n');
            }
            String sql = e.sql.trim();
            String gross = sql.toUpperCase(Locale.ROOT);
            boolean block = gross.startsWith("BEGIN") || gross.startsWith("DECLARE");
            if (block) {
                s.append(sql).append("\n/\n\n");
            } else {
                while (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                s.append(sql).append(";\n\n");
            }
        }
        return s.toString();
    }

    /** Die Datei des heutigen Tages oder {@code null}, wenn keine geschrieben werden kann. */
    public static File datei() {
        synchronized (DATEI_SPERRE) {
            return dateiFinden();
        }
    }

    // ------------------------------------------------------------------ Datei

    private static void inDatei(Eintrag e, Throwable ursache) {
        synchronized (DATEI_SPERRE) {
            File f = dateiFinden();
            if (f == null) {
                return;
            }
            StringBuilder b = new StringBuilder();
            b.append(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date(e.zeit))).append(' ')
                    .append(String.format(Locale.ROOT, "%-7s", e.stufe.name())).append(' ').append(e.text)
                    .append(System.lineSeparator());
            if (ursache != null) {
                StringWriter sw = new StringWriter();
                ursache.printStackTrace(new PrintWriter(sw));
                b.append(sw);
            }
            if (!anhaengen(f, b.toString())) {
                dateiAus = true;
            }
        }
    }

    private static File dateiFinden() {
        String heute = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        if (datei != null && datei.getName().contains(heute)) {
            return datei;
        }
        if (dateiAus) {
            return null;
        }
        try {
            File f = new File(Ablage.unterordner("protokoll"), "mediadbstudio-" + heute + ".log");
            String kopf = System.lineSeparator() + "===== MediaDB_Studio · Start "
                    + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())
                    + " · Java " + System.getProperty("java.version") + " =====" + System.lineSeparator();
            if (anhaengen(f, kopf)) {
                datei = f.getAbsoluteFile();
                return datei;
            }
        } catch (RuntimeException x) {
            // ohne Ablage läuft das Protokoll nur im Speicher
        }
        dateiAus = true;
        return null;
    }

    private static boolean anhaengen(File f, String s) {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f, true), StandardCharsets.UTF_8)) {
            w.write(s);
            return true;
        } catch (IOException x) {
            return false;
        }
    }

    /** Erste Zeile der Meldung einer Ausnahme, ohne die Verbindungskennung des Treibers. */
    public static String kurz(Throwable t) {
        if (t == null) {
            return "";
        }
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) {
            return t.getClass().getSimpleName();
        }
        m = m.trim();
        int nl = m.indexOf('\n');
        if (nl >= 0) {
            m = m.substring(0, nl).trim();
        }
        return m.replaceAll("\\s*\\(CONNECTION_ID=[^)]*\\)", "").trim();
    }
}
