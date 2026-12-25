package com.dan.mediadbstudio;

import com.dan.mediadbstudio.abgleich.AbgleichDienst;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Datei;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Quelle;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Zeile;
import com.dan.mediadbstudio.abgleich.UmlagerDienst;
import com.dan.mediadbstudio.abgleich.UmlagerDienst.Kandidat;
import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.dashboard.DashboardDienst;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Abgleichstand;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Bereich;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Fassung;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Formatzahl;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Lauf;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Laufzeilen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Offen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Speicherzahl;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Tabelle;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Zuwachs;
import com.dan.mediadbstudio.dashboard.DashboardModul;
import com.dan.mediadbstudio.dashboard.F3Zugang;
import com.dan.mediadbstudio.dashboard.F3Zugang.Spuren;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.verbindung.Abfrage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.sun.net.httpserver.HttpServer;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.swing.JFrame;

/**
 * Stufe F3 gegen die Datenbank: das Dashboard. Jede Zahl des Pakets {@code MDB_DASHBOARD} wird mit einer eigenen
 * Abfrage verglichen – erst am Bestand, wie er ist, dann an einer eigenen Mediatabelle.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.6.2: Version, Stand, die drei Objekte des Dashboards.</li>
 *   <li>Der Bestand, wie er ist: Medien, Fassungen, Marken, Byte, Formate, Zuwachs, Platz, Quellen, Läufe, Zustand;
 *       dazu, dass ein Lesen jede Quelle nur einmal prüft.</li>
 *   <li>Eine eigene Mediatabelle F3CHECK mit Dateien {@code f3check_…} im Ordner der Quelle MEDIEN: Textdatei, zwei
 *       gleiche Dateien, eine eingelagerte Fassung, zwei Adressen, eine Textdatei, die es nicht gibt.</li>
 *   <li>Läufe: Laden, Abgleich, Adressen, Umlagern und eine einzelne Fassung – mit ihren Zeilen.</li>
 *   <li>Zustand: was offen ist und was nicht mehr.</li>
 *   <li>Das Dashboard am Bildschirm.</li>
 *   <li>Entfernen; danach der Bericht „Stand des Bestands“ über den Bestand, wie er ist.</li>
 * </ol>
 *
 * <p>ERKLAERVIDEO wird nur gelesen. Bilder: {@code docs/pruefung/f3_check_uebersicht.png}, {@code f3_check_bestand.png},
 * {@code f3_check_speicher.png}, {@code f3_check_laeufe.png}, {@code f3_check_zustand.png}. Bericht:
 * {@code docs/pruefung/f3_stand_des_bestands.md}. Protokoll: {@code docs/pruefung/f3_check.txt}.</p>
 */
public final class F3Check {

    private static final String PROTOKOLL = "f3_check.txt";
    private static final String T = "F3CHECK";
    private static final String Q = "MEDIEN";
    private static final String E = "ERKLAERVIDEO";
    private static final String B = "MEDIEN/f3check_b";

