package com.dan.mediadbstudio.film;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import oracle.jdbc.OracleBfile;

/**
 * Antwortet dem Studio aus dem Mitschnitt statt aus der Datenbank. Was dort fehlt, steht am Ende in {@link #fehlt()}. Den
 * Inhalt der Fassungen holt er über {@link Inhalte} aus den Dateien, auf die der Katalog zeigt.
 */
final class Abspieler {

    /** Der Inhalt einer Fassung, {@code null}, wenn es ihn nicht gibt. */
    interface Inhalte {
        byte[] von(String tabelle, long fassungId) throws IOException;
    }

    private static final Pattern INHALT = Pattern.compile("SELECT (inhalt|zeiger) FROM (\\w+?)_fassung(_v)? WHERE fassung_id = \\?");

    private final Map<String, Map<String, Object>> antworten = new HashMap<>();
    private final Set<String> fehlt = new TreeSet<>();
    private final Inhalte inhalte;
    /** Was der Mitschnitt neben den Antworten notiert hat: Version der Datenbank, Treiber, Java, VLC. */
    private final Map<String, String> notizen = new HashMap<>();
    private BiFunction<String, List<Object>, Map<String, Object>> sonst = (sql, p) -> null;
    private java.io.ByteArrayOutputStream hochgeladen = new java.io.ByteArrayOutputStream();

    /** Steht dieselbe Frage in mehreren Dateien, gilt die Antwort aus der ersten. */
    Abspieler(Inhalte inhalte, File... dateien) throws IOException {
        this.inhalte = inhalte;
        for (File d : dateien) {
            lies(d);
        }
    }

    @SuppressWarnings("unchecked")
    private void lies(File datei) throws IOException {
        try (BufferedReader r = Files.newBufferedReader(datei.toPath(), StandardCharsets.UTF_8)) {
            for (String z = r.readLine(); z != null; z = r.readLine()) {
                Map<String, Object> m = (Map<String, Object>) Json.lies(z);
                if (m.get("text") instanceof String t) {
                    notizen.putIfAbsent((String) m.get("art"), t);
                } else if (m.get("sql") instanceof String sql && !"inhalt".equals(m.get("art"))) {
                    antworten.putIfAbsent(schluessel(sql, (List<Object>) m.get("p")), m);
                }
            }
        }
    }

    /** Eine Antwort ergänzen oder ersetzen. */
    synchronized void setze(String sql, List<Object> parameter, Map<String, Object> antwort) {
        antworten.put(schluessel(sql, parameter), antwort);
    }

    /** Wird gefragt, wenn eine Antwort nicht aufgezeichnet ist; liefert {@code null}, wenn auch sie keine hat. */
    void ergaenze(BiFunction<String, List<Object>, Map<String, Object>> quelle) {
        BiFunction<String, List<Object>, Map<String, Object>> davor = sonst;
        sonst = (sql, p) -> {
            Map<String, Object> r = davor.apply(sql, p);
            return r != null ? r : quelle.apply(sql, p);
        };
    }

    /** Was das Studio zuletzt als BLOB geschickt hat. */
    byte[] hochgeladen() {
        return hochgeladen.toByteArray();
    }

