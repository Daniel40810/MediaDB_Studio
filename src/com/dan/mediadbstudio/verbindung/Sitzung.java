package com.dan.mediadbstudio.verbindung;

import com.dan.mediadbstudio.protokoll.Protokoll;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

/**
 * Eine offene Sitzung: genau eine JDBC-Verbindung mit genau
 * einem Ausführungsfaden. Aufträge laufen nacheinander, der EDT bleibt frei, die
 * laufende Anweisung lässt sich abbrechen.
 *
 * <p>AUTOCOMMIT ist aus; die Sitzung schließt mit ROLLBACK. Was das Studio ändert,
 * ändert es über die Pakete des Schemas MEDIADB.</p>
 */
public final class Sitzung {

    /** Ein Auftrag auf dem Faden der Sitzung. */
    public interface Arbeit<T> {
        T tun(Abfrage a) throws Exception;
    }

    /** Meldet, ob der Faden arbeitet; auf dem EDT. */
    public interface Beobachter {
        void beschaeftigt(boolean ja, String auftrag);
    }

    private final Profil profil;
    private final Connection verbindung;
    private final Abfrage abfrage;
    private final ExecutorService faden;
    private final String fadenName;
    private final long geoeffnetUm = System.currentTimeMillis();
    private final AtomicInteger offen = new AtomicInteger();
    private final List<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    private volatile boolean geschlossen;
    private volatile String auftrag = "";

    private String benutzer = "";
    private String container = "";
    private String datenbank = "";
    private boolean dba;
    private String dbVersion = "";
    private String treiber = "";

