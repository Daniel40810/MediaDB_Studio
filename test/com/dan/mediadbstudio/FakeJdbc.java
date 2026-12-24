package com.dan.mediadbstudio;

import com.dan.mediadbstudio.verbindung.Verbindungen;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Eine Stellvertreter-Datenbank für die Prüfläufe ohne Oracle: JDBC-Schnittstellen
 * als {@link Proxy}, Antworten nach Teilen des SQL-Textes. Sie merkt sich jede
 * Anweisung mit Bindewerten und Faden, zählt COMMIT und ROLLBACK und lässt eine
 * Anweisung mit {@code SLEEP} so lange warten, bis sie abgebrochen wird.
 *
 * <p>Die Vorgaben bilden das MediaDB nach dem Ladelauf 1 nach: 92 Medien, 82
 * analysiert (8 mit Warnung), 10 Fehler, 4 Dubletten.</p>
 */
final class FakeJdbc {

    /** Antwort auf eine Anweisung: Zeilen oder eine Ausnahme. */
    interface Antwort {
        List<Object[]> zeilen(String sql, List<Object> binde) throws SQLException;
    }

    /** Eine ausgeführte Anweisung. */
    record Anweisung(String sql, List<Object> binde, String faden) {
    }

    private final Map<String, Antwort> antworten = new LinkedHashMap<>();
    private final List<Anweisung> ausgefuehrt = Collections.synchronizedList(new ArrayList<>());
    private final List<Verbindung> verbindungen = Collections.synchronizedList(new ArrayList<>());
    private volatile SQLException verbindenScheitert;
    private volatile String dbaWert = "FALSE";
    private final AtomicInteger geoeffnet = new AtomicInteger();

    /** Zustand einer Verbindung. */
    static final class Verbindung {
        final String url;
        final Properties eigenschaften;
        final String passwortBeimOeffnen;
        volatile boolean autoCommit = true;
        volatile boolean zu;
        final AtomicInteger commits = new AtomicInteger();
        final AtomicInteger rollbacks = new AtomicInteger();
        volatile Map<String, Class<?>> typen = new HashMap<>();
        Connection proxy;

        Verbindung(String url, Properties e) {
            this.url = url;
            this.eigenschaften = new Properties();
            this.eigenschaften.putAll(e);
            this.passwortBeimOeffnen = e.getProperty("password");
            this.eigenschaften.remove("password");
        }
    }

    FakeJdbc() {
        mediadb();
    }

