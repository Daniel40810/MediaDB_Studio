package com.dan.mediadbstudio.verbindung;

import com.dan.mediadbstudio.protokoll.Protokoll;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/**
 * Verwaltet die eine aktive {@link Sitzung} (nach {@code ConnectionManager} aus
 * Oracle_Developer). Öffnen und Schließen laufen abseits des EDT, die
 * Ereignisse kommen auf dem EDT an.
 */
public final class Verbindungen {

    /** Öffnet eine JDBC-Verbindung; Prüfläufe geben einen Stellvertreter herein. */
    public interface Fabrik {
        Connection oeffnen(String url, Properties eigenschaften) throws SQLException;
    }

    /** Ereignisse; auf dem EDT. */
    public interface Beobachter {
        default void geoeffnet(Sitzung s) {
        }

        default void geschlossen(Sitzung s) {
        }
    }

    /** Ergebnis eines Öffnens im Hintergrund; auf dem EDT. */
    public interface Rueckmeldung {
        void geoeffnet(Sitzung s);

        void gescheitert(Profil p, Exception x);
    }

    /** Die Fabrik über {@link DriverManager}. */
    public static final Fabrik TREIBER = DriverManager::getConnection;

    private final Fabrik fabrik;
    private final List<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    private volatile Sitzung aktiv;
    /** Passwort der aktiven Sitzung, nur für den Programmlauf – für die zweite Verbindung (Stufe D). */
    private volatile char[] aktivPasswort;
    private int zeitlimitMs = 8000;

    public Verbindungen() {
        this(TREIBER);
    }

    public Verbindungen(Fabrik fabrik) {
        this.fabrik = fabrik;
    }

    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    public void nichtMehrBeobachten(Beobachter b) {
        beobachter.remove(b);
    }

    public Sitzung aktiv() {
        return aktiv;
    }

    public void setzeZeitlimitMs(int ms) {
        zeitlimitMs = Math.max(1000, ms);
    }

    /** JDBC-Eigenschaften eines Profils; öffentlich, damit sie prüfbar bleiben. */
    /** {@code v$session.program} der zweiten Verbindung für einen Ladelauf (Stufe D1). */
    public static final String PROGRAMM_LAUF = "MediaDB_Studio-Lauf";
    /** Programmname der zweiten Verbindungen, aus denen der Betrachter Film und Ton liest (D2). */
    public static final String PROGRAMM_WIEDERGABE = "MediaDB_Studio-Wiedergabe";
    /** Programmnamen der zweiten Verbindungen des Prüfstands (E2). */
    public static final String PROGRAMM_SELBSTTEST = "MediaDB_Studio-Selbsttest";
    public static final String PROGRAMM_KONSOLE = "MediaDB_Studio-Konsole";
    /** Die zweiten Verbindungen der Migration (I1, I2). */
    public static final String PROGRAMM_VERGLEICH = "MediaDB_Studio-Vergleich";
    public static final String PROGRAMM_UEBERFUEHREN = "MediaDB_Studio-Ueberfuehren";

    public Properties eigenschaften(Profil p, char[] passwort) {
        Properties e = new Properties();
        e.setProperty("user", p.benutzer());
        e.setProperty("password", passwort == null ? "" : new String(passwort));
        e.setProperty("oracle.net.CONNECT_TIMEOUT", Integer.toString(zeitlimitMs));
        e.setProperty("v$session.program", "MediaDB_Studio");
        return e;
    }

    /**
     * Öffnet eine Sitzung synchron; eine schon offene wird vorher geschlossen.
     * Nicht auf dem EDT rufen – dafür gibt es {@link #oeffnenImHintergrund}.
     */
    public Sitzung oeffnen(Profil p, char[] passwort) throws SQLException {
        if (SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("oeffnen() blockiert und darf nicht auf dem EDT laufen");
        }
        String problem = p.pruefen();
        if (problem != null) {
            throw new SQLException(problem);
        }
        schliessen();
        Properties e = eigenschaften(p, passwort);
        Connection c;
        long t0 = System.nanoTime();
        try {
            c = fabrik.oeffnen(p.url(), e);
        } catch (SQLException x) {
            Protokoll.fehler("Verbindung zu " + p.kurz() + " gescheitert: " + Protokoll.kurz(x));
            throw x;
        } finally {
            e.remove("password");
        }
        if (c == null) {
            throw new SQLException("Kein Treiber für " + p.url());
        }
        Sitzung s;
        try {
            s = new Sitzung(p, c);
        } catch (SQLException | RuntimeException x) {
            try {
                c.close();
            } catch (SQLException ignoriert) {
                // schon zu
            }
            throw x;
        }
        aktiv = s;
        aktivPasswort = passwort == null ? null : passwort.clone();
        Protokoll.ok("Verbunden: " + s.beschreibung() + " · " + (System.nanoTime() - t0) / 1_000_000L + " ms"
                + (s.dba() ? " · WARNUNG: mit DBA-Rolle" : ""));
        aufEdt(() -> {
            for (Beobachter b : beobachter) {
                b.geoeffnet(s);
            }
        });
        return s;
    }

