package com.dan.mediadbstudio;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Stufe A3 – Lader und Probedaten: Prüfung gegen die echte Datenbank, als MEDIADB.
 *
 * <ol>
 *   <li>Schema: Stand, Version, die Objekte des Laders; die Quelle STANDBILDER.</li>
 *   <li>Leser der Textdatei: {@code mdb_text} gegen einen zweiten Leser hier in Java, an je
 *       einer Textdatei aus den vier Videoordnern.</li>
 *   <li>Probedaten: die 40 Medien, 80 Fassungen und alle Kapitel in ERKLAERVIDEO gegen die
 *       vier {@code videos.json} (Entscheidung 9 zu Stufe A: Sollwert der Prüfklasse).</li>
 *   <li>Standbilder: die 40 BLOBs gegen die Dateien, jedes als Bild dekodiert.</li>
 *   <li>URL-Probe.</li>
 *   <li>Ladeprotokoll des letzten Laufs.</li>
 *   <li>Lader im Kleinen: eine eigene Mediatabelle A3CHECK mit Dateien im Ordner
 *       {@code medien} – laden, unverändert, geändert, Fehlerfälle, einlagern, verweisen.</li>
 *   <li>Nichts geblieben.</li>
 * </ol>
 *
 * <p>Voraussetzung: {@code db/install.sql} (als SYSTEM) und {@code db/laden.sql} (als MEDIADB)
 * sind gelaufen. Schritt 7 legt die Mediatabelle {@code A3CHECK} und einige Dateien
 * {@code medien/a3check_*} an und entfernt beides wieder. An ERKLAERVIDEO ändert der Lauf
 * nichts.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), anmelden als MEDIADB.
 * Protokoll: {@code docs/pruefung/a3_check.txt}.</p>
 */
public final class A3Check {

    private static final String PROTOKOLL = "a3_check.txt";
    private static final String T = "A3CHECK";
    private static final String URL_PROBE = "https://raw.githubusercontent.com/Daniel40810/MediaDB_Studio/main/"
            + "medien/standbilder/e01_ctx_rundgang.jpg";
    private static final Pattern KOPFNAME = Pattern.compile("[A-Z][A-Z0-9_]*");
    private static final Pattern ZEIT = Pattern.compile("\\d+:\\d\\d(:\\d\\d)?");

    private static final Map<String, String> ORDNER = new LinkedHashMap<>();

    static {
        ORDNER.put("VIDEOS_ORD", "../ORD_Studio/docs/videos");
        ORDNER.put("VIDEOS_CTX", "../CTX_Studio/docs/videos");
        ORDNER.put("VIDEOS_GEOTIFF", "../GeoTiffReader/docs/videos");
        ORDNER.put("VIDEOS_ORADEV", "../Oracle_Developer/docs/videos");
    }

    private final Pruefer p = new Pruefer("MediaDB_Studio · A3 Check – Lader und Probedaten");
    private Connection c;
    private String letzte;
    private boolean aktuell;
    private boolean geladen;

    public static void main(String[] args) {
        System.exit(new A3Check().laufen());
    }

