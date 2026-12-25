package com.dan.mediadbstudio.verbindung;

import com.dan.mediadbstudio.protokoll.Protokoll;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import oracle.jdbc.OracleBfile;
import oracle.jdbc.OracleResultSet;
import oracle.jdbc.OracleTypes;

/**
 * Der Zugriff auf die Datenbank innerhalb eines Auftrags der {@link Sitzung}.
 *
 * <p>Jede Anweisung geht durch diese Klasse und landet mit Bindewerten, Dauer,
 * Zeilen und Fehler im {@link Protokoll}. Sie läuft immer auf
 * dem Faden der Sitzung; die laufende Anweisung lässt sich von außen abbrechen.</p>
 */
public final class Abfrage {

    /** Liest eine Zeile des Ergebnisses. */
    public interface Zeilenleser<T> {
        T lesen(ResultSet rs) throws SQLException;
    }

    /** Arbeitet mit einem vorbereiteten Aufruf (Parameter setzen, ausführen, lesen). */
    public interface Aufrufer<T> {
        T mit(CallableStatement cs) throws SQLException;
    }

    /** Liest nach einem Block (E2: Selbsttest) – implizite Ergebnisse mit {@code getMoreResults}. */
    public interface Blockleser<T> {
        T lesen(Statement st) throws SQLException;
    }

    /** Liest einen BLOB als Strom; {@code laenge} ist die Länge des LOBs. */
    public interface Stromleser<T> {
        T lesen(InputStream in, long laenge) throws IOException, SQLException;
    }

    private final Connection verbindung;
    private volatile Statement laufend;
    private volatile boolean stromLaeuft;
    private volatile boolean stromAbbruch;

    Abfrage(Connection verbindung) {
        this.verbindung = verbindung;
    }

    /** Eine Arbeit ohne Protokoll. */
    public interface Leise<T> {
        T tun() throws SQLException;
    }

    private int leise;

    /**
     * Führt {@code arbeit} aus, ohne gelungene Anweisungen ins Protokoll zu schreiben (Fehler
     * schon) – für das Nachlesen eines laufenden Ladelaufs, das alle 500 ms dieselben zwei
     * Abfragen stellt. Nur auf dem Faden der Abfrage.
     */
    public <T> T leise(Leise<T> arbeit) throws SQLException {
        leise++;
        try {
            return arbeit.tun();
        } finally {
            leise--;
        }
    }

    private int zeitlimit;

    /**
     * Führt {@code arbeit} aus; ein {@link #aufruf} darin, der länger als {@code sekunden} rechnet, wird abgebrochen
     * und wirft ORA-01013 (seit 0.13.0, für die Matrix: eine Methode, die hängt, soll die übrigen nicht aufhalten).
     */
    public <T> T begrenzt(int sekunden, Leise<T> arbeit) throws SQLException {
        int vorher = zeitlimit;
        zeitlimit = sekunden;
        try {
            return arbeit.tun();
        } finally {
            zeitlimit = vorher;
        }
    }

    private void gut(String sql, List<?> binde, long ms, long zeilen) {
        if (leise == 0) {
            Protokoll.sql(sql, binde, ms, zeilen, null);
        }
    }

