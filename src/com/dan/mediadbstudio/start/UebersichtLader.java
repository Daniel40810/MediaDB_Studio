package com.dan.mediadbstudio.start;

import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Abfrage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.sql.SQLException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Liest die {@link Uebersicht} in wenigen Anweisungen. Jeder Teil für sich:
 * Was fehlt (etwa das Schema), steht in {@link Uebersicht#probleme}; der Rest
 * wird trotzdem gelesen. Die Zahlen der Medien und Fassungen kommen je
 * angelegter Mediatabelle aus zwei Anweisungen.
 */
public final class UebersichtLader {

    /** Die Arten eines Mediums in der Reihenfolge der Anzeige. */
    public static final String[] ARTEN = {"FILM", "TON", "BILD", "DOKUMENT", "SONSTIGES"};
    /** Die Speicherarten einer Fassung. */
    public static final String[] SPEICHERARTEN = {"BFILE", "BLOB", "URL"};

    /** Namen aus dem Katalog gehen nur so in eine Anweisung. */
    private static final Pattern NAME = Pattern.compile("[A-Z][A-Z0-9_]{0,19}");

    private UebersichtLader() {
    }

    /** Läuft auf dem Faden der Sitzung. */
    public static Uebersicht laden(Abfrage a, Sitzung s) {
        long t0 = System.nanoTime();
        Uebersicht u = new Uebersicht();
        u.benutzer = s.benutzer();
        u.container = s.container();
        u.dba = s.dba();
        for (String art : ARTEN) {
            u.jeArt.put(art, 0L);
        }
        for (String art : SPEICHERARTEN) {
            u.jeSpeicherart.put(art, new Uebersicht.Fassungen(0, 0));
        }
        teil(u, "Schema", () -> {
            Object[] z = a.zeilen("SELECT mdb_info.version, mdb_info.stufe, mdb_info.teilstufe, mdb_info.stand FROM dual")
                    .get(0);
            u.schemaVersion = text(z[0]);
            u.schemaStufe = text(z[1]) + (z[2] == null ? "" : " (" + z[2] + ")");
            u.schemaStand = text(z[3]);
        });
        teil(u, "Quellen", () -> {
            // befund liefert Zustand und Hinweis aus einer Probe (seit Schema 0.3.1; vorher je eine Probe)
            for (Object[] z : a.zeilen("SELECT name, titel, art, verzeichnis, pfad, mdb_quellen.befund(name)"
                    + " FROM mdb_v_quelle ORDER BY quelle_id")) {
                String befund = text(z[5]) == null ? "" : text(z[5]);
                int strich = befund.indexOf('|');
                String hinweis = strich < 0 || strich == befund.length() - 1 ? null : befund.substring(strich + 1);
                u.quellen.add(new Uebersicht.Quelle(text(z[0]), text(z[1]), text(z[2]), text(z[3]), text(z[4]),
                        strich < 0 ? befund : befund.substring(0, strich), hinweis));
            }
        });
        teil(u, "Mediatabellen", () -> tabellen(a, u));
        teil(u, "Ladelauf", () -> lauf(a, u));
        teil(u, "Oracle Text", () -> u.ctxapp = a.zahl("SELECT COUNT(*) FROM session_roles WHERE role = 'CTXAPP'") > 0);
        try {
            u.ordxVersion = a.text("SELECT ordx.ordx_info.version FROM dual");
        } catch (SQLException | RuntimeException x) {
            u.ordxVersion = null;   // ORDX ist wahlweise: kein Problem, nur eine Zeile im Umgebungscheck
        }
        teil(u, "Platz", () -> platz(a, u));
        u.dauerMs = (System.nanoTime() - t0) / 1_000_000L;
        return u;
    }

    private interface Teil {
        void lesen() throws SQLException;
    }

    private static void teil(Uebersicht u, String name, Teil t) {
        try {
            t.lesen();
        } catch (SQLException | RuntimeException x) {
            u.probleme.add(name + ": " + Protokoll.kurz(x));
        }
    }

    private static void tabellen(Abfrage a, Uebersicht u) throws SQLException {
        List<Object[]> katalog = a.zeilen("SELECT name, titel, zustand FROM mdb_mediatabelle ORDER BY name");
        for (Object[] z : katalog) {
            String name = text(z[0]);
            long medien = 0;
            if ("ANGELEGT".equals(text(z[2])) && name != null && NAME.matcher(name).matches()) {
                for (Object[] m : a.zeilen("SELECT art, COUNT(*) FROM " + name + " GROUP BY art")) {
                    long n = lang(m[1]);
                    medien += n;
                    u.jeArt.merge(text(m[0]), n, Long::sum);
                }
                for (Object[] f : a.zeilen("SELECT speicherart, COUNT(*), NVL(SUM(bytes), 0) FROM " + name
                        + "_FASSUNG GROUP BY speicherart")) {
                    Uebersicht.Fassungen alt = u.fassungen(text(f[0]));
                    u.jeSpeicherart.put(text(f[0]), new Uebersicht.Fassungen(alt.anzahl() + lang(f[1]),
                            alt.bytes() + lang(f[2])));
                }
            }
            u.medien += medien;
            u.tabellen.add(new Uebersicht.Tabelle(name, text(z[1]), text(z[2]), medien));
        }
    }

    private static void lauf(Abfrage a, Uebersicht u) throws SQLException {
        List<Object[]> l = a.zeilen("SELECT lauf_id, tabelle, zustand, TO_CHAR(beginn, 'DD.MM.YYYY HH24:MI'),"
                + " ROUND((CAST(NVL(ende, SYSTIMESTAMP) AS DATE) - CAST(beginn AS DATE)) * 86400), NVL(geladen, 0),"
                + " NVL(aktualisiert, 0), NVL(unveraendert, 0), NVL(fehler, 0)"
                + " FROM mdb_ladelauf ORDER BY lauf_id DESC FETCH FIRST 1 ROW ONLY");
        if (l.isEmpty()) {
            return;
        }
        Object[] z = l.get(0);
        u.lauf = new Uebersicht.Ladelauf(lang(z[0]), text(z[1]), text(z[2]), text(z[3]), lang(z[4]), lang(z[5]),
                lang(z[6]), lang(z[7]), lang(z[8]));
    }

    private static void platz(Abfrage a, Uebersicht u) throws SQLException {
        for (Object[] z : a.zeilen("SELECT tablespace_name, SUM(bytes) FROM user_segments GROUP BY tablespace_name"
                + " ORDER BY 2 DESC")) {
            long b = lang(z[1]);
            u.jeTablespace.put(text(z[0]), b);
            u.belegtBytes += b;
        }
        for (Object[] z : a.zeilen("SELECT tablespace_name, max_bytes FROM user_ts_quotas ORDER BY 1")) {
            u.kontingent.put(text(z[0]), lang(z[1]));
        }
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    private static long lang(Object o) {
        return o instanceof Number ? ((Number) o).longValue() : 0L;
    }
}