    int laufen() {
        try {
            c = Anmeldung.verbinden(p, "MediaDB_Studio · A3 Check", "mediadb", "MEDIADB",
                    "Anmelden als MEDIADB. Der Lauf legt die Mediatabelle A3CHECK und Dateien<br>"
                            + "medien/a3check_* an und entfernt beides wieder.");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (c == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        try {
            c.setAutoCommit(false);
            schritt("1 Schema", this::schema);
            if (!aktuell) {
                p.info("abgebrochen – mit einem älteren Stand der Datenbank sagt der Rest nichts aus");
                return p.ende(PROTOKOLL);
            }
            schritt("2 Leser der Textdatei (mdb_text)", this::leser);
            if (geladen) {
                schritt("3 Probedaten gegen videos.json", this::probedaten);
                schritt("4 Standbilder als BLOB", this::standbilder);
                schritt("5 URL-Probe", this::url);
                schritt("6 Ladeprotokoll", this::ladeprotokoll);
            }
            String vorher = schnappschuss();
            schritt("7 Lader im Kleinen (A3CHECK)", this::imKleinen);
            p.abschnitt("8 Nichts geblieben");
            aufraeumen(false);
            p.gleich("Katalog, Objekte und Probedaten vorher = nachher", vorher, schnappschuss());
            String[] reste = new File("medien").list((d, n) -> n.startsWith("a3check_") || n.startsWith("mdb_probe_"));
            p.pruefe("keine Prüfdateien mehr im Ordner medien", reste != null && reste.length == 0,
                    reste == null ? "Ordner nicht lesbar" : Arrays.toString(reste));
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                aufraeumen(false);
                c.rollback();
                c.close();
            } catch (Exception ignoriert) {
                // Verbindung ist ohnehin weg
            }
        }
        return p.ende(PROTOKOLL);
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit dem nächsten Schritt
            }
        }
    }

    /** Entfernt A3CHECK, seine Ladeläufe und die Prüfdateien. */
    private void aufraeumen(boolean melden) throws Exception {
        if (!aktuell) {
            return;
        }
        c.rollback();
        for (String name : new String[] {T, T + "_E"}) {
            if (!"0".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = ?", name))) {
                rufe("BEGIN mdb_tabellen.entfernen(?, 'J'); END;", name);
                if (melden) {
                    p.info("Rest eines früheren Laufs entfernt: " + name);
                }
            }
        }
        aendere("DELETE FROM mdb_ladelauf WHERE tabelle LIKE 'A3CHECK%'");
        c.commit();
        File[] dateien = new File("medien").listFiles((d, n) -> n.startsWith("a3check_"));
        if (dateien != null) {
            for (File f : dateien) {
                Files.deleteIfExists(f.toPath());
            }
        }
    }

    private String schnappschuss() throws SQLException {
        return eins("SELECT COUNT(*) FROM mdb_mediatabelle") + " Mediatabellen · "
                + eins("SELECT COUNT(*) FROM user_objects") + " Objekte · "
                + eins("SELECT COUNT(*) FROM mdb_ladelauf") + " Ladeläufe"
                + (geladen ? " · " + eins("SELECT COUNT(*) FROM erklaervideo") + " Medien · "
                        + eins("SELECT COUNT(*) FROM erklaervideo_fassung") + " Fassungen · "
                        + eins("SELECT COUNT(*) FROM erklaervideo_marke") + " Marken" : "");
    }

    // ================================================================ 1 Schema

    private void schema() throws Exception {
        p.gleich("angemeldet als MEDIADB", "MEDIADB", eins("SELECT USER FROM dual"));
        aktuell = standAktuell();
        if (!aktuell) {
            return;
        }
        p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
        List<String> soll = new ArrayList<>(Arrays.asList("MDB_LADELAUF TABLE", "MDB_LADELAUF_BI TRIGGER",
                "MDB_LADELAUF_SEQ SEQUENCE", "MDB_LADEN PACKAGE", "MDB_LADEN PACKAGE BODY", "MDB_LADEZEILE TABLE",
                "MDB_LADEZEILE_BI TRIGGER", "MDB_LADEZEILE_SEQ SEQUENCE", "MDB_TEXT PACKAGE", "MDB_TEXT PACKAGE BODY"));
        int erwartet = soll.size();
        List<String> ungueltig = new ArrayList<>();
        for (String[] r : zeilen("SELECT object_name || ' ' || object_type, status FROM user_objects"
                + " WHERE object_type NOT IN ('INDEX', 'LOB')")) {
            soll.remove(r[0]);
            if (!"VALID".equals(r[1])) {
                ungueltig.add(r[0]);
            }
        }
        p.pruefe("alle " + erwartet + " Objekte des Laders sind da", soll.isEmpty(), soll.isEmpty() ? null : "es fehlen " + soll);
        p.pruefe("alle Objekte im Schema sind gültig", ungueltig.isEmpty(), ungueltig.isEmpty() ? null : "ungültig: " + ungueltig);
        for (String[] r : zeilen("SELECT name, type, line, text FROM user_errors ORDER BY name, type, sequence")) {
            p.info("    " + r[0] + " (" + r[1] + ") Zeile " + r[2] + ": " + r[3].trim());
        }
        String[] z = zeilen("SELECT mdb_quellen.zustand('STANDBILDER'), mdb_quellen.hinweis('STANDBILDER') FROM dual").get(0);
        p.pruefe("Quelle STANDBILDER: Zustand OK", "OK".equals(z[0]), "OK".equals(z[0]) ? z[1] : z[0] + " – " + z[1]);
        aufraeumen(true);
        geladen = "ANGELEGT".equals(eins("SELECT MAX(zustand) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"));
        if (!p.pruefe("Mediatabelle ERKLAERVIDEO ist angelegt", geladen, null)) {
            p.info("Die Probedaten fehlen: als MEDIADB @db/laden.sql ausführen. Die Schritte 3 bis 6 entfallen.");
        }
    }

    // ================================================================ 2 Leser

    private void leser() throws Exception {
        p.gleich("ms: 0:08, 1:07, 1:02:03, abc, 1:7, leer", "8000 · 67000 · 3723000 · null · null · null",
                eins("SELECT mdb_text.ms('0:08') || ' · ' || mdb_text.ms('1:07') || ' · ' || mdb_text.ms('1:02:03') || ' · '"
                        + " || NVL(TO_CHAR(mdb_text.ms('abc')), 'null') || ' · ' || NVL(TO_CHAR(mdb_text.ms('1:7')), 'null')"
                        + " || ' · ' || NVL(TO_CHAR(mdb_text.ms(NULL)), 'null') FROM dual"));
        for (Map.Entry<String, String> e : ORDNER.entrySet()) {
            File ordner = new File(e.getValue()).getCanonicalFile();
            File[] texte = ordner.listFiles((d, n) -> n.endsWith(".txt"));
            if (texte == null || texte.length == 0) {
                p.pruefe(e.getKey() + ": Textdatei im Ordner", false, ordner.getPath());
                continue;
            }
            Arrays.sort(texte);
            File datei = texte[texte.length / 2];
            Text hier = new Text(new String(Files.readAllBytes(datei.toPath()), StandardCharsets.UTF_8));

            List<String> koepfe = new ArrayList<>();
            for (String[] r : zeilen("SELECT name, wert FROM TABLE(mdb_text.koepfe(mdb_datei.text(?, ?)))", e.getKey(),
                    datei.getName())) {
                koepfe.add(r[0] + "=" + r[1]);
            }
            p.pruefe(e.getKey() + ": Kopfzeilen wie der Leser in Java", hier.koepfe.equals(koepfe),
                    datei.getName() + " · " + koepfe.size() + " Kopfzeilen" + unterschied(hier.koepfe, koepfe));

            List<String> teile = new ArrayList<>();
            for (String[] r : zeilen("SELECT name, zeilen FROM TABLE(mdb_text.abschnitte(mdb_datei.text(?, ?)))", e.getKey(),
                    datei.getName())) {
                teile.add(r[0] + "=" + r[1]);
            }
            p.pruefe(e.getKey() + ": Abschnitte und ihre Zeilenzahl", hier.teile.equals(teile),
                    String.valueOf(teile) + unterschied(hier.teile, teile));

            List<String> marken = new ArrayList<>();
            for (String[] r : zeilen("SELECT art, ab_ms, text FROM TABLE(mdb_text.marken(mdb_datei.text(?, ?)))", e.getKey(),
                    datei.getName())) {
                marken.add(r[0] + "|" + r[1] + "|" + r[2]);
            }
            p.pruefe(e.getKey() + ": Sprungmarken (Kapitel und gesprochener Text)", hier.marken.equals(marken),
                    marken.size() + " Marken" + unterschied(hier.marken, marken));

            p.gleich(e.getKey() + ": kopf('titel') und Abschnitt KURZBESCHREIBUNG",
                    hier.kopf("TITEL") + " · " + hier.abschnitt.get("KURZBESCHREIBUNG"),
                    eins("SELECT mdb_text.kopf(t, 'titel') || ' · ' || mdb_text.abschnitt(t, 'kurzbeschreibung')"
                            + " FROM (SELECT mdb_datei.text(?, ?) t FROM dual)", e.getKey(), datei.getName()));
        }
    }

    private static String unterschied(List<String> soll, List<String> ist) {
        if (soll.equals(ist)) {
            return "";
        }
        for (int i = 0; i < Math.max(soll.size(), ist.size()); i++) {
            String a = i < soll.size() ? soll.get(i) : "(fehlt)";
            String b = i < ist.size() ? ist.get(i) : "(fehlt)";
            if (!a.equals(b)) {
                return " – erste Abweichung an Stelle " + (i + 1) + ": Java „" + a + "“, Datenbank „" + b + "“";
            }
        }
        return "";
    }

    /** Der zweite Leser der Textdatei: so einfach wie möglich, unabhängig von {@code mdb_text} geschrieben. */
    private static final class Text {
        final List<String> koepfe = new ArrayList<>();
        final List<String> teile = new ArrayList<>();
        final List<String> marken = new ArrayList<>();
        final Map<String, String> abschnitt = new LinkedHashMap<>();
        int kapitel;
        int gesprochen;

        Text(String inhalt) {
            if (inhalt.startsWith("\uFEFF")) {
                inhalt = inhalt.substring(1);
            }
            String teil = null;
            int zeilen = 0;
            StringBuilder puffer = new StringBuilder();
            String[] offen = null;
            for (String roh : inhalt.split("\n", -1)) {
                String zeile = roh.replaceAll("[ \t\r]+$", "");
                if (zeile.startsWith("==") && zeile.endsWith("==") && zeile.length() > 4) {
                    offen = marke(offen);
                    schliesse(teil, zeilen, puffer);
                    teil = zeile.replaceAll("^=+", "").replaceAll("=+$", "").trim().toUpperCase(Locale.ROOT);
                    zeilen = 0;
                    puffer = new StringBuilder();
                    continue;
                }
                if (teil == null) {
                    int trenner = zeile.indexOf(':');
                    if (trenner > 0 && KOPFNAME.matcher(zeile.substring(0, trenner)).matches()) {
                        String wert = zeile.substring(trenner + 1).trim();
                        koepfe.add(zeile.substring(0, trenner) + "=" + (wert.isEmpty() ? "null" : wert));
                    }
                    continue;
                }
                puffer.append(zeile).append('\n');
                if (!zeile.isEmpty()) {
                    zeilen++;
                }
                String art = teil.equals("KAPITEL") ? "KAPITEL" : teil.equals("GESPROCHENER TEXT") ? "TEXT" : null;
                String kurz = zeile.trim();
                if (art == null || kurz.isEmpty()) {
                    continue;
                }
                int leer = kurz.indexOf(' ');
                if (leer > 0 && ZEIT.matcher(kurz.substring(0, leer)).matches()) {
                    offen = marke(offen);
                    offen = new String[] {art, String.valueOf(ms(kurz.substring(0, leer))), kurz.substring(leer + 1).trim()};
                    if (art.equals("KAPITEL")) {
                        kapitel++;
                    } else {
                        gesprochen++;
                    }
                } else if (offen != null) {
                    offen[2] = offen[2] + " " + kurz;
                }
            }
            marke(offen);
            schliesse(teil, zeilen, puffer);
        }

        private String[] marke(String[] offen) {
            if (offen != null) {
                marken.add(offen[0] + "|" + offen[1] + "|" + offen[2]);
            }
            return null;
        }

        private void schliesse(String teil, int zeilen, StringBuilder puffer) {
            if (teil != null) {
                teile.add(teil + "=" + zeilen);
                String text = puffer.toString().replaceAll("\n+$", "");
                abschnitt.put(teil, text.isEmpty() ? "" : text);
            }
        }

        String kopf(String name) {
            for (String k : koepfe) {
                if (k.startsWith(name + "=")) {
                    return k.substring(name.length() + 1);
                }
            }
            return null;
        }

        static long ms(String zeit) {
            String[] t = zeit.split(":");
            long s = 0;
            for (String x : t) {
                s = s * 60 + Long.parseLong(x);
            }
            return s * 1000;
        }
    }

    // ================================================================ 3 Probedaten

    private void probedaten() throws Exception {
        int kapitelSoll = 0;
        List<String> umgelagert = new ArrayList<>();
        for (Map.Entry<String, String> e : ORDNER.entrySet()) {
            String quelle = e.getKey();
            File ordner = new File(e.getValue()).getCanonicalFile();
            Map<String, Object> json = MiniJson.objekt(MiniJson.lies(
                    new String(Files.readAllBytes(new File(ordner, "videos.json").toPath()), StandardCharsets.UTF_8)));
            String reihe = (String) json.get("reihe");
            List<String> medien = new ArrayList<>();
            List<String> fassungen = new ArrayList<>();
            List<String> kapitel = new ArrayList<>();
            List<String> gesprochen = new ArrayList<>();
            int anzahl = 0;
            for (Object o : MiniJson.liste(json.get("videos"))) {
                Map<String, Object> v = MiniJson.objekt(o);
                Map<String, Object> film = MiniJson.objekt(v.get("video"));
                Map<String, Object> ohne = MiniJson.objekt(v.get("ohne_stimme"));
                Map<String, Object> text = MiniJson.objekt(v.get("beschreibung"));
                String kennung = quelle + "/" + v.get("id");
                anzahl++;
                List<String[]> zeile = zeilen("SELECT medium_id, titel, art, schlagworte, sprache, dauer_ms, reihe, staffel,"
                        + " stand, TO_CHAR(erstellt, 'YYYY-MM-DD'), text_quelle, text_datei, text_sha256,"
                        + " DBMS_LOB.GETLENGTH(text) FROM erklaervideo_v WHERE kennung = ?", kennung);
                if (zeile.isEmpty()) {
                    medien.add(kennung + " fehlt");
                    continue;
                }
                String[] m = zeile.get(0);
                StringBuilder worte = new StringBuilder();
                for (Object w : MiniJson.liste(v.get("schlagworte"))) {
                    worte.append(worte.length() == 0 ? "" : ", ").append(w);
                }
                vergleiche(medien, kennung, "Titel", v.get("titel"), m[1]);
                vergleiche(medien, kennung, "Art", "FILM", m[2]);
                vergleiche(medien, kennung, "Schlagworte", worte.toString(), m[3]);
                vergleiche(medien, kennung, "Sprache", v.get("sprache"), m[4]);
                long dauer = ((Number) v.get("dauer_ms")).longValue();
                if (m[5] == null || Math.abs(Long.parseLong(m[5]) - dauer) > 50) {
                    medien.add(kennung + " Dauer: soll " + dauer + " ± 50, ist " + m[5]);
                }
                vergleiche(medien, kennung, "Reihe", reihe, m[6]);
                vergleiche(medien, kennung, "Staffel", v.get("staffel"), m[7]);
                vergleiche(medien, kennung, "Stand", v.get("stand"), m[8]);
                vergleiche(medien, kennung, "Erstellt", v.get("erstellt"), m[9]);
                vergleiche(medien, kennung, "Quelle der Textdatei", quelle, m[10]);
                vergleiche(medien, kennung, "Textdatei", text.get("datei"), m[11]);
                vergleiche(medien, kennung, "SHA-256 der Textdatei", text.get("sha256"), m[12]);
                if (m[13] == null || Long.parseLong(m[13]) < 1000) {
                    medien.add(kennung + " Text: nur " + m[13] + " Zeichen");
                }

                // Nachgezogen am 25.12.2026: Seit F2 darf eine Fassung umgelagert sein. Dann gilt für sie nur noch, was
                // dabei bleibt – Typ, Größe und SHA-256; wo der Inhalt liegt, steht im Protokoll des Umlagerns.
                List<String> ist = new ArrayList<>();
                List<String> soll = new ArrayList<>(Arrays.asList(
                        "Original · J · video/mp4 · " + film.get("bytes") + " · " + film.get("sha256"),
                        "Ohne Stimme · N · video/mp4 · " + ohne.get("bytes") + " · " + ohne.get("sha256")));
                List<Object> dateien = Arrays.asList(film.get("datei"), ohne.get("datei"));
                for (String[] f : zeilen("SELECT f.bezeichnung, f.hauptfassung, f.mime, f.bytes, f.sha256, f.speicherart,"
                        + " f.quelle, f.datei, (SELECT COUNT(*) FROM mdb_umlagerung u WHERE u.tabelle = 'ERKLAERVIDEO' AND"
                        + " u.fassung_id = f.fassung_id AND u.ergebnis = 'OK') FROM erklaervideo_fassung_v f WHERE"
                        + " f.kennung = ? AND f.bezeichnung IN ('Original', 'Ohne Stimme') ORDER BY f.position", kennung)) {
                    int i = ist.size();
                    String was = String.join(" · ", f[0], f[1], f[2], f[3], f[4]);
                    if (!"0".equals(f[8])) {
                        umgelagert.add(kennung + " „" + f[0] + "“ " + f[5]);
                    } else {
                        was += " · " + f[5] + " · " + f[6] + " · " + f[7];
                        if (i < 2) {
                            soll.set(i, soll.get(i) + " · BFILE · " + quelle + " · " + dateien.get(i));
                        }
                    }
                    ist.add(was);
                }
                if (!soll.equals(ist)) {
                    fassungen.add(kennung + unterschied(soll, ist));
                }

                List<Object> kap = MiniJson.liste(v.get("kapitel"));
                kapitelSoll += kap.size();
                List<String[]> da = zeilen("SELECT ab_ms, text FROM erklaervideo_marke WHERE medium_id = ? AND art = 'KAPITEL'"
                        + " ORDER BY ab_ms, marke_id", m[0]);
                if (da.size() != kap.size()) {
                    kapitel.add(kennung + ": " + da.size() + " statt " + kap.size());
                } else {
                    for (int i = 0; i < kap.size(); i++) {
                        Map<String, Object> k = MiniJson.objekt(kap.get(i));
                        long ab = ((Number) k.get("ab_ms")).longValue();
                        if (Math.abs(Long.parseLong(da.get(i)[0]) - ab) >= 1000 || !String.valueOf(k.get("titel")).equals(da.get(i)[1])) {
                            kapitel.add(kennung + " Kapitel " + (i + 1) + ": soll " + ab + " " + k.get("titel") + ", ist "
                                    + da.get(i)[0] + " " + da.get(i)[1]);
                        }
                    }
                }

                Text hier = new Text(new String(Files.readAllBytes(new File(ordner, (String) text.get("datei")).toPath()),
                        StandardCharsets.UTF_8));
                String texte = eins("SELECT COUNT(*) FROM erklaervideo_marke WHERE medium_id = ? AND art = 'TEXT'", m[0]);
                if (hier.gesprochen == 0 || !String.valueOf(hier.gesprochen).equals(texte)) {
                    gesprochen.add(kennung + ": " + texte + " statt " + hier.gesprochen);
                }
            }
            p.pruefe(quelle + ": " + anzahl + " Medien wie videos.json (Titel, Schlagworte, Dauer, Reihe, Staffel, Stand,"
                    + " Datum, Textdatei mit SHA-256)", medien.isEmpty(), kurzliste(medien));
            p.pruefe(quelle + ": " + 2 * anzahl + " Filme – Datei, Größe und SHA-256 wie videos.json, als BFILE, wenn du sie"
                    + " nicht umgelagert hast",
                    fassungen.isEmpty(), kurzliste(fassungen));
            p.pruefe(quelle + ": Kapitel nach Zahl, Titel und Zeit (auf die Sekunde) wie videos.json", kapitel.isEmpty(),
                    kurzliste(kapitel));
            p.pruefe(quelle + ": Marken des gesprochenen Textes, je Folge so viele wie Zeilen in der Textdatei",
                    gesprochen.isEmpty(), kurzliste(gesprochen));
        }
        p.gleich("zusammen: Medien", "40", eins("SELECT COUNT(*) FROM erklaervideo"));
        p.gleich("zusammen: Fassungen je Speicherart, wie der Lader sie anlegte – Umgelagertes zählt mit seiner ersten",
                "80 BFILE, 40 BLOB, 1 URL", eins("SELECT LISTAGG(n || ' ' || art, ', ') WITHIN GROUP (ORDER BY art) FROM"
                        + " (SELECT NVL(u.von, f.speicherart) AS art, COUNT(*) AS n FROM erklaervideo_fassung f LEFT JOIN"
                        + " (SELECT fassung_id, MIN(von) KEEP (DENSE_RANK FIRST ORDER BY umlagerung_id) AS von FROM"
                        + " mdb_umlagerung WHERE tabelle = 'ERKLAERVIDEO' AND ergebnis = 'OK' GROUP BY fassung_id) u ON"
                        + " u.fassung_id = f.fassung_id GROUP BY NVL(u.von, f.speicherart))"));
        p.info("umgelagerte Filme: " + (umgelagert.isEmpty() ? "keine" : String.join(", ", umgelagert)));
        p.gleich("zusammen: Kapitel", String.valueOf(kapitelSoll),
                eins("SELECT COUNT(*) FROM erklaervideo_marke WHERE art = 'KAPITEL'"));
        p.info("Marken des gesprochenen Textes: " + eins("SELECT COUNT(*) FROM erklaervideo_marke WHERE art = 'TEXT'")
                + " · Laufzeit zusammen " + eins("SELECT ROUND(SUM(dauer_ms) / 1000) FROM erklaervideo") + " s");
        p.gleich("jedes Medium hat genau eine Hauptfassung", "40 · 40",
                eins("SELECT COUNT(*) || ' · ' || COUNT(DISTINCT medium_id) FROM erklaervideo_fassung WHERE hauptfassung = 'J'"));
    }

    private static void vergleiche(List<String> abweichungen, String kennung, String was, Object soll, String ist) {
        if (!String.valueOf(soll).equals(ist)) {
            abweichungen.add(kennung + " " + was + ": soll „" + soll + "“, ist „" + ist + "“");
        }
    }

    private static String kurzliste(List<String> abweichungen) {
        if (abweichungen.isEmpty()) {
            return null;
        }
        return abweichungen.size() + " Abweichungen, z. B. " + abweichungen.subList(0, Math.min(3, abweichungen.size()));
    }

    // ================================================================ 4 Standbilder

    private void standbilder() throws Exception {
        File ordner = new File("medien/standbilder").getCanonicalFile();
        List<String> abweichungen = new ArrayList<>();
        int anzahl = 0;
        long bytes = 0;
        try (PreparedStatement ps = c.prepareStatement("SELECT m.kennung, m.text_datei, f.bytes, f.sha256, f.mime,"
                + " f.dateiname, f.inhalt FROM erklaervideo m JOIN erklaervideo_fassung f ON f.medium_id = m.medium_id"
                + " WHERE f.bezeichnung = 'Standbild' AND f.speicherart = 'BLOB' ORDER BY m.kennung");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                anzahl++;
                String kennung = rs.getString(1);
                File datei = new File(ordner, rs.getString(2).replaceAll("\\.txt$", ".jpg"));
                byte[] inhalt = rs.getBytes(7);
                bytes += inhalt == null ? 0 : inhalt.length;
                if (!datei.isFile()) {
                    abweichungen.add(kennung + ": " + datei.getName() + " fehlt im Ordner");
                    continue;
                }
                String soll = sha(datei);
                if (inhalt == null || inhalt.length != datei.length() || rs.getLong(3) != datei.length()) {
                    abweichungen.add(kennung + ": Größe");
                } else if (!soll.equals(rs.getString(4)) || !soll.equals(sha(new ByteArrayInputStream(inhalt)))) {
                    abweichungen.add(kennung + ": SHA-256");
                } else if (!"image/jpeg".equals(rs.getString(5)) || !datei.getName().equals(rs.getString(6))) {
                    abweichungen.add(kennung + ": MIME-Typ oder Dateiname");
                } else {
                    BufferedImage bild = ImageIO.read(new ByteArrayInputStream(inhalt));
                    if (bild == null || bild.getWidth() != 640 || bild.getHeight() != 360) {
                        abweichungen.add(kennung + ": kein Bild mit 640 × 360");
                    }
                }
            }
        }
        p.gleich("Standbilder als BLOB", 40, anzahl);
        p.pruefe("jedes Standbild: Inhalt aus der Datenbank = Datei (Größe, SHA-256), als JPEG 640 × 360 dekodiert",
                abweichungen.isEmpty(), abweichungen.isEmpty()
                        ? String.format(Locale.GERMANY, "%.1f MB in der Datenbank", bytes / 1048576.0) : kurzliste(abweichungen));
    }

    // ================================================================ 5 URL-Probe

    private void url() throws Exception {
        p.gleich("eine Fassung als URL: Medium, Bezeichnung, Adresse, MIME-Typ, Dateiname, keine Quelle",
                "VIDEOS_CTX/E01 · Standbild im Netz · " + URL_PROBE + " · image/jpeg · e01_ctx_rundgang.jpg · leer",
                eins("SELECT LISTAGG(kennung || ' · ' || bezeichnung || ' · ' || url || ' · ' || mime || ' · ' || dateiname"
                        + " || ' · ' || NVL(quelle, 'leer'), ' | ') WITHIN GROUP (ORDER BY fassung_id)"
                        + " FROM erklaervideo_fassung_v WHERE speicherart = 'URL'"));
        try {
            HttpResponse<byte[]> antwort = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
                    .send(HttpRequest.newBuilder(URI.create(URL_PROBE)).timeout(Duration.ofSeconds(15)).GET().build(),
                            HttpResponse.BodyHandlers.ofByteArray());
            File datei = new File("medien/standbilder/e01_ctx_rundgang.jpg");
            if (antwort.statusCode() == 200) {
                p.info("Adresse erreichbar (HTTP 200, " + antwort.body().length + " Bytes) – "
                        + (sha(new ByteArrayInputStream(antwort.body())).equals(sha(datei)) ? "gleich dem Standbild im Ordner"
                                : "anders als das Standbild im Ordner"));
            } else {
                p.info("Adresse noch nicht erreichbar (HTTP " + antwort.statusCode()
                        + ") – das Standbild liegt erst nach dem Push im Repo");
            }
        } catch (Exception x) {
            p.info("Adresse von hier nicht abrufbar: " + x);
        }
    }

    // ================================================================ 6 Ladeprotokoll

    private void ladeprotokoll() throws Exception {
        List<String[]> l = zeilen("SELECT lauf_id, zustand, geladen, aktualisiert, unveraendert, fehler,"
                + " TO_CHAR(beginn, 'DD.MM.YYYY HH24:MI:SS'), ROUND((CAST(ende AS DATE) - CAST(beginn AS DATE)) * 86400)"
                + " FROM mdb_ladelauf WHERE tabelle = 'ERKLAERVIDEO' ORDER BY lauf_id DESC FETCH FIRST 1 ROWS ONLY");
        if (!p.pruefe("es gibt einen Ladelauf für ERKLAERVIDEO", !l.isEmpty(), null)) {
            return;
        }
        String[] z = l.get(0);
        p.info("letzter Lauf " + z[0] + " vom " + z[6] + ", " + z[7] + " s: " + z[2] + " geladen, " + z[3]
                + " aktualisiert, " + z[4] + " unverändert, " + z[5] + " Fehler");
        p.gleich("letzter Lauf ist beendet und ohne Fehler", "FERTIG · 0", z[1] + " · " + z[5]);
        p.gleich("letzter Lauf: 40 Dateien", 40L, Long.parseLong(z[2]) + Long.parseLong(z[3]) + Long.parseLong(z[4]));
        p.gleich("je Datei eine Zeile im Protokoll, jede mit Kennung, 2 bis 4 Fassungen und Marken", "40 · 40",
                eins("SELECT COUNT(*) || ' · ' || COUNT(CASE WHEN kennung IS NOT NULL AND fassungen IN (2, 3, 4)"
                        + " AND marken > 0 THEN 1 END) FROM mdb_ladezeile WHERE lauf_id = ?", z[0]));
        p.gleich("Hinweis des Laders: die Kopfzeile FORMAT hat keine Spalte", "Kopfzeilen ohne Spalte: FORMAT",
                eins("SELECT LISTAGG(hinweis, ' | ') WITHIN GROUP (ORDER BY hinweis) FROM (SELECT DISTINCT hinweis"
                        + " FROM mdb_ladezeile WHERE lauf_id = ?)", z[0]));
    }

    // ================================================================ 7 Lader im Kleinen

    private void imKleinen() throws Exception {
        File medien = new File("medien").getCanonicalFile();
        File[] bilder = new File(medien, "standbilder").listFiles((d, n) -> n.endsWith(".jpg"));
        if (bilder == null || bilder.length < 2) {
            p.pruefe("zwei Standbilder als Vorlage", false, medien.getPath());
            return;
        }
        Arrays.sort(bilder);
        File eins = new File(medien, "a3check_bild.jpg");
        File zwei = new File(medien, "a3check_zwei.jpg");
        Files.copy(bilder[0].toPath(), eins.toPath(), StandardCopyOption.REPLACE_EXISTING);
        Files.copy(bilder[1].toPath(), zwei.toPath(), StandardCopyOption.REPLACE_EXISTING);
        // erste Fassung der Textdatei: mit BOM und CRLF, Zahl mit Komma, Datum deutsch, Fortsetzungszeile
        schreibe(new File(medien, "a3check_eins.txt"), "\uFEFF" + String.join("\r\n", "KENNUNG: P1", "TITEL: Prüfmedium Größe",
                "SCHLAGWORTE: Probe, Größe, Maß", "SPRACHE: de", "DAUER: 1:05", "DATEI: a3check_bild.jpg",
                "DATEI_ZWEITE_ANSICHT: a3check_zwei.jpg", "ORT: Am Hafen", "WERTUNG: 4,5", "AUFGENOMMEN: 24.12.2026",
                "GEPRUEFT: ja", "UNBEKANNT: wird gemeldet", "", "== KURZBESCHREIBUNG ==", "Eine Probe für den Lader.", "",
                "== KAPITEL ==", "0:00  Anfang", "0:30  Mitte", "", "== GESPROCHENER TEXT ==", "0:01  Erster Satz,",
                "      der weitergeht.", "1:02:03  Später Satz.", ""));

        rufe("BEGIN mdb_tabellen.entwerfen(?, 'Prüftabelle für A3'); END;", T);
        rufe("BEGIN mdb_tabellen.spalte(?, 'ORT', 'Ort', 'TEXT', 100); END;", T);
        rufe("BEGIN mdb_tabellen.spalte(?, 'WERTUNG', 'Wertung', 'ZAHL'); END;", T);
        rufe("BEGIN mdb_tabellen.spalte(?, 'AUFGENOMMEN', 'Aufgenommen am', 'DATUM'); END;", T);
        rufe("BEGIN mdb_tabellen.spalte(?, 'GEPRUEFT', 'Geprüft', 'JANEIN'); END;", T);
        rufe("BEGIN mdb_tabellen.anlegen(?); END;", T);

        p.gleich("medium: erstes Laden", "GELADEN", lade("a3check_eins.txt"));
        p.gleich("Medium: Kennung, Titel, Art, Schlagworte, Sprache, Dauer aus DAUER",
                "MEDIEN/P1 · Prüfmedium Größe · BILD · Probe, Größe, Maß · de · 65000",
                eins("SELECT kennung || ' · ' || titel || ' · ' || art || ' · ' || schlagworte || ' · ' || sprache || ' · '"
                        + " || dauer_ms FROM a3check"));
        p.gleich("eigene Spalten: Text, Zahl mit Komma, deutsches Datum, Ja", "Am Hafen · 4.5 · 2026-12-24 · J",
                eins("SELECT ort || ' · ' || TO_CHAR(wertung, 'FM990D0', 'NLS_NUMERIC_CHARACTERS=''. ''') || ' · '"
                        + " || TO_CHAR(aufgenommen, 'YYYY-MM-DD') || ' · ' || geprueft FROM a3check"));
        p.gleich("Beschreibung: Quelle, Datei, SHA-256 wie die Datei; der Text beginnt (hinter einem BOM) mit KENNUNG",
                "MEDIEN · a3check_eins.txt · " + sha(new File(medien, "a3check_eins.txt")) + " · KENNUNG: P1",
                eins("SELECT text_quelle || ' · ' || text_datei || ' · ' || text_sha256 || ' · '"
                        + " || SUBSTR(LTRIM(DBMS_LOB.SUBSTR(text, 20, 1), UNISTR('\\FEFF')), 1, 11) FROM a3check_v"));
        p.gleich("Fassungen aus DATEI und DATEI_ZWEITE_ANSICHT",
                "Original J BFILE a3check_bild.jpg image/jpeg " + eins.length() + " " + sha(eins)
                        + " | Zweite Ansicht N BFILE a3check_zwei.jpg image/jpeg " + zwei.length() + " " + sha(zwei),
                eins("SELECT LISTAGG(bezeichnung || ' ' || hauptfassung || ' ' || speicherart || ' ' || datei || ' ' || mime"
                        + " || ' ' || bytes || ' ' || sha256, ' | ') WITHIN GROUP (ORDER BY position) FROM a3check_fassung"));
        String marken = "SELECT LISTAGG(art || ' ' || ab_ms || ' ' || text, ' | ') WITHIN GROUP (ORDER BY art, ab_ms)"
                + " FROM a3check_marke";
        p.gleich("Marken: Kapitel, Fortsetzungszeile, Zeit mit Stunden",
                "KAPITEL 0 Anfang | KAPITEL 30000 Mitte | TEXT 1000 Erster Satz, der weitergeht. | TEXT 3723000 Später Satz.",
                eins(marken));

        p.gleich("medium: noch einmal, Textdatei unverändert", "UNVERAENDERT", lade("a3check_eins.txt"));
        schreibe(new File(medien, "a3check_eins.txt"), String.join("\n", "KENNUNG: P1", "TITEL: Prüfmedium, geändert",
                "DATEI: a3check_bild.jpg", "DATEI_ZWEITE_ANSICHT: a3check_zwei.jpg", "WERTUNG: 5", "GEPRUEFT: N",
                "UNBEKANNT: wird gemeldet", "KAMERA: auch", "",
                "== KAPITEL ==", "0:00  Anfang", "0:30  Mitte", "0:50  Schluss", ""));
        p.gleich("medium: nach Änderung der Textdatei", "AKTUALISIERT", lade("a3check_eins.txt"));
        p.gleich("geändertes Medium: Titel neu, Felder ohne Kopfzeile leer, Marken ersetzt, Fassungen geblieben",
                "1 · Prüfmedium, geändert · leer · 5 · N · KAPITEL 0 Anfang | KAPITEL 30000 Mitte | KAPITEL 50000 Schluss · 2",
                eins("SELECT (SELECT COUNT(*) FROM a3check) || ' · ' || titel || ' · ' || NVL(ort, 'leer') || ' · ' || wertung"
                        + " || ' · ' || geprueft || ' · ' || (" + marken + ") || ' · ' || fassungen FROM a3check_v"));
        c.commit();

        // ein Ladelauf mit Fehlern: jede Datei bekommt ihre Zeile, der Lauf geht weiter
        schreibe(new File(medien, "a3check_ohne_datei.txt"), "KENNUNG: P2\nTITEL: Fassung fehlt\nDATEI: a3check_gibt_es_nicht.jpg\n");
        schreibe(new File(medien, "a3check_falsche_zahl.txt"), "KENNUNG: P3\nTITEL: Zahl falsch\nWERTUNG: sehr gut\n");
        schreibe(new File(medien, "a3check_falsches_datum.txt"), "KENNUNG: P4\nTITEL: Datum falsch\nAUFGENOMMEN: gestern\n");
        schreibe(new File(medien, "a3check_ohne_kopf.txt"), "Nur Text, keine Kopfzeilen.\n");
        schreibe(new File(medien, "a3check_ohne_kennung.txt"), "TITEL: Ohne Kennung\n");
        String lauf = rufeF(Types.NUMERIC, "BEGIN ? := mdb_laden.lauf_beginnen(?, 'A3Check'); END;", T);
        for (String datei : new String[] {"a3check_eins.txt", "a3check_fehlt.txt", "a3check_ohne_datei.txt",
                "a3check_falsche_zahl.txt", "a3check_falsches_datum.txt", "a3check_ohne_kopf.txt", "a3check_ohne_kennung.txt"}) {
            rufe("BEGIN mdb_laden.lade(?, 'MEDIEN', ?); END;", lauf, datei);
        }
        rufe("BEGIN mdb_laden.lade(?, 'GIBTSNICHT', 'a3check_eins.txt'); END;", lauf);
        rufe("BEGIN mdb_laden.lauf_beenden(?); END;", lauf);
        p.gleich("Ladelauf: Zustand und Zahlen (geladen, aktualisiert, unverändert, Fehler)", "FERTIG · 1 · 0 · 1 · 6",
                eins("SELECT zustand || ' · ' || geladen || ' · ' || aktualisiert || ' · ' || unveraendert || ' · ' || fehler"
                        + " FROM mdb_ladelauf WHERE lauf_id = ?", lauf));
        p.gleich("Ladezeilen: Ergebnis je Datei mit der Fehlernummer",
                "a3check_eins.txt UNVERAENDERT | a3check_fehlt.txt FEHLER ORA-20904 | a3check_ohne_datei.txt FEHLER ORA-20923"
                        + " | a3check_falsche_zahl.txt FEHLER ORA-20922 | a3check_falsches_datum.txt FEHLER ORA-20922"
                        + " | a3check_ohne_kopf.txt FEHLER ORA-20921 | a3check_ohne_kennung.txt GELADEN"
                        + " | a3check_eins.txt FEHLER ORA-20901",
                eins("SELECT LISTAGG(datei || ' ' || ergebnis || NVL2(meldung, ' ' || SUBSTR(meldung, 1, 9), ''), ' | ')"
                        + " WITHIN GROUP (ORDER BY zeile_id) FROM mdb_ladezeile WHERE lauf_id = ?", lauf));
        p.gleich("gescheiterte Dateien hinterlassen kein Medium; ohne KENNUNG zählt der Dateiname",
                "MEDIEN/P1, MEDIEN/a3check_ohne_kennung",
                eins("SELECT LISTAGG(kennung, ', ') WITHIN GROUP (ORDER BY medium_id) FROM a3check"));
        p.gleich("Hinweis im Protokoll: Kopfzeilen, zu denen es keine Spalte gibt",
                "Kopfzeilen ohne Spalte: KAMERA, UNBEKANNT",
                eins("SELECT MAX(hinweis) FROM mdb_ladezeile WHERE lauf_id = ? AND ergebnis <> 'FEHLER'", lauf));
        p.pruefe("lade in einen beendeten Lauf: ORA-20920",
                scheitert(20920, "BEGIN mdb_laden.lade(" + lauf + ", 'MEDIEN', 'a3check_eins.txt'); END;"), letzte);
        p.pruefe("lade in einen unbekannten Lauf: ORA-20920",
                scheitert(20920, "BEGIN mdb_laden.lade(-1, 'MEDIEN', 'a3check_eins.txt'); END;"), letzte);
        p.pruefe("medium in eine unbekannte Mediatabelle: ORA-20910", scheitert(20910,
                "DECLARE x VARCHAR2(20); BEGIN x := mdb_laden.medium('GIBTSNICHT', 'MEDIEN', 'a3check_eins.txt'); END;"), letzte);
        rufe("BEGIN mdb_tabellen.entwerfen(?, 'nur ein Entwurf'); END;", T + "_E");
        p.pruefe("medium in einen Entwurf: ORA-20912", scheitert(20912,
                "DECLARE x VARCHAR2(20); BEGIN x := mdb_laden.medium('A3CHECK_E', 'MEDIEN', 'a3check_eins.txt'); END;"), letzte);
        p.pruefe("medium mit Fehler wirft und ändert nichts: ORA-20923", scheitert(20923,
                "DECLARE x VARCHAR2(20); BEGIN x := mdb_laden.medium('A3CHECK', 'MEDIEN', 'a3check_ohne_datei.txt'); END;")
                && "2".equals(eins("SELECT COUNT(*) FROM a3check")), letzte);

        // einlagern und verweisen
        String einlagern = "BEGIN ? := mdb_laden.einlagern(?, 'MEDIEN/P1', ?, ?, ?); END;";
        p.gleich("einlagern: neue Fassung als BLOB", "GELADEN",
                rufeF(Types.VARCHAR, einlagern, T, "Standbild", "STANDBILDER", bilder[0].getName()));
        p.gleich("einlagern: dieselbe Datei noch einmal", "UNVERAENDERT",
                rufeF(Types.VARCHAR, einlagern, T, "Standbild", "STANDBILDER", bilder[0].getName()));
        p.gleich("einlagern: andere Datei unter derselben Bezeichnung", "AKTUALISIERT",
                rufeF(Types.VARCHAR, einlagern, T, "Standbild", "STANDBILDER", bilder[1].getName()));
        p.gleich("eingelagerte Fassung: BLOB mit Größe und SHA-256 der Datei",
                "BLOB · " + bilder[1].getName() + " · image/jpeg · " + bilder[1].length() + " · " + bilder[1].length() + " · "
                        + sha(bilder[1]) + " · leer",
                eins("SELECT speicherart || ' · ' || dateiname || ' · ' || mime || ' · ' || bytes || ' · '"
                        + " || DBMS_LOB.GETLENGTH(inhalt) || ' · ' || sha256 || ' · ' || NVL(TO_CHAR(quelle_id), 'leer')"
                        + " FROM a3check_fassung WHERE bezeichnung = 'Standbild'"));
        p.gleich("einlagern über eine BFILE-Fassung: aus dem Verweis wird der Inhalt (Baustein fürs Umlagern)", "AKTUALISIERT",
                rufeF(Types.VARCHAR, einlagern, T, "Zweite Ansicht", "MEDIEN", "a3check_zwei.jpg"));
        p.gleich("umgelagerte Fassung: BLOB, kein Verweis mehr, SHA-256 gleich",
                "BLOB · leer · leer · " + zwei.length() + " · " + sha(zwei),
                eins("SELECT speicherart || ' · ' || NVL(TO_CHAR(quelle_id), 'leer') || ' · ' || NVL(datei, 'leer') || ' · '"
                        + " || DBMS_LOB.GETLENGTH(inhalt) || ' · ' || sha256 FROM a3check_fassung"
                        + " WHERE bezeichnung = 'Zweite Ansicht'"));
        // der Lader lässt eine umgelagerte Fassung in Ruhe, auch wenn sich die Textdatei ändert
        schreibe(new File(medien, "a3check_eins.txt"), String.join("\n", "KENNUNG: P1", "TITEL: Prüfmedium, dritte Fassung",
                "DATEI: a3check_bild.jpg", "DATEI_ZWEITE_ANSICHT: a3check_zwei.jpg", ""));
        p.gleich("medium: Textdatei noch einmal geändert", "AKTUALISIERT", lade("a3check_eins.txt"));
        p.gleich("danach: Original weiter BFILE, die umgelagerte Fassung und das Standbild weiter BLOB",
                "Original BFILE | Zweite Ansicht BLOB | Standbild BLOB",
                eins("SELECT LISTAGG(bezeichnung || ' ' || speicherart, ' | ') WITHIN GROUP (ORDER BY position, fassung_id)"
                        + " FROM a3check_fassung"));
        p.pruefe("einlagern für ein unbekanntes Medium: ORA-20924", scheitert(20924, "DECLARE x VARCHAR2(20); BEGIN"
                + " x := mdb_laden.einlagern('A3CHECK', 'MEDIEN/P9', 'Standbild', 'MEDIEN', 'a3check_zwei.jpg'); END;"), letzte);
        p.pruefe("einlagern einer Datei, die es nicht gibt: ORA-20904", scheitert(20904, "DECLARE x VARCHAR2(20); BEGIN"
                + " x := mdb_laden.einlagern('A3CHECK', 'MEDIEN/P1', 'Standbild', 'MEDIEN', 'a3check_gibt_es_nicht.jpg'); END;"),
                letzte);
        p.pruefe("einlagern ohne Bezeichnung: ORA-20925", scheitert(20925, "DECLARE x VARCHAR2(20); BEGIN"
                + " x := mdb_laden.einlagern('A3CHECK', 'MEDIEN/P1', ' ', 'MEDIEN', 'a3check_zwei.jpg'); END;"), letzte);

        String verweisen = "BEGIN ? := mdb_laden.verweisen(?, 'MEDIEN/P1', 'im Netz', ?); END;";
        p.gleich("verweisen: neue Fassung als URL", "GELADEN",
                rufeF(Types.VARCHAR, verweisen, T, "https://example.org/bilder/hafen.png?groesse=klein"));
        p.gleich("verweisen: dieselbe Adresse noch einmal", "UNVERAENDERT",
                rufeF(Types.VARCHAR, verweisen, T, "https://example.org/bilder/hafen.png?groesse=klein"));
        p.gleich("URL-Fassung: Dateiname und MIME-Typ aus der Adresse", "URL · hafen.png · image/png · leer · leer",
                eins("SELECT speicherart || ' · ' || dateiname || ' · ' || mime || ' · ' || NVL(TO_CHAR(bytes), 'leer') || ' · '"
                        + " || NVL(sha256, 'leer') FROM a3check_fassung WHERE bezeichnung = 'im Netz'"));
        p.pruefe("verweisen mit ftp://: ORA-20925", scheitert(20925, "DECLARE x VARCHAR2(20); BEGIN"
                + " x := mdb_laden.verweisen('A3CHECK', 'MEDIEN/P1', 'im Netz', 'ftp://example.org/x.png'); END;"), letzte);
        p.pruefe("verweisen mit Leerzeichen in der Adresse: ORA-20925", scheitert(20925, "DECLARE x VARCHAR2(20); BEGIN"
                + " x := mdb_laden.verweisen('A3CHECK', 'MEDIEN/P1', 'im Netz', 'https://example.org/mein bild.png'); END;"),
                letzte);
        c.commit();

        p.gleich("MIME-Typ und Art nach der Endung", "video/mp4 · TON · DOKUMENT · BILD · application/octet-stream · SONSTIGES",
                eins("SELECT mdb_laden.mime('Film.MP4') || ' · ' || mdb_laden.art('a.mp3') || ' · ' || mdb_laden.art('x.pdf')"
                        + " || ' · ' || mdb_laden.art('https://example.org/a.b/c.png?x=1.txt') || ' · ' || mdb_laden.mime('ohne')"
                        + " || ' · ' || mdb_laden.art('ohne') FROM dual"));
        p.pruefe("eine Quelle, auf die Medien verweisen, lässt sich nicht austragen: ORA-20908",
                scheitert(20908, "BEGIN mdb_quellen.austragen('MEDIEN'); END;"), letzte);
        c.rollback();
    }

    private String lade(String datei) throws SQLException {
        return rufeF(Types.VARCHAR, "BEGIN ? := mdb_laden.medium(?, 'MEDIEN', ?); END;", T, datei);
    }

    private static void schreibe(File datei, String inhalt) throws Exception {
        Files.write(datei.toPath(), inhalt.getBytes(StandardCharsets.UTF_8));
    }

    // ================================================================ Hilfen

    /** Vergleicht den Stand der Datenbank mit dem der Skripte; {@code false}, wenn install.sql neu laufen muss. */
    private boolean standAktuell() {
        String stand;
        try {
            stand = eins("SELECT mdb_info.stand FROM dual");
        } catch (SQLException x) {
            stand = "älter (kennt noch keinen Stand)";
        }
        boolean ok = p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND, stand);
        if (!ok) {
            p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als SYSTEM @db/install.sql und als MEDIADB"
                    + " @db/laden.sql ausführen und den Check wiederholen.");
        }
        return ok;
    }

    private boolean scheitert(int code, String sql) {
        letzte = "lief ohne Fehler durch";
        try {
            try (CallableStatement cs = c.prepareCall(sql)) {
                cs.execute();
            }
            return false;
        } catch (SQLException x) {
            letzte = kurz(x);
            return x.getErrorCode() == code;
        }
    }

    private void rufe(String sql, Object... werte) throws SQLException {
        try (CallableStatement cs = c.prepareCall(sql)) {
            for (int i = 0; i < werte.length; i++) {
                cs.setObject(i + 1, werte[i]);
            }
            cs.execute();
        }
    }

    /** Ruft eine Funktion: das erste Fragezeichen ist ihr Ergebnis. */
    private String rufeF(int typ, String sql, Object... werte) throws SQLException {
        try (CallableStatement cs = c.prepareCall(sql)) {
            cs.registerOutParameter(1, typ);
            for (int i = 0; i < werte.length; i++) {
                cs.setObject(i + 2, werte[i]);
            }
            cs.execute();
            return cs.getString(1);
        }
    }

    private void aendere(String sql, Object... werte) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                ps.setObject(i + 1, werte[i]);
            }
            ps.executeUpdate();
        }
    }

    private List<String[]> zeilen(String sql, Object... werte) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                ps.setObject(i + 1, werte[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                List<String[]> aus = new ArrayList<>();
                while (rs.next()) {
                    String[] z = new String[n];
                    for (int i = 0; i < n; i++) {
                        z[i] = rs.getString(i + 1);
                    }
                    aus.add(z);
                }
                return aus;
            }
        }
    }

    private String eins(String sql, Object... werte) throws SQLException {
        List<String[]> z = zeilen(sql, werte);
        return z.isEmpty() ? null : z.get(0)[0];
    }

    private static String kurz(SQLException x) {
        StringBuilder s = new StringBuilder();
        for (String z : String.valueOf(x.getMessage()).split("\\R")) {
            String t = z.trim();
            if (!t.isEmpty() && !t.startsWith("ORA-06512") && !t.startsWith("https://")) {
                s.append(s.length() == 0 ? "" : " – ").append(t);
            }
        }
        return s.toString();
    }

    private static String sha(File datei) throws Exception {
        try (InputStream in = new FileInputStream(datei)) {
            return sha(in);
        }
    }

    private static String sha(InputStream in) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] puffer = new byte[256 * 1024];
        int n;
        while ((n = in.read(puffer)) > 0) {
            md.update(puffer, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) {
            s.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        }
        return s.toString();
    }
}