    /**
     * Setzt die Antworten des Schemas MEDIADB mit den Probedaten: eine angelegte Mediatabelle ERKLAERVIDEO
     * (40 Filme, 80 Fassungen als BFILE, 40 als BLOB, eine als URL), ein Entwurf FOTO, sechs Quellen.
     */
    FakeJdbc mediadb() {
        antworten.clear();
        antwort("FROM dual", (s, b) -> zeilen(new Object[] {new BigDecimal(1)}));
        antwort("SYS_CONTEXT('USERENV','CON_NAME')", (s, b) -> zeilen(new Object[] {"MEDIADB", "PDBORCL", dbaWert, "ORCL"}));
        antwort("CLIENT_PROGRAM_NAME", (s, b) -> zeilen(new Object[] {"MediaDB_Studio"}));
        antwort("mdb_info.version", (s, b) -> zeilen(new Object[] {Version.SCHEMA_ERWARTET, "A", "A3", Version.SCHEMA_STAND}));
        antwort("FROM mdb_v_quelle", (s, b) -> zeilen(
                quelle("VIDEOS_ORD", "LESEN", "ORD_Studio\\docs\\videos"), quelle("VIDEOS_CTX", "LESEN", "CTX_Studio\\docs\\videos"),
                quelle("VIDEOS_GEOTIFF", "LESEN", "GeoTiffReader\\docs\\videos"),
                quelle("VIDEOS_ORADEV", "LESEN", "Oracle_Developer\\docs\\videos"),
                quelle("MEDIEN", "SCHREIBEN", "MediaDB_Studio\\medien"),
                quelle("STANDBILDER", "LESEN", "MediaDB_Studio\\medien\\standbilder")));
        antwort("FROM mdb_mediatabelle", (s, b) -> zeilen(new Object[] {"ERKLAERVIDEO", "Erklärvideos", "ANGELEGT"},
                new Object[] {"FOTO", "Fotos", "ENTWURF"}));
        antwort("FROM ERKLAERVIDEO GROUP BY art", (s, b) -> zeilen(new Object[] {"FILM", new BigDecimal(40)}));
        antwort("FROM ERKLAERVIDEO_FASSUNG", (s, b) -> zeilen(new Object[] {"BFILE", new BigDecimal(80),
            new BigDecimal(1_346_571_264L)}, new Object[] {"BLOB", new BigDecimal(40), new BigDecimal(1_242_449L)},
                new Object[] {"URL", new BigDecimal(1), new BigDecimal(0)}));
        antwort("FROM mdb_ladelauf", (s, b) -> zeilen(new Object[] {new BigDecimal(1), "ERKLAERVIDEO", "FERTIG",
            "24.12.2026 21:42", new BigDecimal(8), new BigDecimal(40), new BigDecimal(0), new BigDecimal(0),
            new BigDecimal(0)}));
        antwort("FROM session_roles", (s, b) -> zeilen(new Object[] {new BigDecimal(1)}));
        antwort("ordx.ordx_info.version", (s, b) -> zeilen(new Object[] {"1.0.0"}));
        // Modul Mediatabellen (B2): Katalog mit Spalten, DDL und DDL-Protokoll
        antwort("mdb_tabellen.anzahl(name)", (s, b) -> zeilen(
                new Object[] {"ERKLAERVIDEO", "Erklärvideos", null, "ANGELEGT", new BigDecimal(40)},
                new Object[] {"FOTO", "Fotos", "Urlaubsbilder", "ENTWURF", new BigDecimal(0)}));
        antwort("FROM mdb_spalte s JOIN", (s, b) -> zeilen(
                spalte("ERKLAERVIDEO", "REIHE", "Reihe", "TEXT", 100, "J", null, 1, "ANGELEGT"),
                spalte("ERKLAERVIDEO", "STAFFEL", "Staffel", "TEXT", 50, "N", null, 2, "ANGELEGT"),
                spalte("ERKLAERVIDEO", "STAND", "Stand der App", "TEXT", 200, "N", null, 3, "ANGELEGT"),
                spalte("ERKLAERVIDEO", "ERSTELLT", "Erstellt am", "DATUM", null, "N", null, 4, "ANGELEGT"),
                spalte("FOTO", "ORT", "Aufnahmeort", "TEXT", 100, "N", null, 1, "ENTWURF"),
                spalte("FOTO", "STIMMUNG", "Stimmung", "AUSWAHL", null, "N", "ruhig|stürmisch", 2, "ENTWURF")));
        antwort("mdb_tabellen.ddl(", (s, b) -> zeilen(new Object[] {"CREATE TABLE " + String.valueOf(b.get(0))
            .toLowerCase(Locale.ROOT) + " (\n  medium_id NUMBER(10) NOT NULL\n);\n\n" + ("COMMENT ON TABLE "
            + String.valueOf(b.get(0)).toLowerCase(Locale.ROOT) + "_marke IS 'MediaDB: Sprungmarken (Kapitel, gesprochener"
            + " Text) zu den Medien einer Mediatabelle - eine lange Zeile, damit das Blatt auch quer rollt und noch"
            + " etwas weiter reicht als das Fenster breit ist';\n\n").repeat(40)}));
        antwort("FROM mdb_protokoll", (s, b) -> zeilen(new Object[] {"24.12.2026 21:42:46", "ANLEGEN", "OK",
            "CREATE TABLE erklaervideo (medium_id NUMBER(10) NOT NULL)", null}));
        antwort("FROM user_segments", (s, b) -> zeilen(new Object[] {"MEDIADB_DATA", new BigDecimal(20_971_520L)}));
        antwort("FROM user_ts_quotas", (s, b) -> zeilen(new Object[] {"MEDIADB_DATA", new BigDecimal(-1)}));
        return this;
    }

    private static Object[] spalte(String tabelle, String name, String titel, String art, Integer laenge, String pflicht,
            String auswahl, int position, String zustand) {
        return new Object[] {tabelle, name, titel, art, laenge == null ? null : new BigDecimal(laenge), pflicht, auswahl,
            new BigDecimal(position), zustand};
    }

