package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Nebenverbindung;
import java.io.IOException;
import java.sql.Blob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import oracle.jdbc.OracleBfile;
import oracle.jdbc.OracleResultSet;

/**
 * Eine eingelagerte oder verwiesene Fassung als {@link Datenstrom} (Entscheidung 5 zu Stufe D): Der Abspieler liest
 * direkt aus der Datenbank, stückweise und an jeder Stelle – aus dem BLOB der Fassungstabelle oder, bei einem
 * Verweis, über den BFILE-Zeiger aus der Datei, die der Datenbankdienst öffnet. Eine Zwischendatei gibt es nicht.
 *
 * <p>Der Strom hat eine eigene, zweite Verbindung, die nur liest; die Sitzung des Studios bleibt frei. Er holt in
 * Fenstern von {@link #FENSTER} Bytes: Der Abspieler fragt in kleinen Stücken, meist der Reihe nach – so wird aus
 * hunderten Fragen eine Anweisung an die Datenbank. Im Protokoll stehen das Öffnen und, beim Schließen, die Summe.</p>
 *
 * <p>Öffnen nicht auf dem EDT. {@link #lies} ruft der Faden des Abspielers; {@link #close} darf jeder Faden rufen
 * und schließt auch die Verbindung.</p>
 */
public final class Datenbankstrom implements Datenstrom {

    /** So viel holt der Strom mit einer Anweisung. */
    public static final int FENSTER = 1 << 20;

    private final Nebenverbindung verbindung;
    private final String was;
    private final PreparedStatement anweisung;
    private final ResultSet ergebnis;
    private final Blob blob;
    private final OracleBfile datei;
    private final long laenge;

    private byte[] fenster = new byte[0];
    private long fensterAb = -1;
    private long holungen;
    private long bytes;
    private long spruenge;
    private boolean zu;

    private Datenbankstrom(Nebenverbindung verbindung, String was, PreparedStatement anweisung, ResultSet ergebnis,
            Blob blob, OracleBfile datei, long laenge) {
        this.verbindung = verbindung;
        this.was = was;
        this.anweisung = anweisung;
        this.ergebnis = ergebnis;
        this.blob = blob;
        this.datei = datei;
        this.laenge = laenge;
    }