    /** Öffnet im Hintergrund; das Passwort wird danach überschrieben. */
    public void oeffnenImHintergrund(Profil p, char[] passwort, Rueckmeldung r) {
        new SwingWorker<Sitzung, Void>() {
            @Override
            protected Sitzung doInBackground() throws Exception {
                try {
                    return oeffnen(p, passwort);
                } finally {
                    if (passwort != null) {
                        Arrays.fill(passwort, '\0');
                    }
                }
            }

            @Override
            protected void done() {
                try {
                    r.geoeffnet(get());
                } catch (Exception x) {
                    Throwable u = x.getCause() != null ? x.getCause() : x;
                    r.gescheitert(p, u instanceof Exception ? (Exception) u : x);
                }
            }
        }.execute();
    }

    /** Baut eine Verbindung zur Probe auf und schließt sie sofort; nicht auf dem EDT. */
    public String testen(Profil p, char[] passwort) throws SQLException {
        Properties e = eigenschaften(p, passwort);
        try (Connection c = fabrik.oeffnen(p.url(), e)) {
            if (c == null) {
                throw new SQLException("Kein Treiber für " + p.url());
            }
            String v = c.getMetaData().getDatabaseProductVersion();
            int i = v == null ? -1 : v.lastIndexOf("Version ");
            return p.kurz() + (i >= 0 ? " · " + v.substring(i + 8).trim() : "");
        } finally {
            e.remove("password");
        }
    }

    /**
     * Öffnet eine zweite Verbindung mit Profil und Passwort der aktiven Sitzung (für einen
     * Ladelauf, Stufe D). Nicht auf dem EDT rufen; schließen mit {@link Nebenverbindung#close()}.
     */
    public Nebenverbindung nebenverbindung() throws SQLException {
        return nebenverbindung(PROGRAMM_LAUF, "einen Lauf");
    }

    /**
     * Eine zweite Verbindung mit eigenem Programmnamen (E2: Selbsttest und Konsole); nicht auf dem EDT.
     *
     * @param programm der Name in {@code V$SESSION.PROGRAM}: nur Buchstaben, Ziffern, _ und -
     * @param wofuer   für die Meldung im Protokoll („einen Lauf“, „den Selbsttest“ …)
     */
    public Nebenverbindung nebenverbindung(String programm, String wofuer) throws SQLException {
        if (SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("nebenverbindung() blockiert und darf nicht auf dem EDT laufen");
        }
        Sitzung s = aktiv;
        char[] pw = aktivPasswort;
        if (s == null || s.geschlossen()) {
            throw new SQLException("Nicht verbunden");
        }
        Profil p = s.profil();
        Properties e = eigenschaften(p, pw);
        // der Name geht in den Verbindungsdeskriptor (PROGRAM=…): Klammern und Leerzeichen bringen den Listener
        // dazu, die Verbindung abzuweisen (ORA-18958 im Treiber) – also nur Buchstaben, Ziffern, _ und -
        e.setProperty("v$session.program", programm);
        Connection c;
        try {
            c = fabrik.oeffnen(p.url(), e);
        } finally {
            e.remove("password");
        }
        if (c == null) {
            throw new SQLException("Kein Treiber für " + p.url());
        }
        try {
            Nebenverbindung n = new Nebenverbindung(c, p.kurz());
            Protokoll.info("Zweite Verbindung für " + wofuer + ": " + p.kurz());
            return n;
        } catch (SQLException | RuntimeException x) {
            try {
                c.close();
            } catch (SQLException ignoriert) {
                // schon zu
            }
            throw x;
        }
    }

    /** Schließt die aktive Sitzung (ROLLBACK) und meldet es. */
    public void schliessen() {
        Sitzung s = aktiv;
        if (s == null) {
            return;
        }
        aktiv = null;
        passwortVergessen();
        s.schliessen();
        Protokoll.info("Getrennt: " + s.beschreibung());
        aufEdt(() -> {
            for (Beobachter b : beobachter) {
                b.geschlossen(s);
            }
        });
    }

    /** Schließt im Hintergrund, damit ein hängendes Netz die Oberfläche nicht einfriert. */
    public void schliessenImHintergrund() {
        Thread t = new Thread(this::schliessen, "mediadbstudio-trennen");
        t.setDaemon(true);
        t.start();
    }

    /** Schließt ohne Ereignisse – für das Programmende, wo nichts mehr auf den EDT warten darf. */
    public void beenden() {
        Sitzung s = aktiv;
        aktiv = null;
        passwortVergessen();
        if (s != null) {
            s.schliessen();
        }
    }

    private void passwortVergessen() {
        char[] pw = aktivPasswort;
        aktivPasswort = null;
        if (pw != null) {
            Arrays.fill(pw, '\0');
        }
    }

    private static void aufEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }
}