    /** Eine Zeile aus {@code MDB_V_QUELLE} mit Zustand OK. */
    static Object[] quelle(String name, String art, String ordner) {
        return new Object[] {name, "Quelle " + name, art, "MEDIADB_" + name, "C:\\NetBeansProjects\\" + ordner, "OK|"};
    }

    static List<Object[]> zeilen(Object[]... z) {
        List<Object[]> l = new ArrayList<>();
        Collections.addAll(l, z);
        return l;
    }

    /** Antwort für SQL, das {@code teil} enthält (ohne Groß-/Kleinschreibung); spätere gehen vor. */
    FakeJdbc antwort(String teil, Antwort a) {
        String k = teil.toLowerCase(Locale.ROOT);
        antworten.remove(k);
        Map<String, Antwort> neu = new LinkedHashMap<>();
        neu.put(k, a);
        neu.putAll(antworten);
        antworten.clear();
        antworten.putAll(neu);
        return this;
    }

    /** Lässt eine Anweisung mit {@code teil} scheitern. */
    FakeJdbc scheitert(String teil, String meldung) {
        return antwort(teil, (s, b) -> {
            throw new SQLException(meldung);
        });
    }

    FakeJdbc dba(boolean ja) {
        dbaWert = ja ? "TRUE" : "FALSE";
        return this;
    }

    /** Das nächste Öffnen scheitert mit dieser Ausnahme ({@code null} = wieder erlauben). */
    FakeJdbc verbindenScheitert(SQLException x) {
        verbindenScheitert = x;
        return this;
    }

    Verbindungen.Fabrik fabrik() {
        return (url, e) -> {
            SQLException x = verbindenScheitert;
            if (x != null) {
                throw x;
            }
            Verbindung v = new Verbindung(url, e);
            v.proxy = proxy(Connection.class, new VerbindungsHandler(v));
            verbindungen.add(v);
            geoeffnet.incrementAndGet();
            return v.proxy;
        };
    }

    List<Anweisung> ausgefuehrt() {
        synchronized (ausgefuehrt) {
            return new ArrayList<>(ausgefuehrt);
        }
    }

    void vergessen() {
        ausgefuehrt.clear();
    }

    Verbindung letzte() {
        synchronized (verbindungen) {
            return verbindungen.isEmpty() ? null : verbindungen.get(verbindungen.size() - 1);
        }
    }

    int geoeffnet() {
        return geoeffnet.get();
    }

    /** Fäden, auf denen Anweisungen liefen, mit Anzahl. */
    Map<String, Integer> faeden() {
        Map<String, Integer> m = new TreeMap<>();
        for (Anweisung a : ausgefuehrt()) {
            m.merge(a.faden(), 1, Integer::sum);
        }
        return m;
    }