    /** Alle Zeilen, gelesen mit {@code leser}. */
    public <T> List<T> liste(String sql, Zeilenleser<T> leser, Object... binde) throws SQLException {
        long t0 = System.nanoTime();
        List<T> aus = new ArrayList<>();
        try (PreparedStatement ps = verbindung.prepareStatement(sql)) {
            binden(ps, binde);
            laufend = ps;
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    aus.add(leser.lesen(rs));
                }
            }
            gut(sql, Arrays.asList(binde), ms(t0), aus.size());
            return aus;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /** Die erste Zeile oder {@code null}. */
    public <T> T erste(String sql, Zeilenleser<T> leser, Object... binde) throws SQLException {
        List<T> l = liste(sql, leser, binde);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Alle Zeilen als Arrays von {@code getObject}. */
    public List<Object[]> zeilen(String sql, Object... binde) throws SQLException {
        return liste(sql, rs -> {
            int n = rs.getMetaData().getColumnCount();
            Object[] z = new Object[n];
            for (int i = 0; i < n; i++) {
                z[i] = rs.getObject(i + 1);
            }
            return z;
        }, binde);
    }

    /** Erste Spalte der ersten Zeile als Zahl; 0, wenn es keine gibt oder sie NULL ist. */
    public long zahl(String sql, Object... binde) throws SQLException {
        Long w = erste(sql, rs -> {
            long v = rs.getLong(1);
            return rs.wasNull() ? null : v;
        }, binde);
        return w == null ? 0L : w;
    }

    /** Erste Spalte der ersten Zeile als Text oder {@code null}. */
    public String text(String sql, Object... binde) throws SQLException {
        return erste(sql, rs -> rs.getString(1), binde);
    }

    /** DML, DDL oder ein PL/SQL-Block; liefert die geänderten Zeilen (bei Blöcken 0). */
    public int ausfuehren(String sql, Object... binde) throws SQLException {
        long t0 = System.nanoTime();
        try (PreparedStatement ps = verbindung.prepareStatement(sql)) {
            binden(ps, binde);
            laufend = ps;
            int n = ps.executeUpdate();
            gut(sql, Arrays.asList(binde), ms(t0), Math.max(0, n));
            return n;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /**
     * Ein Aufruf mit OUT-Parametern ({@code BEGIN … END;} oder {@code {call …}}).
     *
     * @param protokollWerte die Werte, die im Protokoll als Bindewerte erscheinen
     */
    public <T> T aufruf(String sql, Aufrufer<T> aufrufer, Object... protokollWerte) throws SQLException {
        long t0 = System.nanoTime();
        try (CallableStatement cs = verbindung.prepareCall(sql)) {
            if (zeitlimit > 0) {
                cs.setQueryTimeout(zeitlimit);
            }
            laufend = cs;
            T t = aufrufer.mit(cs);
            gut(sql, Arrays.asList(protokollWerte), ms(t0), -1);
            return t;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(protokollWerte), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /**
     * Alle Zeilen des Zeigers, den eine Funktion der Datenbank liefert ({@code SYS_REFCURSOR}, seit F3).
     *
     * @param funktion der Aufruf mit Platzhaltern, z. B. {@code mdb_dashboard.groesste(?)}
     */
    public <T> List<T> zeiger(String funktion, Zeilenleser<T> leser, Object... binde) throws SQLException {
        String sql = "BEGIN ? := " + funktion + "; END;";
        long t0 = System.nanoTime();
        List<T> aus = new ArrayList<>();
        try (CallableStatement cs = verbindung.prepareCall(sql)) {
            cs.registerOutParameter(1, OracleTypes.CURSOR);
            for (int i = 0; i < binde.length; i++) {
                if (binde[i] == null) {
                    cs.setNull(i + 2, Types.VARCHAR);
                } else {
                    cs.setObject(i + 2, binde[i]);
                }
            }
            laufend = cs;
            cs.execute();
            try (ResultSet rs = (ResultSet) cs.getObject(1)) {
                rs.setFetchSize(200);
                while (rs.next()) {
                    aus.add(leser.lesen(rs));
                }
            }
            gut(sql, Arrays.asList(binde), ms(t0), aus.size());
            return aus;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /**
     * Ein PL/SQL-Block ohne Bindewerte als einfache Anweisung (ohne Escape-Verarbeitung, ohne
     * Platzhalter – ein {@code ?} in einem Text bleibt ein Zeichen); danach liest {@code leser}, etwa die
     * impliziten Ergebnisse aus {@code DBMS_SQL.RETURN_RESULT}. Im Protokoll steht der Block.
     */
    public <T> T block(String sql, Blockleser<T> leser) throws SQLException {
        long t0 = System.nanoTime();
        try (Statement st = verbindung.createStatement()) {
            st.setEscapeProcessing(false);
            laufend = st;
            st.execute(sql);
            T t = leser.lesen(st);
            gut(sql, List.of(), ms(t0), -1);
            return t;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, List.of(), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
        }
    }

    /**
     * Erste Spalte der ersten Zeile als BLOB-Strom (Entscheidung A2-4 A).
     * {@link #abbrechen()} beendet den Strom zwischen zwei Stücken mit einer
     * {@link CancellationException} – das wirkt sofort, unabhängig davon, wann die
     * Datenbank einen Abbruch bemerkt.
     *
     * @return was der Leser liefert, {@code null} ohne Zeile oder bei NULL
     */
    public <T> T blob(String sql, Stromleser<T> leser, Object... binde) throws SQLException {
        long t0 = System.nanoTime();
        long[] gelesen = {0};
        long laenge = -1;
        stromAbbruch = false;
        try (PreparedStatement ps = verbindung.prepareStatement(sql)) {
            binden(ps, binde);
            laufend = ps;
            T t = null;
            try (ResultSet rs = ps.executeQuery()) {
                laufend = null;
                if (rs.next()) {
                    Blob b = rs.getBlob(1);
                    if (b != null) {
                        laenge = b.length();
                        stromLaeuft = true;
                        try (InputStream in = new Wache(b.getBinaryStream(), gelesen)) {
                            t = leser.lesen(in, laenge);
                        } finally {
                            stromLaeuft = false;
                            freigeben(b);
                        }
                    }
                }
            }
            if (leise == 0) {
                Protokoll.sql(sql, Arrays.asList(binde), ms(t0), laenge < 0 ? 0 : 1, null,
                        laenge < 0 ? "kein Inhalt" : groesse(gelesen[0]));
            }
            return t;
        } catch (CancellationException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, null,
                    "abgebrochen nach " + groesse(gelesen[0]) + " von " + groesse(laenge));
            throw x;
        } catch (IOException x) {
            SQLException s = new SQLException("Lesen des LOBs gescheitert: " + x.getMessage(), x);
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, s);
            throw s;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
            stromLaeuft = false;
        }
    }

    /**
     * Erste Spalte der ersten Zeile als BFILE-Strom (seit D1): Die Datei liest der Datenbankdienst, das Studio
     * bekommt sie über die Verbindung – so sieht der Betrachter einen Verweis auch dann, wenn das Studio nicht auf
     * dem Rechner der Datenbank läuft. {@link #abbrechen()} wirkt wie bei {@link #blob}. Lässt sich die Datei nicht
     * öffnen (sie fehlt, dem Datenbankdienst fehlt das Leserecht), kommt die Meldung der Datenbank.
     *
     * @return was der Leser liefert, {@code null} ohne Zeile oder bei NULL
     */
    public <T> T bfile(String sql, Stromleser<T> leser, Object... binde) throws SQLException {
        long t0 = System.nanoTime();
        long[] gelesen = {0};
        long laenge = -1;
        stromAbbruch = false;
        try (PreparedStatement ps = verbindung.prepareStatement(sql)) {
            binden(ps, binde);
            laufend = ps;
            T t = null;
            try (ResultSet rs = ps.executeQuery()) {
                laufend = null;
                if (rs.next()) {
                    OracleBfile b = zeiger(rs);
                    if (b != null) {
                        b.openFile();
                        try {
                            laenge = b.length();
                            stromLaeuft = true;
                            try (InputStream in = new Wache(b.getBinaryStream(), gelesen)) {
                                t = leser.lesen(in, laenge);
                            }
                        } finally {
                            stromLaeuft = false;
                            try {
                                b.closeFile();
                            } catch (SQLException | RuntimeException zu) {
                                // der Zeiger verfällt ohnehin mit dem Ergebnis
                            }
                        }
                    }
                }
            }
            if (leise == 0) {
                Protokoll.sql(sql, Arrays.asList(binde), ms(t0), laenge < 0 ? 0 : 1, null,
                        laenge < 0 ? "kein Inhalt" : groesse(gelesen[0]) + " über BFILE");
            }
            return t;
        } catch (CancellationException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, null,
                    "abgebrochen nach " + groesse(gelesen[0]) + " von " + groesse(laenge));
            throw x;
        } catch (IOException x) {
            SQLException s = new SQLException("Lesen der Datei über BFILE gescheitert: " + x.getMessage(), x);
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, s);
            throw s;
        } catch (SQLException | RuntimeException x) {
            Protokoll.sql(sql, Arrays.asList(binde), ms(t0), -1, x);
            throw x;
        } finally {
            laufend = null;
            stromLaeuft = false;
        }
    }

    /** Der BFILE-Wert der ersten Spalte: beim Oracle-Treiber über dessen Ergebnis, sonst als Objekt. */
    private static OracleBfile zeiger(ResultSet rs) throws SQLException {
        if (rs.isWrapperFor(OracleResultSet.class)) {
            return rs.unwrap(OracleResultSet.class).getBfile(1);
        }
        Object o = rs.getObject(1);
        return o instanceof OracleBfile b ? b : null;
    }

    /** Meldet beim Hochladen, wie viel geschrieben ist. */
    public interface Fortschritt {
        void bei(long geschrieben, long gesamt);
    }

    /**
     * Lädt einen Strom in einen temporären BLOB der Sitzung (seit C2, zum Einlagern). {@link #abbrechen()} beendet
     * das Hochladen zwischen zwei Stücken mit einer {@link CancellationException}. Der Aufrufer übergibt den BLOB
     * einem Aufruf und gibt ihn danach mit {@link #freigeben(Blob)} frei.
     *
     * @param laenge   erwartete Länge für den Fortschritt, sonst -1
     * @param melder   bekommt nach jedem Stück den Stand, oder {@code null}
     * @param wofuer   steht im Protokoll, z. B. der Dateiname
     */
    public Blob hochladen(InputStream in, long laenge, Fortschritt melder, String wofuer) throws SQLException, IOException {
        long t0 = System.nanoTime();
        long geschrieben = 0;
        stromAbbruch = false;
        Blob b = verbindung.createBlob();
        try {
            stromLaeuft = true;
            try (java.io.OutputStream aus = b.setBinaryStream(1)) {
                byte[] puffer = new byte[1 << 20];
                int n;
                while ((n = in.read(puffer)) > 0) {
                    if (stromAbbruch) {
                        throw new CancellationException("Hochladen abgebrochen");
                    }
                    aus.write(puffer, 0, n);
                    geschrieben += n;
                    if (melder != null) {
                        melder.bei(geschrieben, laenge);
                    }
                }
            } finally {
                stromLaeuft = false;
            }
            if (leise == 0) {
                Protokoll.sql("-- hochgeladen: " + wofuer, List.of(), ms(t0), -1, null, groesse(geschrieben));
            }
            return b;
        } catch (CancellationException x) {
            freigeben(b);
            Protokoll.sql("-- hochladen: " + wofuer, List.of(), ms(t0), -1, null,
                    "abgebrochen nach " + groesse(geschrieben) + " von " + groesse(laenge));
            throw x;
        } catch (SQLException | IOException | RuntimeException x) {
            freigeben(b);
            Protokoll.sql("-- hochladen: " + wofuer, List.of(), ms(t0), -1, x);
            throw x;
        }
    }

    /** Gibt einen BLOB aus {@link #hochladen} frei. */
    public static void freigeben(Blob b) {
        try {
            b.free();
        } catch (SQLException | RuntimeException | AbstractMethodError x) {
            // der Locator verfällt ohnehin mit dem Ergebnis
        }
    }

    /** Größe lesbar, z. B. {@code 3,4 MB}. */
    static String groesse(long b) {
        if (b < 0) {
            return "?";
        }
        if (b < 1024) {
            return b + " Byte";
        }
        if (b < 1024 * 1024) {
            return String.format(Locale.GERMANY, "%.1f KB", b / 1024.0);
        }
        return String.format(Locale.GERMANY, "%.1f MB", b / 1048576.0);
    }

    /** Zählt gelesene Bytes und bricht zwischen zwei Stücken ab, wenn verlangt. */
    private final class Wache extends FilterInputStream {
        private final long[] gelesen;

        Wache(InputStream in, long[] gelesen) {
            super(in);
            this.gelesen = gelesen;
        }

        private void pruefen() {
            if (stromAbbruch) {
                throw new CancellationException("Lesen abgebrochen");
            }
        }

        @Override
        public int read() throws IOException {
            pruefen();
            int c = super.read();
            if (c >= 0) {
                gelesen[0]++;
            }
            return c;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            pruefen();
            int n = super.read(b, off, len);
            if (n > 0) {
                gelesen[0] += n;
            }
            return n;
        }
    }

    /** Die Verbindung selbst – nur für Fälle, die die Methoden oben nicht abdecken. */
    public Connection verbindung() {
        return verbindung;
    }

    /** Bricht die laufende Anweisung oder den laufenden Strom ab (von jedem Faden aus). */
    public boolean abbrechen() {
        if (stromLaeuft) {
            stromAbbruch = true;
            return true;
        }
        Statement s = laufend;
        if (s == null) {
            return false;
        }
        try {
            s.cancel();
            return true;
        } catch (SQLException x) {
            Protokoll.warnung("Abbrechen nicht möglich: " + Protokoll.kurz(x));
            return false;
        }
    }

    private static void binden(PreparedStatement ps, Object[] binde) throws SQLException {
        for (int i = 0; i < binde.length; i++) {
            if (binde[i] == null) {
                ps.setNull(i + 1, Types.VARCHAR);
            } else {
                ps.setObject(i + 1, binde[i]);
            }
        }
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