    /** Die aufgezeichnete Antwort auf eine Frage, die so beginnt und diese Parameter hat; {@code null}: beliebige. */
    synchronized Map<String, Object> antwort(String anfang, List<Object> parameter) {
        String a = anfang.replaceAll("\\s+", " ").trim();
        String p = parameter == null ? "" : " | " + Json.schreib(parameter);
        return antworten.entrySet().stream().filter(e -> e.getKey().startsWith(a) && e.getKey().endsWith(p)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Nicht aufgezeichnet: " + anfang)).getValue();
    }

    /** Eine Notiz des Mitschnitts, leer, wenn es sie nicht gibt. */
    String notiz(String art) {
        return notizen.getOrDefault(art, "");
    }

    synchronized Set<String> fehlt() {
        return new TreeSet<>(fehlt);
    }

    private static String schluessel(String sql, List<Object> parameter) {
        return sql.replaceAll("\\s+", " ").trim() + " | " + Json.schreib(parameter);
    }

    Connection verbindung() {
        return (Connection) Ergebnis.huelle(Connection.class, (m, a) -> switch (m.getName()) {
            case "createStatement" -> anweisung(Statement.class, null);
            case "prepareStatement" -> anweisung(PreparedStatement.class, (String) a[0]);
            case "prepareCall" -> anweisung(CallableStatement.class, (String) a[0]);
            case "isValid" -> true;
            case "createBlob" -> Ergebnis.huelle(Blob.class, (x, b) -> {
                if ("setBinaryStream".equals(x.getName())) {
                    hochgeladen = new java.io.ByteArrayOutputStream();
                    return hochgeladen;
                }
                return null;
            });
            case "getMetaData" -> Ergebnis.huelle(DatabaseMetaData.class, (x, b) -> switch (x.getName()) {
                case "getDatabaseProductVersion" -> notiz("version");
                case "getDriverVersion" -> notiz("treiber");
                default -> null;
            });
            default -> null;
        });
    }

    @SuppressWarnings("unchecked")
    private Object anweisung(Class<?> k, String vorbereitet) {
        Map<Integer, Object> ein = new TreeMap<>();
        Map<Integer, Integer> aus = new HashMap<>();
        Map<String, Object>[] antwort = new Map[] {null};
        boolean[] leer = {false};
        return Ergebnis.huelle(k, (m, a) -> {
            String n = m.getName();
            if (n.startsWith("set") && a != null && a.length >= 2 && a[0] instanceof Integer i) {
                ein.put(i, n.equals("setNull") ? null : a[1]);
                return null;
            }
            if (n.equals("registerOutParameter")) {
                aus.put((Integer) a[0], a[1] instanceof Integer t ? t : Types.VARCHAR);
                return null;
            }
            if (n.startsWith("execute")) {
                String sql = vorbereitet == null ? (String) a[0] : vorbereitet;
                Matcher inhalt = INHALT.matcher(sql);
                if (n.equals("executeQuery") && inhalt.matches()) {
                    return inhalt(inhalt.group(1), inhalt.group(2), ((Number) ein.get(1)).longValue());
                }
                Map<String, Object> r = finde(sql, Aufnahme.werte(ein));
                antwort[0] = r;
                if (r.get("fehler") instanceof Map<?, ?> f) {
                    throw new SQLException((String) f.get("text"), (String) f.get("status"), Ergebnis.zahl(f.get("nummer")).intValue());
                }
                return switch (n) {
                    case "executeQuery" -> Ergebnis.aus(r).alsResultSet();
                    case "execute" -> r.containsKey("spalten");
                    default -> anzahl(r);
                };
            }
            if (n.equals("wasNull")) {
                return leer[0];
            }
            if (n.startsWith("get") && a != null && a.length == 1 && a[0] instanceof Integer i && aus.containsKey(i)) {
                Object w = antwort[0].get("aus") instanceof Map<?, ?> x ? x.get(String.valueOf(i)) : null;
                if (w instanceof Map<?, ?> zeiger) {
                    return Ergebnis.aus((Map<String, Object>) zeiger).alsResultSet();
                }
                leer[0] = w == null;
                return Ergebnis.als(n.substring(3), w, aus.get(i));
            }
            return null;
        });
    }

    private static int anzahl(Map<String, Object> r) {
        return r.get("anzahl") == null ? 0 : Ergebnis.zahl(r.get("anzahl")).intValue();
    }

    /** Eine Zeile mit einem BLOB oder einem Zeiger auf eine Datei; das Studio liest daraus stückweise. */
    private ResultSet inhalt(String spalte, String tabelle, long fassungId) throws SQLException {
        byte[] b;
        try {
            b = inhalte.von(tabelle.toUpperCase(java.util.Locale.ROOT), fassungId);
        } catch (IOException e) {
            // eine Datei, die im Film fehlt, meldet sich wie bei der Datenbank
            Matcher ora = Pattern.compile("^ORA-(\\d+)").matcher(String.valueOf(e.getMessage()));
            throw ora.find() ? new SQLException(e.getMessage(), "99999", Integer.parseInt(ora.group(1))) : new SQLException("Inhalt nicht lesbar: " + e.getMessage(), e);
        }
        if (b == null) {
            synchronized (this) {
                fehlt.add("INHALT " + tabelle + " " + fassungId);
            }
        }
        Object lob = b == null ? null : Ergebnis.huelle("zeiger".equals(spalte) ? OracleBfile.class : Blob.class, (m, a) -> switch (m.getName()) {
            case "length" -> (long) b.length;
            case "getBinaryStream" -> new ByteArrayInputStream(b);
            case "getBytes" -> {
                int ab = (int) Math.min(b.length, ((Number) a[0]).longValue() - 1);
                yield Arrays.copyOfRange(b, ab, Math.min(b.length, ab + (Integer) a[1]));
            }
            case "fileExists", "isFileOpen" -> true;
            default -> null;
        });
        int[] zeile = {0};
        return (ResultSet) Ergebnis.huelle(ResultSet.class, (m, a) -> switch (m.getName()) {
            case "next" -> lob != null && zeile[0]++ == 0;
            case "getBlob", "getObject" -> lob;
            default -> null;
        });
    }

    private synchronized Map<String, Object> finde(String sql, List<Object> parameter) {
        String s = schluessel(sql, parameter);
        Map<String, Object> r = antworten.get(s);
        if (r != null) {
            return r;
        }
        r = sonst.apply(sql, parameter);
        if (r != null) {
            return r;
        }
        fehlt.add(s);
        if (!sql.stripLeading().regionMatches(true, 0, "SELECT", 0, 6)) {
            return new LinkedHashMap<>(Map.of("anzahl", 0));
        }
        Map<String, Object> leer = new LinkedHashMap<>();
        leer.put("spalten", new ArrayList<>());
        leer.put("zeilen", new ArrayList<>());
        return leer;
    }
}