    // ------------------------------------------------------------------ Stellvertreter

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, InvocationHandler h) {
        return (T) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(), new Class<?>[] {typ}, h);
    }

    private static Object leer(Class<?> r) {
        if (r == boolean.class) {
            return false;
        }
        if (r == int.class) {
            return 0;
        }
        if (r == long.class) {
            return 0L;
        }
        if (r == double.class) {
            return 0d;
        }
        if (r == float.class) {
            return 0f;
        }
        if (r == short.class) {
            return (short) 0;
        }
        if (r == byte.class) {
            return (byte) 0;
        }
        return null;
    }

    private final class VerbindungsHandler implements InvocationHandler {
        private final Verbindung v;

        VerbindungsHandler(Verbindung v) {
            this.v = v;
        }

        @Override
        public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            switch (m.getName()) {
                case "setAutoCommit":
                    v.autoCommit = (Boolean) a[0];
                    return null;
                case "getAutoCommit":
                    return v.autoCommit;
                case "getTypeMap":
                    return new HashMap<>(v.typen);
                case "setTypeMap":
                    @SuppressWarnings("unchecked")
                    Map<String, Class<?>> t = (Map<String, Class<?>>) a[0];
                    v.typen = new HashMap<>(t);
                    return null;
                case "getMetaData":
                    return proxy(DatabaseMetaData.class, (q, mm, aa) -> {
                        switch (mm.getName()) {
                            case "getDatabaseProductVersion":
                                return "Oracle Database 21c Enterprise Edition Release 21.0.0.0.0 - Production\n"
                                        + "Version 21.3.0.0.0";
                            case "getDriverVersion":
                                return "23.26.2.0.0";
                            case "getConnection":
                                return v.proxy;
                            default:
                                return leer(mm.getReturnType());
                        }
                    });
                case "prepareStatement":
                    pruefeOffen();
                    return proxy(PreparedStatement.class, new AnweisungsHandler((String) a[0]));
                case "prepareCall":
                    pruefeOffen();
                    return proxy(CallableStatement.class, new AnweisungsHandler((String) a[0]));
                case "commit":
                    v.commits.incrementAndGet();
                    return null;
                case "rollback":
                    v.rollbacks.incrementAndGet();
                    return null;
                case "close":
                    v.zu = true;
                    return null;
                case "isClosed":
                    return v.zu;
                case "isValid":
                    return !v.zu;
                case "unwrap":
                    return null;
                case "isWrapperFor":
                    return false;
                case "toString":
                    return "FakeJdbc-Verbindung " + v.url;
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        }

        private void pruefeOffen() throws SQLException {
            if (v.zu) {
                throw new SQLException("Geschlossene Verbindung", "08003", 17008);
            }
        }
    }

    private final class AnweisungsHandler implements InvocationHandler {
        private final String sql;
        private final Map<Integer, Object> binde = new TreeMap<>();
        private final CountDownLatch abgebrochen = new CountDownLatch(1);

        AnweisungsHandler(String sql) {
            this.sql = sql;
        }

        @Override
        public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            String n = m.getName();
            if (n.startsWith("set") && a != null && a.length >= 2 && a[0] instanceof Integer) {
                binde.put((Integer) a[0], n.equals("setNull") ? null : a[1]);
                return null;
            }
            switch (n) {
                case "executeQuery":
                    return ergebnis(ausfuehren());
                case "executeUpdate":
                    ausfuehren();
                    return 0;
                case "execute":
                    ausfuehren();
                    return false;
                case "cancel":
                    abgebrochen.countDown();
                    return null;
                case "close":
                case "registerOutParameter":
                    return null;
                case "toString":
                    return "FakeJdbc-Anweisung " + sql;
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        }

        private List<Object[]> ausfuehren() throws SQLException {
            List<Object> b = new ArrayList<>(binde.values());
            ausgefuehrt.add(new Anweisung(sql, b, Thread.currentThread().getName()));
            String klein = sql.toLowerCase(Locale.ROOT);
            if (klein.contains("sleep")) {
                try {
                    if (abgebrochen.await(10, TimeUnit.SECONDS)) {
                        throw new SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert",
                                "72000", 1013);
                    }
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("unterbrochen", x);
                }
                return Collections.emptyList();
            }
            for (Map.Entry<String, Antwort> e : antworten.entrySet()) {
                if (klein.contains(e.getKey())) {
                    return e.getValue().zeilen(sql, b);
                }
            }
            if (klein.startsWith("select")) {
                throw new SQLException("ORA-00942: Tabelle oder View nicht vorhanden (FakeJdbc kennt: " + sql + ")");
            }
            return Collections.emptyList();
        }
    }

    private static ResultSet ergebnis(List<Object[]> zeilen) {
        int spalten = zeilen.isEmpty() ? 1 : zeilen.get(0).length;
        int[] pos = {-1};
        boolean[] warNull = {false};
        return proxy(ResultSet.class, (p, m, a) -> {
            switch (m.getName()) {
                case "next":
                    pos[0]++;
                    return pos[0] < zeilen.size();
                case "getObject": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o;
                }
                case "getString": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o == null ? null : o.toString();
                }
                case "getLong":
                case "getInt": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    long w = o == null ? 0L : ((Number) o).longValue();
                    return m.getName().equals("getInt") ? (Object) (int) w : (Object) w;
                }
                case "wasNull":
                    return warNull[0];
                case "getMetaData":
                    return proxy(ResultSetMetaData.class, (q, mm, aa) ->
                            "getColumnCount".equals(mm.getName()) ? spalten : leer(mm.getReturnType()));
                case "close":
                    return null;
                default:
                    return leer(m.getReturnType());
            }
        });
    }
}