    /**
     * Öffnet den Strom zu einer Fassung. Scheitert es, ist die Verbindung wieder geschlossen.
     *
     * @param verbindung eine zweite Verbindung nur für diesen Strom; er schließt sie mit {@link #close}
     * @throws SQLException wenn es die Fassung nicht mehr gibt, sie keinen Inhalt hat oder die Datei sich nicht
     *                      öffnen lässt (ORA-22288)
     */
    public static Datenbankstrom oeffnen(Nebenverbindung verbindung, String tabelle, Fassung f) throws SQLException {
        String t = BibliothekDienst.sicher(tabelle).toLowerCase(Locale.ROOT);
        boolean verweis = "BFILE".equals(f.speicherart());
        if (!verweis && !"BLOB".equals(f.speicherart())) {
            verbindung.close();
            throw new IllegalArgumentException("Eine Adresse ruft der Abspieler selbst ab.");
        }
        String sql = verweis ? "SELECT zeiger FROM " + t + "_fassung_v WHERE fassung_id = ?"
                : "SELECT inhalt FROM " + t + "_fassung WHERE fassung_id = ?";
        long t0 = System.nanoTime();
        PreparedStatement ps = null;
        ResultSet rs = null;
        try {
            Connection c = verbindung.abfrage().verbindung();
            ps = c.prepareStatement(sql);
            ps.setLong(1, f.id());
            rs = ps.executeQuery();
            if (!rs.next()) {
                throw new SQLException("Die Fassung „" + f.bezeichnung() + "“ gibt es nicht mehr.");
            }
            Blob b = null;
            OracleBfile d = null;
            long n;
            if (verweis) {
                Object o = rs.isWrapperFor(OracleResultSet.class) ? rs.unwrap(OracleResultSet.class).getBfile(1)
                        : rs.getObject(1);
                d = o instanceof OracleBfile x ? x : null;
                if (d == null) {
                    throw new SQLException("Die Fassung „" + f.bezeichnung() + "“ hat keinen Verweis.");
                }
                d.openFile();
                n = d.length();
            } else {
                b = rs.getBlob(1);
                if (b == null) {
                    throw new SQLException("Die Fassung „" + f.bezeichnung() + "“ hat keinen Inhalt.");
                }
                n = b.length();
            }
            Protokoll.sql(sql, List.of(f.id()), (System.nanoTime() - t0) / 1_000_000L, 1, null,
                    "Strom für die Wiedergabe, " + MedienDienst.groesse(n) + (verweis ? " über BFILE" : ""));
            return new Datenbankstrom(verbindung, "„" + f.bezeichnung() + "“", ps, rs, b, d, n);
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, List.of(f.id()), (System.nanoTime() - t0) / 1_000_000L, -1, x);
            leise(rs);
            leise(ps);
            verbindung.close();
            throw x;
        }
    }

    @Override
    public long laenge() {
        return laenge;
    }

    @Override
    public synchronized int lies(long ab, byte[] ziel, int hoechstens) throws IOException {
        if (zu) {
            throw new IOException("Der Strom ist geschlossen.");
        }
        if (ab < 0 || ab >= laenge || hoechstens <= 0) {
            return 0;
        }
        if (fensterAb < 0 || ab < fensterAb || ab >= fensterAb + fenster.length) {
            if (fensterAb >= 0 && ab != fensterAb + fenster.length) {
                spruenge++;
            }
            int n = (int) Math.min(FENSTER, laenge - ab);
            try {
                // LOBs zählen ab 1
                byte[] neu = blob != null ? blob.getBytes(ab + 1, n) : datei.getBytes(ab + 1, n);
                if (neu == null || neu.length == 0) {
                    return 0;
                }
                fenster = neu;
                fensterAb = ab;
                holungen++;
                bytes += neu.length;
            } catch (SQLException x) {
                Protokoll.fehler("Wiedergabe: Lesen aus der Datenbank gescheitert (" + was + " ab " + ab + ")", x);
                throw new IOException(Protokoll.kurz(x), x);
            }
        }
        int von = (int) (ab - fensterAb);
        int n = Math.min(hoechstens, fenster.length - von);
        System.arraycopy(fenster, von, ziel, 0, n);
        return n;
    }

    /** Wie oft die Datenbank gefragt wurde. */
    public synchronized long holungen() {
        return holungen;
    }

    /** Wie viele Bytes aus der Datenbank kamen. */
    public synchronized long bytes() {
        return bytes;
    }

    /** Wie oft an eine andere Stelle gesprungen wurde. */
    public synchronized long spruenge() {
        return spruenge;
    }

    public synchronized boolean geschlossen() {
        return zu;
    }

    @Override
    public synchronized void close() {
        if (zu) {
            return;
        }
        zu = true;
        fenster = new byte[0];
        if (datei != null) {
            try {
                datei.closeFile();
            } catch (SQLException | RuntimeException x) {
                // der Zeiger verfällt mit der Verbindung
            }
        }
        if (blob != null) {
            try {
                blob.free();
            } catch (SQLException | RuntimeException | AbstractMethodError x) {
                // ebenso
            }
        }
        leise(ergebnis);
        leise(anweisung);
        verbindung.close();
        Protokoll.info("Wiedergabe von " + was + " beendet: " + MedienDienst.groesse(bytes) + " in " + holungen
                + (holungen == 1 ? " Stück" : " Stücken") + " aus der Datenbank, " + spruenge + (spruenge == 1
                ? " Sprung" : " Sprünge"));
    }

    private static void leise(AutoCloseable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception x) {
                // schon zu
            }
        }
    }
}