    private final Pruefer p = new Pruefer("MediaDB_Studio · F3 Check – Dashboard gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private File ordner;
    private File arbeit;
    private HttpServer server;
    private String basis;

    public static void main(String[] args) {
        System.exit(new F3Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "F3 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (v == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        s = v.s;
        try {
            p.abschnitt("1 Schema-Nachtrag " + Version.SCHEMA_ERWARTET);
            p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND,
                    eins("SELECT mdb_info.stand FROM dual"))) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/" + Pruefstand.NACHTRAG
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("die drei Objekte des Dashboards sind da und gültig", "MDB_DASHBOARD PACKAGE, MDB_DASHBOARD PACKAGE"
                    + " BODY, MDB_V_ABGLEICHSTAND VIEW", eins("SELECT LISTAGG(object_name || ' ' || object_type, ', ')"
                    + " WITHIN GROUP (ORDER BY NLSSORT(object_name, 'NLS_SORT=BINARY'), object_type) FROM user_objects"
                    + " WHERE status = 'VALID' AND object_name IN ('MDB_DASHBOARD', 'MDB_V_ABGLEICHSTAND')"));
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = '" + Q + "'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-f3check-").toFile();
            starteServer();
            aufraeumen(true);
            String vorher = schnappschuss();
            String laeufeVorher = laeufeZahl();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + E + "'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;

            schritt("2 Der Bestand, wie er ist: jede Zahl gegen eine eigene Abfrage", () -> {
                bestand(true);
                einmalGeprueft();
            });
            schritt("3 Eine eigene Mediatabelle: Bestand und Speicher", this::eigene);
            schritt("4 Läufe und ihre Zeilen", this::laeufe);
            schritt("5 Zustand: was offen ist und was nicht mehr", this::zustand);
            if (GraphicsEnvironment.isHeadless()) {
                p.abschnitt("6 Das Dashboard am Bildschirm");
                p.info("kein Bildschirm – das Modul wird nicht geprüft");
            } else {
                schritt("6 Das Dashboard am Bildschirm", this::bildschirm);
            }

            p.abschnitt("7 Entfernen, nichts geblieben");
            aufraeumen(false);
            p.gleich("von F3CHECK ist nichts übrig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE"
                    + " 'F3CHECK%' OR object_name LIKE 'DR$F3CHECK%'"));
            File[] reste = ordner.listFiles((d, n) -> n.startsWith("f3check_"));
            p.pruefe("die Dateien des Laufs sind aus dem Ordner der Quelle MEDIEN gelöscht", reste != null && reste.length
                    == 0, reste == null ? "Ordner nicht lesbar" : reste.length + " übrig: " + Arrays.toString(reste));
            p.gleich("Mediatabellen, Spalten, Objekte und Text-Indizes vorher = nachher", vorher, schnappschuss());
            p.gleich("die Läufe in den Protokollen vorher = nachher (Laden/Abgleich/Umlagern)", laeufeVorher,
                    laeufeZahl());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung/Speicherarten)",
                        erklaervideoVorher, erklaervideo());
            }
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            schritt("8 Der Bericht „Stand des Bestands“", this::bericht);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                aufraeumen(false);
            } catch (Exception ignoriert) {
                // steht dann schon im Protokoll
            }
            if (server != null) {
                server.stop(0);
            }
            v.close();
        }
        return p.ende(PROTOKOLL);
    }

    /** Ein Server im selben Rechner: liefert zu jedem Pfad dasselbe Bild, zu {@code /fehlt…} nichts. */
    private void starteServer() throws Exception {
        byte[] png = D1Zugang.png(320, 180, "F3 Check · im Netz");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            boolean da = !x.getRequestURI().getPath().contains("fehlt");
            boolean kopf = "HEAD".equals(x.getRequestMethod());
            if (da && kopf) {
                x.getResponseHeaders().add("Content-Length", String.valueOf(png.length));
            }
            x.sendResponseHeaders(da ? 200 : 404, kopf || !da ? -1 : png.length);
            if (da && !kopf) {
                try (OutputStream aus = x.getResponseBody()) {
                    aus.write(png);
                }
            }
            x.close();
        });
        server.start();
        basis = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    // ================================================================ 2 Der Bestand, wie er ist

    /** Vergleicht alles, was für den ganzen Bestand gilt; läuft einmal vor und einmal mit der eigenen Mediatabelle. */
    private Stand bestand(boolean ausfuehrlich) throws Exception {
        Protokoll.leeren();
        Stand d = F3Zugang.stand(s);
        if (!p.pruefe("alle vierzehn Abfragen des Dashboards laufen", d.passt() && d.probleme().isEmpty(), d.passt() ? d
                .probleme().toString() : "Schema " + d.schemaVersion())) {
            return d;
        }
        if (ausfuehrlich) {
            List<String> ms = new ArrayList<>();
            for (Protokoll.Eintrag e : Protokoll.eintraege()) {
                if (e.istSql() && e.sql.contains("mdb_dashboard.")) {
                    ms.add(e.sql.replaceAll(".*mdb_dashboard\\.([a-z_]+).*", "$1") + " " + e.dauerMs);
                }
            }
            p.info("gelesen in " + d.dauerMs() + " ms, davon: " + String.join(", ", ms));
        }
        List<String> soll = new ArrayList<>();
        List<String> ist = new ArrayList<>();
        for (Tabelle t : d.tabellen()) {
            ist.add(t.name() + " " + t.zustand() + (t.angelegt() ? " " + t.medien() + "/" + t.mitText() + "/" + t
                    .fassungen() + "/" + t.marken() + "/" + t.bytes() : ""));
        }
        for (String[] z : zeilen("SELECT name, zustand FROM mdb_mediatabelle ORDER BY name", 2)) {
            soll.add(z[0] + " " + z[1] + ("ANGELEGT".equals(z[1]) ? " " + eins(("SELECT (SELECT COUNT(*) FROM {t}) || '/'"
                    + " || (SELECT COUNT(text_datei) FROM {t}) || '/' || (SELECT COUNT(*) FROM {t}_fassung) || '/' ||"
                    + " (SELECT COUNT(*) FROM {t}_marke) || '/' || (SELECT NVL(SUM(bytes), 0) FROM {t}_fassung) FROM dual")
                    .replace("{t}", z[0].toLowerCase(Locale.ROOT))) : ""));
        }
        p.gleich("je Mediatabelle: Medien, mit Textdatei, Fassungen, Marken, Byte", soll.toString(), ist.toString());

        long nachArt = d.arten().stream().mapToLong(DashboardDienst.Artzahl::medien).sum();
        long nachSpeicher = d.speicherarten().stream().mapToLong(Speicherzahl::fassungen).sum();
        long nachFormat = d.formate().stream().mapToLong(Formatzahl::fassungen).sum();
        long zuMedien = d.zuwachs().stream().mapToLong(Zuwachs::medien).sum();
        long zuFassungen = d.zuwachs().stream().mapToLong(Zuwachs::fassungen).sum();
        p.gleich("jede Aufteilung ergibt zusammen das Ganze: Medien nach Art und nach Tag, Fassungen nach Speicherart, nach"
                + " Format und nach Tag", d.medien() + " " + d.medien() + " · " + d.fassungen() + " " + d.fassungen() + " "
                + d.fassungen(), nachArt + " " + zuMedien + " · " + nachSpeicher + " " + nachFormat + " " + zuFassungen);
        long bytesSpeicher = d.speicherarten().stream().mapToLong(Speicherzahl::bytes).sum();
        p.gleich("und die Byte ebenso", d.bytes(), bytesSpeicher);

        String belegt = eins("SELECT NVL(SUM(bytes), 0) || ' in ' || COUNT(*) FROM (SELECT segment_name, segment_type,"
                + " SUM(bytes) AS bytes FROM user_segments GROUP BY segment_name, segment_type)");
        p.gleich("der belegte Platz: Die Teile ergeben, was USER_SEGMENTS nennt – kein Segment fehlt, keines zählt"
                + " doppelt", belegt + " · " + belegt.split(" ")[0], d.platz(null, null) + " in " + d.platz().stream()
                .mapToLong(DashboardDienst.Platz::segmente).sum() + " · " + d.belegt());
        p.gleich("die Quellen: alle, mit ihrer Zahl von Mediatabellen; der Befund ist der von MDB_V_QUELLE", verbinde(
                zeilen("SELECT q.name || ' ' || (SELECT COUNT(*) FROM mdb_tabelle_quelle z WHERE z.quelle_id = q.quelle_id)"
                + " || ' ' || SUBSTR(mdb_quellen.befund(q.name), 1, 3) FROM mdb_quelle q ORDER BY q.quelle_id", 1), ", "),
                String.join(", ", d.quellen().stream().map(q -> q.name() + " " + q.tabellen() + " " + q.befund().substring(
                        0, Math.min(3, q.befund().length()))).toList()));
        p.gleich("die Läufe: so viele, wie die drei Protokolle nennen", eins("SELECT (SELECT COUNT(*) FROM mdb_ladelauf) +"
                + " (SELECT COUNT(*) FROM mdb_abgleichlauf) + (SELECT COUNT(DISTINCT lauf_id) FROM mdb_umlagerung) +"
                + " (SELECT COUNT(*) FROM mdb_umlagerung WHERE lauf_id IS NULL) FROM dual"), String.valueOf(d
                .laeufeAlle()));
        List<String> schief = new ArrayList<>();
        for (Bereich b : Bereich.values()) {
            long zeilen = d.offen().stream().filter(o -> o.bereich() == b).count();
            long fehlt = d.gesamt(b) - d.gut(b);
            if (d.offenAlle() <= d.offen().size() && zeilen != fehlt) {
                schief.add(b + ": es fehlen " + fehlt + ", genannt sind " + zeilen);
            }
        }
        p.pruefe("der Zustand: In jedem Bereich ist genau das genannt, was zum Ganzen fehlt", schief.isEmpty() && d
                .offenAlle() == d.gesamt(null) - d.gut(null), schief + " · offen " + d.offenAlle());
        if (ausfuehrlich) {
            p.info("Bestand: " + d.medien() + " Medien, " + d.fassungen() + " Fassungen, " + d.marken() + " Marken in "
                    + d.angelegte().size() + " Mediatabellen; belegt " + d.belegt() + " Byte");
            for (Offen o : d.offen().subList(0, Math.min(8, d.offen().size()))) {
                p.info("offen: " + o.bereich().titel() + " · " + (o.tabelle() == null ? "" : o.tabelle() + " · ") + o
                        .gegenstand() + " – " + o.text());
            }
            if (d.platz(null, "UEBRIGE") > 0) {
                p.info("„Übriges“ belegt " + d.platz(null, "UEBRIGE") + " Byte (weder Katalog noch eine Mediatabelle)");
            }
        }
        return d;
    }

    /**
     * quellen, zustand und offen benutzen den Befund, den {@code quellen_pruefen} sich gemerkt hat. Zu sehen ist das an
     * einer Probedatei, die es nicht gibt – eingetragen nur in einer Transaktion, die gleich zurückgerollt wird.
     */
    private void einmalGeprueft() throws Exception {
        String wer = eins("SELECT MIN(name) FROM mdb_quelle WHERE art = 'LESEN' AND probedatei IS NOT NULL AND"
                + " SUBSTR(mdb_quellen.befund(name), 1, 3) = 'OK|'");
        if (wer == null) {
            p.info("Keine Quelle mit einer Probedatei ist erreichbar – ob ein Lesen sie nur einmal prüft, bleibt offen.");
            return;
        }
        long vorher = Long.parseLong(eins("SELECT COUNT(*) FROM mdb_quelle WHERE SUBSTR(mdb_quellen.befund(name), 1, 3) <>"
                + " 'OK|'"));
        List<String> ist = s.jetzt("Quellen", a -> {
            List<String> l = new ArrayList<>();
            try {
                a.ausfuehren("BEGIN mdb_dashboard.quellen_pruefen; END;");
                a.ausfuehren("UPDATE mdb_quelle SET probedatei = 'f3check_gibt_es_nicht.txt' WHERE name = ?", wer);
                l.add("gemerkt " + befund(a, wer, vorher));
                a.ausfuehren("BEGIN mdb_dashboard.quellen_vergessen; END;");
                l.add("vergessen " + befund(a, wer, vorher));
                a.ausfuehren("ROLLBACK");
                l.add("zurück " + befund(a, wer, vorher));
            } finally {
                a.ausfuehren("ROLLBACK");
                a.ausfuehren("BEGIN mdb_dashboard.quellen_vergessen; END;");
            }
            return l;
        });
        p.gleich("jede Quelle wird je Lesen einmal geprüft: quellen, zustand und offen bleiben beim gemerkten Befund, bis er"
                + " verworfen ist – danach sehen alle drei, dass die Probedatei von " + wer + " fehlt", "[gemerkt OK +0"
                + " nicht offen, vergessen PROBEDATEI_FEHLT +1 offen, zurück OK +0 nicht offen]", ist.toString());
    }

    /** Was die drei Funktionen zu einer Quelle sagen: ihr Befund, wie viele mehr als vorher nicht gut sind, ob sie offen ist. */
    private static String befund(Abfrage a, String wer, long vorher) throws SQLException {
        String befund = String.join("", a.zeiger("mdb_dashboard.quellen", r -> wer.equals(r.getString(1)) ? r.getString(5)
                .split("\\|", 2)[0] : ""));
        long schlecht = a.zeiger("mdb_dashboard.zustand", r -> "QUELLEN".equals(r.getString(1)) ? r.getLong(3) - r.getLong(4)
                : 0L).stream().mapToLong(Long::longValue).sum();
        boolean offen = a.zeiger("mdb_dashboard.offen(?)", r -> "QUELLEN".equals(r.getString(1)) && wer.equals(r.getString(
                4)), 5000).contains(true);
        return befund + " +" + (schlecht - vorher) + (offen ? " offen" : " nicht offen");
    }

    // ================================================================ 3 Eigene Mediatabelle

    private void schreibe(String datei, byte[] inhalt) throws Exception {
        Files.write(new File(ordner, datei).toPath(), inhalt);
    }

    private static Zeile text(String datei) {
        return new Zeile(0, 0, Q, "ORDNER", datei, null, "TEXT", "NEU", null, null, null, null, null, null, null);
    }

    private long medium(String kennung) throws SQLException {
        return Long.parseLong(eins("SELECT medium_id FROM f3check WHERE kennung = ?", kennung));
    }

    private Kandidat kandidat(String kennung, String bezeichnung) throws Exception {
        String id = eins("SELECT f.fassung_id FROM f3check_fassung f JOIN f3check m ON m.medium_id = f.medium_id WHERE"
                + " m.kennung = ? AND f.bezeichnung = ?", kennung, bezeichnung);
        if (id == null) {
            throw new SQLException("Der Check findet die Fassung „" + bezeichnung + "“ von " + kennung + " nicht.");
        }
        return s.jetzt("Fassung", a -> UmlagerDienst.kandidat(a, T, Long.parseLong(id)));
    }

    private void eigene() throws Exception {
        s.jetzt("entwerfen", a -> {
            TabellenDienst.entwerfen(a, T, "F3 Check", "Wird vom F3Check angelegt und wieder entfernt.");
            return null;
        });
        Stand entwurf = F3Zugang.stand(s);
        p.pruefe("ein Entwurf steht in der Liste, ohne Zahlen, und zählt nicht als angelegt", entwurf.probleme().isEmpty()
                && !entwurf.angelegt(T) && entwurf.tabellen().stream().anyMatch(t -> t.name().equals(T) && !t.angelegt()
                && t.medien() == 0), entwurf.probleme().toString());
        s.jetzt("anlegen", a -> {
            TabellenDienst.anlegen(a, T);
            return null;
        });
        Stand leer = F3Zugang.stand(s);
        p.pruefe("angelegt, aber noch leer: Alles läuft, F3CHECK hat null Medien und zwei Indizes", leer.probleme()
                .isEmpty() && leer.angelegt(T) && leer.medien(T, "BILD") == 0 && leer.zustand().stream().anyMatch(z -> z.bereich() == Bereich.SUCHE && T.equals(z.tabelle()) && z
                        .gesamt() == 2), leer.probleme().toString());
        p.info("Platz der leeren Mediatabelle: " + leer.platz(T, null) + " Byte, davon Volltext " + leer.platz(T, "SUCHE"));

        byte[] gleich = D1Zugang.png(400, 240, "F3 Check B");
        schreibe("f3check_a.png", D1Zugang.png(320, 180, "F3 Check A"));
        schreibe("f3check_a.txt", ("KENNUNG: F3A\nTITEL: F3 Check A\nDATEI: f3check_a.png\nSCHLAGWORTE: Prüfung, Dashboard"
                + "\n\n== KURZBESCHREIBUNG ==\nWird vom F3Check geschrieben und wieder gelöscht.\n")
                .getBytes(StandardCharsets.UTF_8));
        schreibe("f3check_b.png", gleich);
        schreibe("f3check_b2.png", gleich);
        Ergebnis e = s.jetzt("laden", a -> AbgleichDienst.ladeTexte(a, T, List.of(text("f3check_a.txt"), text(
                "f3check_gibtesnicht.txt")), null));
        for (String d : List.of("f3check_b.png", "f3check_b2.png")) {
            block("BEGIN ? := mdb_abgleich.medium_aus_datei('" + T + "', '" + Q + "', '" + d + "'); END;");
        }
        v.ref.commit();
        long b = medium(B);
        File plakat = new File(arbeit, "f3check_plakat.png");
        Files.write(plakat.toPath(), D1Zugang.png(200, 120, "F3 Check · Plakat"));
        s.jetzt("einlagern", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.einlagern("Plakat", plakat), null));
        s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.adresse("Im Netz", basis
                + "f3check_netz.png"), null));
        s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.adresse("Netz fehlt", basis
                + "fehlt/f3check_x.png"), null));
        p.gleich("vorbereitet: eine Textdatei geladen, eine – die es nicht gibt – gescheitert; drei Medien, sechs"
                + " Fassungen", "1 · 1 · 3 · 6", e.gut() + " · " + e.fehler().size() + " · " + eins("SELECT COUNT(*) FROM"
                + " f3check") + " · " + eins("SELECT COUNT(*) FROM f3check_fassung"));

        Stand d = bestand(false);
        p.gleich("die Speicherarten von F3CHECK: Fassungen, Byte und wie viele ohne Größe", verbinde(zeilen("SELECT m.art"
                + " || ' ' || f.speicherart || ' ' || COUNT(*) || ' ' || NVL(SUM(f.bytes), 0) || ' ' || SUM(NVL2(f.bytes,"
                + " 0, 1)) FROM f3check_fassung f JOIN f3check m ON m.medium_id = f.medium_id GROUP BY m.art,"
                + " f.speicherart ORDER BY m.art, f.speicherart", 1), ", "), String.join(", ", d.speicherarten().stream()
                        .filter(x -> x.tabelle().equals(T)).map(x -> x.art() + " " + x.speicherart() + " " + x.fassungen()
                                + " " + x.bytes() + " " + x.ohneGroesse()).toList()));
        p.gleich("die Formate, wie sie in den Eigenschaften stehen; Ungelesenes ohne Format", verbinde(zeilen("SELECT"
                + " NVL(f, '-') || ' ' || COUNT(*) FROM (SELECT CASE WHEN JSON_VALUE(eigenschaften, '$.status') IN ('OK',"
                + " 'WARNUNG') THEN JSON_VALUE(eigenschaften, '$.format') END AS f FROM"
                + " f3check_fassung) GROUP BY f ORDER BY COUNT(*) DESC, f", 1), ", "), String.join(", ", d.formate()
                        .stream().filter(x -> x.tabelle().equals(T)).map(x -> (x.format() == null ? "-" : x.format()) + " "
                                + x.fassungen()).toList()));
        p.gleich("der Zuwachs von heute", "3 6", d.zuwachs().stream().filter(z -> z.tabelle().equals(T)).mapToLong(
                Zuwachs::medien).sum() + " " + d.zuwachs().stream().filter(z -> z.tabelle().equals(T)).mapToLong(
                        Zuwachs::fassungen).sum());
        p.gleich("der Platz von F3CHECK – Tabellen, Indizes, LOB-Segmente und die Tabellen von Oracle Text", eins("SELECT"
                + " SUM(bytes) FROM user_segments WHERE segment_name IN (SELECT table_name FROM user_tables WHERE"
                + " table_name LIKE 'F3CHECK%' OR table_name LIKE 'DR$F3CHECK%' UNION SELECT index_name FROM user_indexes"
                + " WHERE table_name LIKE 'F3CHECK%' OR table_name LIKE 'DR$F3CHECK%' UNION SELECT segment_name FROM"
                + " user_lobs WHERE table_name LIKE 'F3CHECK%' OR table_name LIKE 'DR$F3CHECK%' UNION SELECT index_name"
                + " FROM user_lobs WHERE table_name LIKE 'F3CHECK%' OR table_name LIKE 'DR$F3CHECK%')"), String.valueOf(
                        d.platz(T, null)));
        p.gleich("davon die eingelagerten Inhalte: das LOB-Segment der Spalte INHALT mit seinem Index", eins("SELECT"
                + " SUM(s.bytes) FROM user_segments s JOIN user_lobs l ON s.segment_name IN (l.segment_name, l.index_name)"
                + " WHERE l.table_name = 'F3CHECK_FASSUNG' AND l.column_name = 'INHALT'"), String.valueOf(d.platz(T,
                        "INHALT")));
        List<Fassung> doppelt = d.doppelte().stream().filter(x -> x.tabelle().equals(T)).toList();
        p.gleich("zwei gleiche Dateien unter zwei Namen: Das Dashboard findet sie an ihrer SHA-256", "MEDIEN/f3check_b.png,"
                + " MEDIEN/f3check_b2.png · 1", String.join(", ", doppelt.stream().map(Fassung::ort).toList()) + " · "
                + doppelt.stream().map(Fassung::sha256).distinct().count());
        long groesste = 0;
        for (String[] z : zeilen("SELECT name FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT'", 1)) {
            groesste = Math.max(groesste, Long.parseLong(eins("SELECT NVL(MAX(bytes), 0) FROM " + z[0].toLowerCase(
                    Locale.ROOT) + "_fassung")));
        }
        p.pruefe("die größten Fassungen über alle Mediatabellen: höchstens zehn, der Größe nach, die erste ist die größte"
                + " von allen", d.groesste().size() == Math.min(10, d.speicherarten().stream().mapToLong(x -> x.fassungen()
                - x.ohneGroesse()).sum()) && d.groesste().get(0).bytes() == groesste && absteigend(d.groesste()), d
                .groesste().get(0).tabelle() + " " + d.groesste().get(0).kennung() + " " + groesste);
        DashboardDienst.Quelle q = d.quellen().stream().filter(x -> x.name().equals(Q)).findFirst().orElseThrow();
        long verwiesen = 0;
        long dateien = 0;
        long bytes = 0;
        List<String> teile = new ArrayList<>();
        for (String[] z : zeilen("SELECT name FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT' ORDER BY name", 1)) {
            teile.add("SELECT UPPER(datei) AS n, bytes FROM " + z[0].toLowerCase(Locale.ROOT) + "_fassung WHERE"
                    + " speicherart = 'BFILE' AND quelle_id = (SELECT quelle_id FROM mdb_quelle WHERE name = '" + Q + "')");
        }
        for (String[] z : zeilen("SELECT TO_CHAR(COUNT(*)), TO_CHAR(MAX(bytes)) FROM (" + String.join(" UNION ALL ", teile)
                + ") GROUP BY n", 2)) {
            verwiesen += Long.parseLong(z[0]);
            dateien++;
            bytes += z[1] == null ? 0 : Long.parseLong(z[1]);
        }
        p.gleich("die Quelle MEDIEN: Verweise aller Mediatabellen, Dateien und Byte (jede Datei einmal)", verwiesen + " "
                + dateien + " " + bytes, q.verweise() + " " + q.dateien() + " " + q.bytes());
    }

    private static boolean absteigend(List<Fassung> l) {
        for (int i = 1; i < l.size(); i++) {
            if (l.get(i).bytes() > l.get(i - 1).bytes()) {
                return false;
            }
        }
        return true;
    }

    // ================================================================ 4 Läufe

    private void laeufe() throws Exception {
        Stand vorher = F3Zugang.stand(s);
        p.gleich("vor dem ersten Abgleich: Quelle und beide Adressen sind offen, weil es noch keinen gab", "ABGLEICH MEDIEN"
                + " noch nie abgeglichen, ADRESSEN MEDIEN/f3check_b · Im Netz noch nie geprüft, ADRESSEN MEDIEN/f3check_b ·"
                + " Netz fehlt noch nie geprüft", offenes(vorher, Bereich.ABGLEICH, Bereich.ADRESSEN));
        Quelle medien = s.jetzt("Quellen", a -> AbgleichDienst.zugeordnet(a, T)).stream().filter(x -> x.name().equals(Q))
                .findFirst().orElseThrow();
        AbgleichDienst.Lauf l = s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, medien, false, null));
        s.jetzt("Adressen", a -> AbgleichDienst.adressen(a, T, false, null));
        // ein Lauf mit einer gelungenen und einer gescheiterten Fassung, danach eine Fassung für sich
        List<Kandidat> wen = List.of(kandidat(B, "Original"), kandidat(B, "Netz fehlt"));
        s.jetzt("umlagern", a -> UmlagerDienst.sammle(a, T, wen, true, null, null, null));
        Kandidat zurueck = kandidat(B, "Original");
        s.jetzt("umlagern", a -> {
            UmlagerDienst.lagere(a, T, zurueck, false, Q, null);
            return null;
        });

        Stand d = F3Zugang.stand(s);
        List<Lauf> eigene = d.laeufe().stream().filter(x -> x.tabelle().equals(T)).toList();
        p.gleich("die fünf Läufe von F3CHECK, der jüngste zuerst", "EINZELN 1/1/0, UMLAGERN 2/1/1, ABGLEICH 2/0/1, ABGLEICH,"
                + " LADEN 2/1/1", String.join(", ", eigene.stream().map(x -> x.was() + (x.was().equals("ABGLEICH")
                && x.gegenstand() != null ? "" : " " + x.gesamt() + "/" + x.neu() + "/" + x.fehler())).toList()));
        Lauf a1 = eigene.stream().filter(x -> x.was().equals("ABGLEICH") && Q.equals(x.gegenstand())).findFirst()
                .orElseThrow();
        p.gleich("der Abgleich mit den Zahlen aus seinem Protokoll (neu/geändert/fehlt/unverändert/Hinweise)", eins("SELECT"
                + " abgleich_id || ' ' || neu || '/' || geaendert || '/' || fehlt || '/' || unveraendert || '/' || hinweise"
                + " FROM mdb_abgleichlauf WHERE abgleich_id = ?", l.id()), a1.id() + " " + a1.neu() + "/" + a1.geaendert()
                + "/" + a1.fehler() + "/" + a1.unveraendert() + "/" + a1.hinweise());
        p.pruefe("jeder Lauf ist fertig, mit Beginn, Dauer und Benutzer", eigene.stream().allMatch(x -> x.fertig() && x
                .beginn() != null && x.dauerMs() != null && x.dauerMs() >= 0 && x.benutzer() != null), String.join(", ",
                eigene.stream().map(x -> x.was() + " " + x.dauerMs() + " ms").toList()));
        p.pruefe("„mit Fehlern“ sind Laden und Umlagern, nicht der Abgleich", eigene.stream().filter(Lauf::mitFehler).map(
                Lauf::was).toList().toString().equals("[UMLAGERN, LADEN]"), null);

        for (Lauf x : eigene) {
            Laufzeilen z = F3Zugang.laufzeilen(s, x.was(), x.id());
            String soll = switch (x.was()) {
                case "LADEN" -> eins("SELECT COUNT(*) FROM mdb_ladezeile WHERE lauf_id = ?", x.id());
                case "ABGLEICH" -> eins("SELECT COUNT(*) FROM mdb_abgleich_zeile WHERE abgleich_id = ?", x.id());
                case "UMLAGERN" -> eins("SELECT COUNT(*) FROM mdb_umlagerung WHERE lauf_id = ?", x.id());
                default -> "1";
            };
            p.gleich("die Zeilen zu " + x.was() + (x.gegenstand() == null ? "" : " (" + x.gegenstand() + ")"), soll, String
                    .valueOf(z.alle()));
            if (x.was().equals("LADEN")) {
                p.pruefe("was scheiterte, steht oben – mit dem Grund; die geladene Datei kennt die Nummer ihres Mediums", z
                        .zeilen().size() == 2 && "FEHLER".equals(z.zeilen().get(0).ergebnis()) && z.zeilen().get(0).hinweis()
                        != null && (Q + "/f3check_gibtesnicht.txt").equals(z.zeilen().get(0).datei()) && Long.valueOf(
                        medium("MEDIEN/F3A")).equals(z.zeilen().get(1).mediumId()), z.zeilen().toString());
            } else if (x.was().equals("UMLAGERN")) {
                p.pruefe("beim Umlagern ebenso", "FEHLER".equals(z.zeilen().get(0).ergebnis()) && "OK".equals(z.zeilen()
                        .get(1).ergebnis()) && Long.valueOf(medium(B)).equals(z.zeilen().get(1).mediumId()), z.zeilen()
                        .toString());
            }
        }
        int code = 0;
        try {
            F3Zugang.laufzeilen(s, "TANZEN", 1);
        } catch (Exception x) {
            Throwable t = x;
            while (t.getCause() != null && !(t instanceof SQLException)) {
                t = t.getCause();
            }
            code = t instanceof SQLException q ? q.getErrorCode() : -1;
        }
        p.gleich("eine Art von Lauf, die es nicht gibt, lehnt das Paket ab (ORA-20906)", 20906, code);

        Abgleichstand st = d.abgleiche().stream().filter(x -> x.tabelle().equals(T) && x.quelle().equals(Q)).findFirst()
                .orElseThrow();
        long imOrdner = 0;
        for (Datei x : AbgleichDienst.sichte(medien.pfad())) {
            imOrdner += x.ordner() ? 0 : x.bytes();
        }
        if ("ORDNER".equals(st.art())) {
            // seit dem Abgleich hat das Umlagern keine Datei geschrieben: Die von B lag noch da
            p.gleich("der Stand des Abgleichs: Lauf und Größe des Ordners, den das Studio gesichtet hat", l.id() + " "
                    + imOrdner, st.id() + " " + st.ordnerBytes());
        } else {
            p.info("Der Abgleich hat nur die Verweise geprüft (" + st.art() + ") – die Größe des Ordners ist nicht"
                    + " bekannt.");
        }
    }

    /** Offene Zeilen von F3CHECK in diesen Bereichen, in einem Satz. */
    private static String offenes(Stand d, Bereich... bereiche) {
        List<String> l = new ArrayList<>();
        for (Offen o : d.offen()) {
            if (T.equals(o.tabelle()) && Arrays.asList(bereiche).contains(o.bereich())) {
                l.add(o.bereich() + " " + o.gegenstand() + " " + o.text());
            }
        }
        return String.join(", ", l);
    }

    // ================================================================ 5 Zustand

    private void zustand() throws Exception {
        Stand d = bestand(false);
        String befunde = eins("SELECT neu + geaendert + fehlt FROM mdb_v_abgleichstand WHERE tabelle = '" + T + "' AND"
                + " quelle = '" + Q + "'");
        String offen = offenes(d, Bereich.ABGLEICH, Bereich.ADRESSEN);
        p.pruefe("nach dem Abgleich: Die Quelle ist nur offen, wenn er etwas fand (hier " + befunde + "), die Adresse, die"
                + " antwortet, ist in Ordnung – offen bleibt die, die fehlt", offen.contains("ABGLEICH") == !"0".equals(
                befunde) && !offen.contains("Im Netz") && offen.contains("ADRESSEN " + B + " · Netz fehlt "), offen);
        p.gleich("die Indizes von F3CHECK: bereit, wie MDB_SUCHE_V sie nennt", eins("SELECT COUNT(*) FROM mdb_suche_v WHERE"
                + " tabelle = '" + T + "' AND zustand = 'INDEXED' AND ausstehend = 0 AND fehler = 0"), String.valueOf(d
                .zustand().stream().filter(z -> z.bereich() == Bereich.SUCHE && T.equals(z.tabelle())).mapToLong(
                        DashboardDienst.Zustandszahl::gut).sum()));
        tue("UPDATE f3check_fassung SET sha256 = NULL WHERE bezeichnung = 'Plakat'");
        v.ref.commit();
        d = F3Zugang.stand(s);
        Offen o = d.offen().stream().filter(x -> x.bereich() == Bereich.PRUEFSUMMEN && T.equals(x.tabelle())).findFirst()
                .orElse(null);
        p.pruefe("eine Fassung ohne Prüfsumme fällt auf – mit ihrem Medium", o != null && Long.valueOf(medium(B)).equals(o
                .mediumId()) && o.gegenstand().equals(B + " · Plakat") && o.text().equals("ohne Prüfsumme"), String.valueOf(
                o));
    }

    // ================================================================ 6 Am Bildschirm

    private void bildschirm() throws Exception {
        Melder melder = C1SmokeTest.melder(p);
        Spuren spuren = new Spuren();
        JFrame[] fenster = new JFrame[1];
        Modul m = F3Zugang.neu(s, fenster, spuren, 1426, 640);
        try {
            Stand d = F3Zugang.stand(m);
            p.pruefe("das Dashboard liest beim Öffnen und zeigt die Übersicht", d != null && d.probleme().isEmpty()
                    && F3Zugang.leertext(m) == null && F3Zugang.vorderer(m).equals("Übersicht"), F3Zugang.kopf(m));
            for (String r : List.of("Bestand", "Speicher", "Läufe", "Zustand")) {
                p.info("Kachel „" + r + "“: " + F3Zugang.kachel(m, r));
            }
            p.pruefe("Kachel „Bestand“ nennt alle Medien", F3Zugang.kachel(m, "Bestand").startsWith(String.format(
                    Locale.GERMANY, "%,d ", d.medien())), F3Zugang.kachel(m, "Bestand"));
            F3Zugang.doppelklick(m, "TABELLEN", T);
            String tabelle = spuren.letzter();
            F3Zugang.doppelklick(m, "DOPPELTE", "f3check_b2.png");
            p.gleich("Doppelklick auf F3CHECK und auf die zweite gleiche Datei", "Bibliothek F3CHECK · Bibliothek F3CHECK "
                    + medium("MEDIEN/f3check_b2"), tabelle + " · " + spuren.letzter());
            F3Zugang.lauf(m, "| " + T + " | Abgleich: 2 Textdateien");
            p.pruefe("der Ladelauf: ein Medium geladen, eine Datei gescheitert, die Zeilen mit dem Grund", F3Zugang
                    .gewaehlterLauf(m).contains("geladen 1, gescheitert 1") && F3Zugang.zeilen(m, "ZEILEN").get(0)
                    .startsWith("Gescheitert | MEDIEN/f3check_gibtesnicht.txt"), F3Zugang.gewaehlterLauf(m));
            for (int[] g : new int[][] {{1600, 900}, {1426, 640}}) {
                List<String> l = F3Zugang.auslegung(m, fenster[0], g[0], g[1]);
                List<String> gekuerzt = l.stream().filter(x -> x.endsWith(" gekürzt")).toList();
                p.gleich("Fenster " + g[0] + " × " + g[1] + ": In allen fünf Reitern steht alles frei", "[]", l.stream()
                        .filter(x -> !x.endsWith(" gekürzt")).toList().toString());
                if (!gekuerzt.isEmpty()) {
                    p.info("gekürzt, der ganze Text steht im Tooltip: " + gekuerzt);
                }
            }
            int i = 0;
            for (String datei : List.of("f3_check_uebersicht.png", "f3_check_bestand.png", "f3_check_speicher.png",
                    "f3_check_laeufe.png", "f3_check_zustand.png")) {
                F3Zugang.reiter(m, DashboardModul.REITER.get(i++));
                Thread.sleep(300);
                D2Ansicht.bild(fenster[0].getRootPane(), datei, melder);
            }
        } finally {
            F3Zugang.schliessen(m, fenster[0]);
        }
    }

    // ================================================================ 8 Der Bericht

    private void bericht() throws Exception {
        Stand d = F3Zugang.stand(s);
        String t = F3Zugang.berichtText(s.beschreibung(), Version.STUDIO, d);
        p.pruefe("der Bericht über den Bestand, wie er ist: vollständig, ohne F3CHECK", d.probleme().isEmpty() && t
                .startsWith("# Stand des Bestands\n") && t.contains("## Zustand") && !t.contains("Nicht gelesen") && !t
                .contains(T), t.lines().count() + " Zeilen");
        File aus = new File("docs/pruefung");
        if (aus.isDirectory()) {
            Files.writeString(new File(aus, "f3_stand_des_bestands.md").toPath(), t, StandardCharsets.UTF_8);
            p.info("Bericht: docs/pruefung/f3_stand_des_bestands.md");
        }
    }

    // ================================================================ Helfer

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void rollback() {
        try {
            v.ref.rollback();
            s.jetzt("zurück", a -> a.ausfuehren("ROLLBACK"));
        } catch (Exception ignoriert) {
            // die nächste Anweisung zeigt es
        }
    }

    private void schritt(String titel, Schritt lauf) {
        p.abschnitt(titel);
        try {
            lauf.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            rollback();
        }
    }

    /** Entfernt die Mediatabelle des Laufs, seine Dateien und seinen Ladelauf. */
    private void aufraeumen(boolean melden) throws Exception {
        v.ref.rollback();
        s.jetzt("zurück", a -> a.ausfuehren("ROLLBACK"));
        if (!"0".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + T + "'"))) {
            s.jetzt("aufräumen", a -> {
                TabellenDienst.entfernen(a, T, true);
                return null;
            });
            if (melden) {
                p.info("Rest eines früheren Laufs entfernt: " + T);
            }
        }
        // das Ladeprotokoll behält seine Läufe, auch wenn die Mediatabelle entfernt ist: die eigenen nimmt der Check mit
        tue("DELETE FROM mdb_ladelauf WHERE tabelle = '" + T + "'");
        v.ref.commit();
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("f3check_"));
        if (reste != null) {
            for (File f : reste) {
                loesche(f);
                if (melden && !f.exists()) {
                    p.info("Datei eines früheren Laufs gelöscht: " + f.getName());
                }
            }
        }
        if (!melden && arbeit != null) {
            File[] eigene = arbeit.listFiles();
            if (eigene != null) {
                for (File f : eigene) {
                    f.delete();
                }
            }
            arbeit.delete();
        }
    }

    /** Löscht eine Datei im Ordner der Quelle MEDIEN – gehört sie dem Datenbankdienst, löscht er sie. */
    private void loesche(File f) {
        if (f.exists() && !f.delete() && f.isFile()) {
            try (java.sql.CallableStatement cs = v.ref.prepareCall("DECLARE l_verz VARCHAR2(128); BEGIN SELECT verzeichnis"
                    + " INTO l_verz FROM mdb_quelle WHERE name = '" + Q + "'; UTL_FILE.FREMOVE(l_verz, ?); END;")) {
                cs.setString(1, f.getName());
                cs.execute();
            } catch (SQLException x) {
                p.info("Die Datei " + f.getName() + " ließ sich nicht löschen: " + Protokoll.kurz(x));
            }
        }
    }

    private String laeufeZahl() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM mdb_ladelauf) || '/' || (SELECT COUNT(*) FROM mdb_abgleichlauf) || '/' ||"
                + " (SELECT COUNT(*) FROM mdb_umlagerung) FROM dual");
    }

    private String schnappschuss() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM mdb_mediatabelle) || ' Mediatabellen, ' || (SELECT COUNT(*)"
                + " FROM mdb_spalte) || ' Spalten, ' || (SELECT COUNT(*) FROM user_objects) || ' Objekte, ' ||"
                + " (SELECT COUNT(*) FROM ctx_user_indexes) || ' Text-Indizes, ' || (SELECT COUNT(*) FROM"
                + " user_recyclebin) || ' im Papierkorb' FROM dual");
    }

    private String erklaervideo() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM erklaervideo_fassung)"
                + " || '/' || (SELECT COUNT(*) FROM erklaervideo_marke) || '/' || (SELECT TO_CHAR(MAX(NVL(geaendert_am,"
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM"
                + " erklaervideo_fassung WHERE speicherart = 'BFILE') || '-' || (SELECT COUNT(*) FROM"
                + " erklaervideo_fassung WHERE speicherart = 'BLOB') || '-' || (SELECT COUNT(*) FROM"
                + " erklaervideo_fassung WHERE speicherart = 'URL') FROM dual");
    }

    /** Ein Block mit einem Rückgabewert an erster Stelle. */
    private String block(String sql) throws SQLException {
        try (java.sql.CallableStatement cs = v.ref.prepareCall(sql)) {
            cs.registerOutParameter(1, java.sql.Types.VARCHAR);
            cs.execute();
            return cs.getString(1);
        }
    }

    private void tue(String sql) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql)) {
            ps.executeUpdate();
        }
    }

    private String eins(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private List<String[]> zeilen(String sql, int spalten) throws SQLException {
        List<String[]> l = new ArrayList<>();
        try (PreparedStatement ps = v.ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String[] z = new String[spalten];
                for (int i = 0; i < spalten; i++) {
                    z[i] = rs.getString(i + 1);
                }
                l.add(z);
            }
        }
        return l;
    }

    private static String verbinde(List<String[]> l, String trenner) {
        return String.join(trenner, l.stream().map(z -> z[0]).toList());
    }
}