    /** Öffnet die Sitzung über einer frischen Verbindung; nicht auf dem EDT rufen. */
    Sitzung(Profil profil, Connection verbindung) throws SQLException {
        this.profil = profil.kopie();
        this.verbindung = verbindung;
        this.abfrage = new Abfrage(verbindung);
        this.fadenName = "mediadbstudio-db-" + profil.name().replaceAll("\\s+", "_");
        this.faden = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, fadenName);
            t.setDaemon(true);
            return t;
        });
        verbindung.setAutoCommit(false);
        try {
            jetzt("Umgebung lesen", a -> {
                umgebungLesen(a);
                return null;
            });
        } catch (Exception x) {
            faden.shutdownNow();
            throw x instanceof SQLException ? (SQLException) x : new SQLException(x);
        }
    }

    private void umgebungLesen(Abfrage a) throws SQLException {
        DatabaseMetaData md = verbindung.getMetaData();
        String v = md.getDatabaseProductVersion();
        int nl = v == null ? -1 : v.lastIndexOf("Version ");
        dbVersion = v == null ? "" : nl >= 0 ? v.substring(nl + 8).trim() : v.split("\n")[0].trim();
        treiber = md.getDriverVersion();
        Object[] z = a.zeilen("SELECT USER, SYS_CONTEXT('USERENV','CON_NAME'), SYS_CONTEXT('USERENV','ISDBA'),"
                + " SYS_CONTEXT('USERENV','DB_NAME') FROM dual").get(0);
        benutzer = String.valueOf(z[0]);
        container = String.valueOf(z[1]);
        dba = "TRUE".equals(String.valueOf(z[2]));
        datenbank = String.valueOf(z[3]);
    }

    // ------------------------------------------------------------------ Aufträge

    /** Stellt einen Auftrag in die Reihe. */
    public <T> Future<T> auftrag(String titel, Arbeit<T> arbeit) {
        if (geschlossen) {
            throw new IllegalStateException("Sitzung ist geschlossen");
        }
        if (offen.incrementAndGet() == 1) {
            melden(true, titel);
        }
        return faden.submit(new Callable<T>() {
            @Override
            public T call() throws Exception {
                auftrag = titel;
                try {
                    return arbeit.tun(abfrage);
                } finally {
                    auftrag = "";
                    if (offen.decrementAndGet() == 0) {
                        melden(false, titel);
                    }
                }
            }
        });
    }

    /**
     * Stellt einen Auftrag in die Reihe; Ergebnis und Fehler kommen auf dem EDT an.
     * Ohne {@code fehler} landet ein Fehler im Protokoll.
     */
    public <T> void auftrag(String titel, Arbeit<T> arbeit, Consumer<T> danach, Consumer<Throwable> fehler) {
        auftrag(titel, a -> {
            try {
                T t = arbeit.tun(a);
                if (danach != null) {
                    SwingUtilities.invokeLater(() -> danach.accept(t));
                }
            } catch (Throwable x) {
                if (fehler != null) {
                    SwingUtilities.invokeLater(() -> fehler.accept(x));
                } else {
                    Protokoll.fehler(titel, x);
                }
            }
            return null;
        });
    }

    /** Führt einen Auftrag auf dem Faden aus und wartet darauf; nicht auf dem EDT rufen. */
    public <T> T jetzt(String titel, Arbeit<T> arbeit) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("jetzt() blockiert und darf nicht auf dem EDT laufen");
        }
        try {
            return auftrag(titel, arbeit).get();
        } catch (ExecutionException x) {
            Throwable u = x.getCause();
            if (u instanceof Exception) {
                throw (Exception) u;
            }
            throw x;
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            throw x;
        }
    }

    /**
     * Fordert den Abbruch der laufenden Anweisung an; {@code true}, wenn eine lief.
     *
     * <p>Die Datenbank beendet die Anweisung mit ORA-01013, sobald sie den Abbruch
     * bemerkt: eine rechnende Anweisung sofort, eine schlafende oder wartende (etwa
     * {@code DBMS_SESSION.SLEEP}) erst, wenn sie wieder aufwacht – so jedenfalls auf
     * der Windows-Datenbank des Studios (Befund A1).</p>
     */
    public boolean abbrechen() {
        String titel = auftrag;
        boolean lief = abfrage.abbrechen();
        if (lief) {
            Protokoll.warnung("Abbruch angefordert: " + (titel.isEmpty() ? "laufende Anweisung" : titel));
        }
        return lief;
    }

    public boolean beschaeftigt() {
        return offen.get() > 0;
    }

    /** Titel des laufenden Auftrags oder leer. */
    public String laufenderAuftrag() {
        return auftrag;
    }

    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    public void nichtMehrBeobachten(Beobachter b) {
        beobachter.remove(b);
    }

    private void melden(boolean ja, String titel) {
        if (beobachter.isEmpty()) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            for (Beobachter b : beobachter) {
                b.beschaeftigt(ja, titel);
            }
        });
    }

    // ------------------------------------------------------------------ Ende

    /** Schließt die Sitzung: Faden beenden, ROLLBACK, Verbindung zu. Mehrfach unschädlich. */
    public void schliessen() {
        if (geschlossen) {
            return;
        }
        geschlossen = true;
        abfrage.abbrechen();
        faden.shutdown();
        try {
            if (!faden.awaitTermination(3, TimeUnit.SECONDS)) {
                faden.shutdownNow();
            }
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
        }
        try {
            if (!verbindung.isClosed()) {
                try {
                    verbindung.rollback();
                } catch (SQLException ignoriert) {
                    // die Verbindung ist ohnehin weg
                }
                verbindung.close();
            }
        } catch (SQLException | RuntimeException ignoriert) {
            // beim Schließen ist nichts mehr zu retten
        }
    }

    public boolean geschlossen() {
        return geschlossen;
    }

    // ------------------------------------------------------------------ Angaben

    public Profil profil() {
        return profil.kopie();
    }

    /** Name des Ausführungsfadens, z. B. {@code mediadbstudio-db-MediaDB}. */
    public String fadenName() {
        return fadenName;
    }

    public String benutzer() {
        return benutzer;
    }

    public String container() {
        return container;
    }

    public String datenbank() {
        return datenbank;
    }

    public boolean dba() {
        return dba;
    }

    public String dbVersion() {
        return dbVersion;
    }

    public String treiber() {
        return treiber;
    }

    public long geoeffnetUm() {
        return geoeffnetUm;
    }

    /** Einzeiler für Statuszeile und Protokoll, z. B. {@code MEDIADB@PDBORCL · 21.3.0.0.0}. */
    public String beschreibung() {
        return benutzer + "@" + container + (dbVersion.isEmpty() ? "" : " · " + dbVersion);
    }

    /** Die Verbindung – nur für Prüfklassen und Sonderfälle; Aufträge nutzen {@link Abfrage}. */
    public Connection verbindung() {
        return verbindung;
    }
}
