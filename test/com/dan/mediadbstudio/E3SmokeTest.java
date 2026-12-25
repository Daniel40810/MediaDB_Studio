package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.D2Zugang;
import com.dan.mediadbstudio.betrachter.E2Betrachter;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
import com.dan.mediadbstudio.betrachter.wiedergabe.Probeabspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.bibliothek.E3Bibliothek;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.eigenschaften.Eigenschaften;
import com.dan.mediadbstudio.eigenschaften.EigenschaftenDienst;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.suche.E2Zugang;
import com.dan.mediadbstudio.suche.Suchausdruck;
import com.dan.mediadbstudio.suche.SucheDienst;
import com.dan.mediadbstudio.suche.SucheDienst.Filter;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import com.sun.net.httpserver.HttpServer;
import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Stufe E3 – die Eigenschaften der Fassungen, ohne Datenbank, gegen den Stellvertreter {@link FakeJdbc}.
 *
 * <ol>
 *   <li>Die Antwort von ORDX lesbar machen: Film, Bild, Ton, Dokument, ein Fehler, kein JSON; und die Engine im
 *       Studio an echten Bytes.</li>
 *   <li>Der Dienst: Die Datenbank liest Eingelagertes und Verwiesenes, das Studio eine Adresse (hier von einem
 *       Server im selben Rechner); eine Adresse, die nicht antwortet; Nachlesen; die Abfragen mit Filter.</li>
 *   <li>Bibliothek: Blatt „Fassungen“ mit den Eigenschaften, „Eigenschaften lesen“, „Alle nachlesen“.</li>
 *   <li>Suche: die vier Pillen des Filters, mit und ohne Suchwort, die Eigenschaften am Treffer.</li>
 *   <li>Betrachter: die Kopfzeile nennt die Eigenschaften der Fassung.</li>
 *   <li>Versionen und Skripte: Nachtrag 0.5.1, Generator, Reihenfolge.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank und kein Netz: Die Adressen
 * dieser Prüfung zeigen auf einen Server, den sie selbst startet (127.0.0.1). Bilder:
 * {@code docs/pruefung/e3_bibliothek.png}, {@code e3_suche.png}. Protokoll: {@code docs/pruefung/e3_smoketest.txt}.</p>
 */
public final class E3SmokeTest {

    private static final String T = "ERKLAERVIDEO";

    private E3SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-e3-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Vlc.PROP_TON, "aus");
        Pruefer p = new Pruefer("MediaDB_Studio · E3 SmokeTest – Eigenschaften der Fassungen, ohne Datenbank");
        byte[] png = D1Zugang.png(640, 360, "E3");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            boolean da = !x.getRequestURI().getPath().contains("fehlt");
            x.getResponseHeaders().add("Content-Type", da ? "image/png" : "text/plain");
            byte[] d = da ? png : "nicht da".getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(da ? 200 : 404, d.length);
            try (OutputStream aus = x.getResponseBody()) {
                aus.write(d);
            }
        });
        server.start();
        String basis = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            lesbar(p, png);
            dienst(p, basis);
            if (GraphicsEnvironment.isHeadless()) {
                p.info("kein Bildschirm – die Module werden nicht geprüft");
            } else {
                bibliothek(p, basis);
                suche(p);
                betrachter(p);
            }
            skripte(p);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        } finally {
            server.stop(0);
        }
        Vlc.beenden();
        System.exit(p.ende("e3_smoketest.txt"));
    }

    // ================================================================ 1 Lesbar machen

    private static final String FILM = "{\"status\":\"OK\",\"art\":\"VIDEO\",\"format\":\"MP4\",\"mime\":\"video/mp4\","
            + "\"bytes\":9764321,\"endung\":\"mp4\",\"kompression\":\"avc1\",\"breite\":1920,\"hoehe\":1080,"
            + "\"farbtiefe\":24,\"farben\":16777216,\"aufloesung\":72,\"bildrate\":30,\"bildrate_genau\":\"30\","
            + "\"einzelbilder\":1891,\"dauer_ms\":63034,\"dauer_s\":63,\"bitrate\":1239000,\"ton\":true,"
            + "\"ton_kompression\":\"MP4A\",\"ton_abtastrate\":48000,\"ton_kanaele\":2,\"ton_bits\":16,"
            + "\"metadaten\":\"MP4-ILST\",\"zeichensatz\":\"UTF-8\",\"gps\":false,\"befunde\":[],\"ordx\":\"1.0.0\"}";

    private static void lesbar(Pruefer p, byte[] png) {
        p.abschnitt("1 Die Antwort von ORDX lesbar machen");
        Eigenschaften f = Eigenschaften.aus(FILM);
        p.gleich("ein Film in einer Zeile", "1920 × 1080 · 1:03 · MP4", f.kurz());
        p.gleich("ein Film als Zeilen für das Detailblatt", "Format: Film · MP4 · video/mp4 | Bild: 1920 × 1080 Punkte ·"
                + " 30 Bilder/s · avc1 · 24 Bit | Dauer: 1:03 · 1.239 kbit/s | Ton: MP4A · 48 kHz · 2 Kanäle · 16 Bit |"
                + " Metadaten: MP4-ILST", zeilen(f));
        p.gleich("Werte einzeln: ok, Art, Breite, Höhe, Dauer", "true · VIDEO · 1920 · 1080 · 63034", f.ok() + " · "
                + f.art() + " · " + f.breite() + " · " + f.hoehe() + " · " + f.dauerMs());
        Eigenschaften stumm = Eigenschaften.aus(FILM.replace("\"ton\":true,\"ton_kompression\":\"MP4A\","
                + "\"ton_abtastrate\":48000,\"ton_kanaele\":2,\"ton_bits\":16", "\"ton\":false"));
        p.pruefe("ein Film ohne Ton sagt es", zeilen(stumm).contains("Ton: ohne Ton"), zeilen(stumm));
        Eigenschaften bild = Eigenschaften.aus(FakeJdbc.STANDBILD_EIGENSCHAFTEN);
        p.gleich("ein Bild", "640 × 360 · JFIF || Format: Bild · JFIF · image/jpeg | Bild: 640 × 360 Punkte · JPEG ·"
                + " 24BITRGB", bild.kurz() + " || " + zeilen(bild));
        Eigenschaften ton = Eigenschaften.aus("{\"status\":\"OK\",\"art\":\"AUDIO\",\"format\":\"WAVE\",\"mime\":"
                + "\"audio/x-wav\",\"bytes\":264644,\"endung\":\"wav\",\"kodierung\":\"PCM_SIGNED\",\"kompression\":"
                + "\"MS_PCM\",\"kanaele\":1,\"abtastrate\":44100,\"bits\":16,\"einzelwerte\":132300,\"dauer_ms\":3000,"
                + "\"dauer_s\":3,\"befunde\":[],\"ordx\":\"1.0.0\"}");
        p.gleich("ein Ton", "0:03 · WAVE || Format: Ton · WAVE · audio/x-wav | Dauer: 0:03 | Ton: MS_PCM · 44,1 kHz ·"
                + " 1 Kanal · 16 Bit", ton.kurz() + " || " + zeilen(ton));
        Eigenschaften nicht = Eigenschaften.aus("{\"status\":\"FEHLER\",\"art\":null,\"format\":null,\"mime\":null,"
                + "\"bytes\":64592,\"endung\":\"mp3\",\"erkannt\":\"MP3\",\"befunde\":[{\"code\":\"ORDX-0103\",\"stufe\":"
                + "\"FEHLER\",\"text\":\"Format MP3 erkannt, wird von ORDX nicht unterstuetzt\"}],\"fehlernummer\":20706,"
                + "\"fehlertext\":\"ORDX-0103: Format MP3 erkannt, wird von ORDX nicht unterstuetzt\",\"ordx\":\"1.0.0\"}");
        p.gleich("was ORDX nicht lesen kann: „nicht lesbar“ mit dem Grund", "false · nicht lesbar · Nicht lesbar:"
                + " ORDX-0103: Format MP3 erkannt, wird von ORDX nicht unterstuetzt | Erkannt als: MP3", nicht.ok()
                + " · " + nicht.kurz() + " · " + zeilen(nicht));
        Eigenschaften keine = Eigenschaften.aus(null);
        p.gleich("nichts gelesen: leer, kein Hinweis, keine Zeilen", "true · „“ · null · 0", keine.leer() + " · „"
                + keine.kurz() + "“ · " + keine.hinweis() + " · " + keine.zeilen().size());
        Eigenschaften kaputt = Eigenschaften.aus("{\"status\":\"OK\", breite");
        p.pruefe("kein JSON: wirft nicht und sagt es", !kaputt.ok() && !kaputt.leer() && kaputt.hinweis() != null
                && kaputt.hinweis().startsWith("Die Eigenschaften sind kein JSON"), kaputt.hinweis());
        Eigenschaften zeichen = Eigenschaften.aus("{\"status\":\"FEHLER\",\"fehlertext\":\"Pfad C:\\\\medien\\\\\\\"a\\\""
                + " \\u00e4\\n\"}");
        p.gleich("Sonderzeichen im Text", "Pfad C:\\medien\\\"a\" ä\n", zeichen.text("fehlertext"));
        p.gleich("Dauer lesbar, gerundet wie in der Bibliothek", "0:59 · 1:00 · 1:02:03",
                Eigenschaften.dauer(59_400) + " · " + Eigenschaften.dauer(59_600) + " · "
                + Eigenschaften.dauer(3_723_000));
        Eigenschaften warnung = Eigenschaften.aus(EigenschaftenDienst.analysiere(png, "bild.jpg"));
        p.gleich("eine Warnung ist gelesen: Die Werte gelten, der Befund steht dabei", "true · WARNUNG · 640 × 360 ·"
                + " PNGF · Befunde: Dateiendung .jpg passt nicht zum Inhalt (PNGF)", warnung.ok() + " · "
                + warnung.text("status") + " · " + warnung.kurz() + " · " + zeilen(warnung).substring(zeilen(warnung)
                .indexOf("Befunde")));

        Eigenschaften e = Eigenschaften.aus(EigenschaftenDienst.analysiere(png, "bild.png"));
        p.gleich("die Engine im Studio liest ein PNG", "true · BILD · 640 × 360 · PNGF", e.ok() + " · " + e.art()
                + " · " + e.kurz());
        Eigenschaften film = Eigenschaften.aus(EigenschaftenDienst.analysiere(D2Medien.avi(320, 180, 50, 25, "E3"),
                "film.avi"));
        p.gleich("und einen Film (AVI, zwei Sekunden)", "true · VIDEO · 320 × 180 · 0:02 · AVI", film.ok() + " · "
                + film.art() + " · " + film.kurz());
        Eigenschaften muell = Eigenschaften.aus(EigenschaftenDienst.analysiere(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9},
                "x.bin"));
        p.pruefe("Bytes ohne erkennbares Format: nicht lesbar, mit Grund", !muell.ok() && muell.hinweis() != null
                && muell.hinweis().contains("ORDX-0102"), muell.hinweis());
    }

    private static String zeilen(Eigenschaften e) {
        StringBuilder b = new StringBuilder();
        for (String[] z : e.zeilen()) {
            b.append(b.length() == 0 ? "" : " | ").append(z[0]).append(": ").append(z[1]);
        }
        return b.toString();
    }

    // ================================================================ 2 Dienst

    private static FakeJdbc.Anweisung letzte(FakeJdbc fake, String teil) {
        FakeJdbc.Anweisung aus = null;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(java.util.Locale.ROOT).contains(teil.toLowerCase(java.util.Locale.ROOT))) {
                aus = a;
            }
        }
        return aus;
    }

    private static int zaehle(FakeJdbc fake, String teil) {
        int n = 0;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(java.util.Locale.ROOT).contains(teil.toLowerCase(java.util.Locale.ROOT))) {
                n++;
            }
        }
        return n;
    }

    private static void dienst(Pruefer p, String basis) throws Exception {
        p.abschnitt("2 Der Dienst gegen den Stellvertreter");
        FakeJdbc fake = new FakeJdbc();
        fake.adressenAnfang = basis;
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        Mediatabelle tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
        p.gleich("ORDX in der Datenbank", "1.0.0", s.jetzt("ordx", EigenschaftenDienst::ordx));

        Medium m = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 1));
        StringBuilder b = new StringBuilder();
        for (Fassung f : m.fassungen()) {
            b.append(b.length() == 0 ? "" : " | ").append(f.bezeichnung()).append(": ").append(f.eig().leer() ? "–"
                    : f.eig().kurz());
        }
        p.gleich("ein Medium kommt mit den Eigenschaften seiner Fassungen; die Adresse hat noch keine", "Original:"
                + " 1920 × 1080 · 1:01 · MP4 | Ohne Stimme: 1920 × 1080 · 1:01 · MP4 | Standbild: 640 × 360 · JFIF |"
                + " Standbild im Netz: –", b.toString());
        p.gleich("wer gelesen hat und wann", "25.12.2026 06:30 · ORDX in der Datenbank", m.fassungen().get(0).gelesen());
        Fassung netz = m.fassungen().get(3);
        p.gleich("eine einzelne Fassung nach ihrer Nummer", "Standbild im Netz · URL", s.jetzt("fassung", a -> {
            Fassung x = BibliothekDienst.fassung(a, T, netz.id());
            return x == null ? null : x.bezeichnung() + " · " + x.speicherart();
        }));

        fake.vergessen();
        p.gleich("eine verwiesene Fassung liest die Datenbank", "GELESEN", s.jetzt("lies", a ->
                EigenschaftenDienst.lies(a, T, 11)));
        p.pruefe("über mdb_eigenschaften.lies, abgeschlossen mit COMMIT, ohne die Datei ins Studio zu holen",
                zaehle(fake, "mdb_eigenschaften.lies(") == 1 && zaehle(fake, "COMMIT") == 1 && zaehle(fake,
                "SELECT zeiger") == 0 && zaehle(fake, "ablegen") == 0, fake.ausgefuehrt().size() + " Anweisungen");

        fake.vergessen();
        p.gleich("eine Adresse liest das Studio: abrufen, mit der Engine lesen, ablegen", "GELESEN", s.jetzt("lies",
                a -> EigenschaftenDienst.lies(a, T, netz.id())));
        String[] abgelegt = fake.abgelegt(netz.id());
        Eigenschaften e = Eigenschaften.aus(abgelegt == null ? null : abgelegt[0]);
        p.pruefe("abgelegt ist die Antwort der Engine, als vom Studio gelesen", abgelegt != null && e.ok()
                && "640 × 360 · PNGF".equals(e.kurz()) && "STUDIO".equals(abgelegt[2]) && zaehle(fake,
                "mdb_eigenschaften.ablegen(") == 1 && zaehle(fake, "COMMIT") == 1, abgelegt == null ? "nichts"
                : e.kurz() + " · " + abgelegt[2]);

        long fehlt = s.jetzt("fassung", a -> MedienDienst.fassung(a, T, 2, Inhalt.adresse("Fehlt", basis
                + "fehlt.png"), null));
        p.gleich("eine Adresse, die nicht antwortet: nicht lesbar – und der Grund steht an der Fassung",
                "NICHT_LESBAR · true", s.jetzt("lies", a -> EigenschaftenDienst.lies(a, T, fehlt)) + " · "
                + String.valueOf(Eigenschaften.aus(fake.abgelegt(fehlt)[0]).hinweis()).startsWith("Die Adresse ließ sich"
                + " nicht abrufen"));
        p.info("Grund: " + Eigenschaften.aus(fake.abgelegt(fehlt)[0]).hinweis());

        fake.vergessen();
        EigenschaftenDienst.Lauf lauf = s.jetzt("nachlesen", a -> EigenschaftenDienst.nachlesen(a, T, false, null));
        p.gleich("Nachlesen: Die Datenbank hat nichts zu tun, dem Studio bleibt die Adresse, die nicht antwortet",
                "0 · 0 · 1", lauf.inDatenbank() + " · " + lauf.imStudio() + " · " + lauf.nichtLesbar());
        p.info(lauf.text());
        List<String> gemeldet = Collections.synchronizedList(new ArrayList<>());
        EigenschaftenDienst.Lauf alle = s.jetzt("nachlesen", a -> EigenschaftenDienst.nachlesen(a, T, true, (i, n, was)
                -> gemeldet.add(i + "/" + n + " " + was)));
        p.gleich("Nachlesen mit „alle“: 120 liest die Datenbank, zwei Adressen das Studio – eine davon nicht lesbar",
                "120 · 1 · 1", alle.inDatenbank() + " · " + alle.imStudio() + " · " + alle.nichtLesbar());
        p.pruefe("der Melder hört beim Teil im Studio mit", gemeldet.size() == 3 && gemeldet.get(2).startsWith("2/2"),
                gemeldet.toString());
        p.info(alle.text());

        fake.vergessen();
        p.gleich("was einem Medium noch fehlt: Der Stellvertreter nennt von sich aus nichts", 0, s.jetzt("ergänzen",
                a -> EigenschaftenDienst.ergaenze(a, T, 2)));
        fake.offeneNennen = true;
        p.gleich("nennt er es, liest der Dienst genau das", 1, s.jetzt("ergänzen", a -> EigenschaftenDienst.ergaenze(a,
                T, 2)));
        fake.offeneNennen = false;

        // die Abfragen der Suche mit Filter
        Filter filter = new Filter("FILM", 60_000L, 300_000L, 1920, 1080, null, "MP4");
        fake.antwort("ctx_doc.snippet(index_name", (q, w) -> FakeJdbc.zeilen());
        fake.antwort("m.medium_id IS NOT NULL", (q, w) -> FakeJdbc.zeilen(new Object[] {new BigDecimal(5),
            "VIDEOS_CTX/E05", "Thesaurus", "FILM"}));
        fake.vergessen();
        Suchausdruck q = Suchausdruck.aus("Hafen");
        s.jetzt("suchen", a -> SucheDienst.medien(a, T, q, null, filter, 100));
        FakeJdbc.Anweisung mit = letzte(fake, "CONTAINS(m.kennung");
        p.pruefe("Suche mit Filter: die Art am Medium, Dauer, Bildgröße und Format an einer gelesenen Fassung",
                mit != null && mit.sql().contains("CONTAINS(m.kennung, ?, 1) > 0 AND m.art = ? AND EXISTS (SELECT 1 FROM"
                + " erklaervideo_fassung f WHERE f.medium_id = m.medium_id AND JSON_VALUE(f.eigenschaften, '$.status')"
                + " IN ('OK', 'WARNUNG')") && mit.sql().contains("'$.dauer_ms' RETURNING NUMBER) >= ?") && mit.sql().contains(
                "'$.format') = ?)"), mit == null ? "keine" : mit.sql().substring(mit.sql().indexOf("FROM (")));
        p.gleich("die Werte in der Reihenfolge der Fragezeichen", "[ERKLAERVIDEO_SX, " + q.fuerAusschnitt() + ", [[, ]],"
                + "  … , " + q.fuerMedien(null) + ", FILM, 60000, 300000, 1920, 1080, MP4, 100]", mit == null ? null
                : mit.binde().toString());
        s.jetzt("suchen", a -> SucheDienst.medien(a, T, q, null, 100));
        FakeJdbc.Anweisung ohne = letzte(fake, "CONTAINS(m.kennung");
        p.pruefe("ohne Filter ist die Abfrage die von E1", ohne != null && !ohne.sql().contains("EXISTS")
                && !ohne.sql().contains("m.art = ?") && ohne.binde().size() == 7, ohne == null ? "keine"
                : String.valueOf(ohne.binde().size()));
        List<SucheDienst.Treffer> nur = s.jetzt("filtern", a -> SucheDienst.gefiltert(a, T, new Filter(null, null, null,
                null, null, 720, null), 100));
        FakeJdbc.Anweisung g = letzte(fake, "m.medium_id IS NOT NULL");
        p.pruefe("ohne Suchwort: die Medien, die der Filter durchlässt, nach Titel – Bewertung 0, kein Ausschnitt",
                nur.size() == 1 && nur.get(0).bewertung() == 0 && nur.get(0).ausschnitt() == null && g != null
                && g.sql().contains("LEAST(JSON_VALUE(f.eigenschaften, '$.breite' RETURNING NUMBER),"
                + " JSON_VALUE(f.eigenschaften, '$.hoehe' RETURNING NUMBER)) < ?") && g.sql().contains("ORDER BY m.titel,"
                + " m.kennung") && g.binde().toString().equals("[720, 100]"), g == null ? "keine" : g.binde()
                .toString());
        Map<Long, String> merkmale = s.jetzt("merkmale", a -> SucheDienst.merkmale(a, T, List.of(5L, 15L, 999L)));
        p.gleich("die Eigenschaften der Hauptfassungen zu einer Liste von Medien", "2 · 1920 × 1080 · 1:07 · MP4",
                merkmale.size() + " · " + Eigenschaften.aus(merkmale.get(5L)).kurz());
        p.gleich("die Formate für den Filter", "[JFIF, MP4]", s.jetzt("formate", a -> EigenschaftenDienst.formate(a,
                T)).toString());
        p.pruefe("ein leerer Filter filtert nicht", Filter.KEINER.leer() && !filter.leer() && !new Filter("BILD", null,
                null, null, null, null, null).fassung(), null);
        v.schliessen();
    }

    // ================================================================ 3 Bibliothek

    private static void bibliothek(Pruefer p, String basis) throws Exception {
        p.abschnitt("3 Bibliothek: Blatt „Fassungen“");
        Melder melder = C1SmokeTest.melder(p);
        FakeJdbc fake = new FakeJdbc();
        fake.adressenAnfang = basis;
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        JFrame[] fenster = new JFrame[1];
        Modul m = E3Bibliothek.neu(s, fenster);
        try {
            p.gleich("das erste Medium ist gewählt", "VIDEOS_CTX/E01", E3Bibliothek.medium(m));
            E3Bibliothek.waehleFassung(m, "Original");
            p.gleich("Fassung „Original“: Format, Bild, Dauer, Ton, Metadaten – und wer gelesen hat", "[Format: Film ·"
                    + " MP4 · video/mp4, Bild: 1920 × 1080 Punkte · 30 Bilder/s · avc1 · 24 Bit, Dauer: 1:01 ·"
                    + " 2.934 kbit/s, Ton: MP4A · 48 kHz · 2 Kanäle · 16 Bit, Metadaten: MP4-ILST, Gelesen: 25.12.2026"
                    + " 06:30 · ORDX in der Datenbank]", E3Bibliothek.eigenschaften(m).toString());
            E3Bibliothek.waehleFassung(m, "Ohne Stimme");
            p.pruefe("Fassung „Ohne Stimme“: ohne Ton", E3Bibliothek.eigenschaften(m).contains("Ton: ohne Ton"),
                    E3Bibliothek.eigenschaften(m).toString());
            E3Bibliothek.waehleFassung(m, "Standbild im Netz");
            p.gleich("die Adresse: noch nicht gelesen; beide Schalter sind frei", "[Eigenschaften: noch nicht gelesen –"
                    + " „Eigenschaften lesen“ holt sie] · lesen alle", E3Bibliothek.eigenschaften(m) + " · "
                    + E3Bibliothek.schalter(m));
            long netz = E3Bibliothek.fassung(m);
            fake.vergessen();
            E3Bibliothek.lesen(m);
            E3Bibliothek.waehleFassung(m, "Standbild im Netz");
            p.gleich("„Eigenschaften lesen“: Das Studio ruft die Adresse ab, und das Blatt zeigt, was es fand",
                    "[Format: Bild · PNGF · image/png, Bild: 640 × 360 Punkte · DEFLATE · 32BITRGBA, Befunde: Dateiendung"
                    + " .jpg passt nicht zum Inhalt (PNGF), Gelesen: 25.12.2026 07:01 · das Studio, mit der Engine von"
                    + " ORDX]", E3Bibliothek.eigenschaften(m).toString());
            p.pruefe("die Meldung sagt es; abgelegt wurde für diese Fassung", E3Bibliothek.meldung(m).equals(
                    "Eigenschaften der Fassung „Standbild im Netz“ gelesen.") && fake.abgelegt(netz) != null,
                    E3Bibliothek.meldung(m));
            Thread.sleep(200);
            D2Ansicht.bild(fenster[0].getRootPane(), "e3_bibliothek.png", melder);

            E3Bibliothek.waehleFassung(m, "Standbild");
            fake.vergessen();
            E3Bibliothek.lesen(m);
            p.pruefe("„Eigenschaften lesen“ an einer eingelagerten Fassung: Das liest die Datenbank", zaehle(fake,
                    "mdb_eigenschaften.lies(") == 1 && zaehle(fake, "mdb_eigenschaften.ablegen(") == 0
                    && E3Bibliothek.meldung(m).equals("Eigenschaften der Fassung „Standbild“ gelesen."),
                    E3Bibliothek.meldung(m));
            fake.vergessen();
            E3Bibliothek.nachlesen(m);
            p.pruefe("„Alle nachlesen“: ruft mdb_eigenschaften.nachlesen für die Mediatabelle und meldet das Ergebnis",
                    zaehle(fake, "mdb_eigenschaften.nachlesen(") == 1 && E3Bibliothek.meldung(m).startsWith(
                    "ERKLAERVIDEO: Es gab nichts nachzulesen"), E3Bibliothek.meldung(m));

            // Nachgezogen am 25.12.2026: Am Bildschirm (1536 × 864 Punkte, Fenster maximiert) lagen die Schalter über
            // den Feldern. Die Bilder der Prüfung waren 1600 × 900 groß – da fiel es nicht auf.
            E3Bibliothek.waehleFassung(m, "Original");
            p.gleich("niedriges Fenster (1426 × 640): Kein Schalter ist abgeschnitten, keiner liegt über Tabelle oder"
                    + " Feldern", "[]", E3Bibliothek.auslegung(m, fenster[0], 1426, 640).toString());
            p.gleich("dort stehen die sieben Schalter des Blatts in zwei Zeilen", "2", String.valueOf(E3Bibliothek
                    .schalterzeilen(m)));
            // seit 0.14.3: Hier schrumpften alle sieben Spalten der Tabelle, bis keine mehr zu lesen war
            p.gleich("dort ist in der Tabelle der Fassungen kein Kopf und kein Wert gekürzt", "[]", E3Bibliothek.gekuerzt(m)
                    .toString());
            D2Ansicht.bild(fenster[0].getRootPane(), "e3_bibliothek_klein.png", melder);
            p.gleich("schmales Fenster (1010 × 560): ebenso – die Schalter brechen um, das Blatt rollt", "[]",
                    E3Bibliothek.auslegung(m, fenster[0], 1010, 560).toString());
            p.gleich("großes Fenster (1600 × 900): ebenso, in der Tabelle ist höchstens der Ort gekürzt", "[] · true",
                    E3Bibliothek.auslegung(m, fenster[0], 1600, 900) + " · " + List.of("Ort").containsAll(E3Bibliothek
                            .gekuerzt(m)));
            E3Bibliothek.auslegung(m, fenster[0], 2100, 900);
            p.gleich("sehr breit (2100 × 900): alle sieben Spalten sind da, nichts ist gekürzt", "#, Bezeichnung, Haupt,"
                    + " Speicherart, Ort, Typ, Größe · []", E3Bibliothek.spalten(m) + " · " + E3Bibliothek.gekuerzt(m));
        } finally {
            E3Bibliothek.schliessen(m, fenster[0]);
            v.schliessen();
        }
    }

    // ================================================================ 4 Suche

    private static void suche(Pruefer p) throws Exception {
        p.abschnitt("4 Suche: Filter nach Art, Dauer, Bildgröße und Format");
        Melder melder = C1SmokeTest.melder(p);
        FakeJdbc fake = new FakeJdbc();
        fake.antwort("from mdb_suche_v", (q, b) -> FakeJdbc.zeilen(
                new Object[] {T, "MEDIEN", "ERKLAERVIDEO_SX", "INDEXED", new BigDecimal(0), new BigDecimal(0), null},
                new Object[] {T, "MARKEN", "ERKLAERVIDEO_MARKE_SX", "INDEXED", new BigDecimal(0), new BigDecimal(0),
                    null}));
        fake.antwort("ctx_doc.snippet(index_name", (q, b) -> FakeJdbc.zeilen(
                new Object[] {new BigDecimal(5), "VIDEOS_CTX/E05", "Thesaurus", "FILM", new BigDecimal(89),
                    "Der [[Thesaurus]] zeigt verwandte Wörter als Netz."}));
        fake.antwort("_marke where contains(text", (q, b) -> FakeJdbc.zeilen(
                new Object[] {new BigDecimal(5), "KAPITEL", new BigDecimal(8000), "Thesaurus laden", new BigDecimal(40)}));
        fake.antwort("m.medium_id IS NOT NULL", (q, b) -> FakeJdbc.zeilen(
                new Object[] {new BigDecimal(15), "VIDEOS_GEOTIFF/E05", "Auswertung", "FILM"},
                new Object[] {new BigDecimal(1), "VIDEOS_CTX/E01", "Rundgang", "FILM"},
                new Object[] {new BigDecimal(5), "VIDEOS_CTX/E05", "Thesaurus", "FILM"}));
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        Modul m = E2Zugang.neu();
        JFrame[] f = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            m.sitzungGeaendert(s);
            f[0] = new JFrame("E3 · Suche");
            f[0].getContentPane().setLayout(new BorderLayout());
            f[0].getContentPane().add(m.ansicht(), BorderLayout.CENTER);
            f[0].setSize(1500, 900);
            f[0].setVisible(true);
            m.gezeigt();
        });
        try {
            D2Ansicht.warte(() -> E2Zugang.fertig(m) && E2Zugang.stand(m).size() > 1, 5000);
            p.gleich("vier Pillen, keine filtert; „Filter aufheben“ ist nicht zu sehen", "Art: alle | Dauer: beliebig |"
                    + " Bildgröße: beliebig | Format: alle · false", E2Zugang.filter(m) + " · "
                    + E2Zugang.filterWegZuSehen(m));
            p.gleich("das Format bietet an, was in den Fassungen vorkommt", "[alle, JFIF, MP4]",
                    E2Zugang.filterwerte(m, "FORMAT").toString());
            p.gleich("Art, Dauer und Bildgröße", "[alle, Film, Bild, Ton, Dokument, Sonstiges] · [beliebig, unter"
                    + " 1 Minute, 1 bis 5 Minuten, ab 5 Minuten] · [beliebig, kleiner als HD, ab HD (1280 × 720), ab"
                    + " Full HD (1920 × 1080), ab 4K (3840 × 2160)]", E2Zugang.filterwerte(m, "ART") + " · "
                    + E2Zugang.filterwerte(m, "DAUER") + " · " + E2Zugang.filterwerte(m, "GROESSE"));

            // ohne Suchwort: der Filter allein
            fake.vergessen();
            int n0 = E2Zugang.suchen(m);
            E2Zugang.filtere(m, "ART", "FILM");
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n0 && E2Zugang.fertig(m), 8000);
            p.gleich("„Art: Film“ ohne Suchwort: sucht sofort, zeigt die Medien nach Titel, ohne Bewertung",
                    "VIDEOS_GEOTIFF/E05 0 | VIDEOS_CTX/E01 0 | VIDEOS_CTX/E05 0", E2Zugang.treffer(m));
            FakeJdbc.Anweisung g = letzte(fake, "m.medium_id IS NOT NULL");
            p.pruefe("gefragt wurde ohne Text-Index, mit der Art als einziger Bedingung", g != null && zaehle(fake,
                    "CONTAINS(") == 0 && g.binde().toString().equals("[FILM, 100]"), g == null ? "keine"
                    : g.binde().toString());
            p.gleich("am Treffer steht, was ORDX über die Hauptfassung weiß", "1920 × 1080 · 1:20 · MP4",
                    E2Zugang.merkmale(m, 0));
            p.pruefe("die Unterzeile nennt den Filter; „Filter aufheben“ ist da", E2Zugang.unterzeile(m).contains(
                    "Filter Film: 3 Medien") && E2Zugang.filterWegZuSehen(m), E2Zugang.unterzeile(m));
            int n1 = E2Zugang.suchen(m);
            E2Zugang.filtere(m, "GROESSE", "FULLHD");
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n1 && E2Zugang.fertig(m), 8000);
            int n2 = E2Zugang.suchen(m);
            E2Zugang.filtere(m, "DAUER", "MITTEL");
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n2 && E2Zugang.fertig(m), 8000);
            g = letzte(fake, "m.medium_id IS NOT NULL");
            p.gleich("dazu „ab Full HD“ und „1 bis 5 Minuten“: jede Wahl sucht neu, die Werte in ihrer Reihenfolge",
                    "[FILM, 60000, 300000, 1920, 1080, 100]", g == null ? null : g.binde().toString());
            D2Ansicht.warte(() -> E2Zugang.bilder(m) == 3, 5000);
            Thread.sleep(200);
            D2Ansicht.bild(f[0].getRootPane(), "e3_suche.png", melder);

            // mit Suchwort
            fake.vergessen();
            int n3 = E2Zugang.suchen(m);
            E2Zugang.suche(m, "Thesaurus", false);
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n3 && E2Zugang.fertig(m), 8000);
            FakeJdbc.Anweisung mit = letzte(fake, "CONTAINS(m.kennung");
            p.pruefe("mit Suchwort und Filter: Volltext und Filter in einer Abfrage; der Treffer hat Bewertung, Stelle"
                    + " und Eigenschaften", mit != null && mit.sql().contains("AND m.art = ? AND EXISTS")
                    && E2Zugang.treffer(m).equals("VIDEOS_CTX/E05 89 K8000") && "1920 × 1080 · 1:07 · MP4".equals(
                    E2Zugang.merkmale(m, 0)), E2Zugang.treffer(m) + " · " + E2Zugang.merkmale(m, 0));
            p.pruefe("die Unterzeile nennt Wort und Filter", E2Zugang.unterzeile(m).contains("„Thesaurus“ · Filter Film"
                    + " · 1 bis 5 Minuten · ab Full HD (1920 × 1080): 1 Medium, 1 Stelle"), E2Zugang.unterzeile(m));
            fake.vergessen();
            int n4 = E2Zugang.suchen(m);
            E2Zugang.filterAufheben(m);
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n4 && E2Zugang.fertig(m), 8000);
            FakeJdbc.Anweisung ohne = letzte(fake, "CONTAINS(m.kennung");
            p.pruefe("„Filter aufheben“ mit Suchwort: sucht neu, jetzt ohne Filter", ohne != null && !ohne.sql()
                    .contains("EXISTS") && E2Zugang.filter(m).equals("Art: alle | Dauer: beliebig | Bildgröße: beliebig |"
                    + " Format: alle") && !E2Zugang.filterWegZuSehen(m), E2Zugang.filter(m));

            // Filter weg und kein Wort: die Liste ist wieder leer
            E2Zugang.filtere(m, "FORMAT", "MP4");
            D2Ansicht.warte(() -> E2Zugang.fertig(m), 8000);
            E2Zugang.tippe(m, "");
            int n5 = E2Zugang.suchen(m);
            E2Zugang.filtere(m, "FORMAT", "JFIF");
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n5 && E2Zugang.fertig(m), 8000);
            p.pruefe("Format „JFIF“ ohne Suchwort: der Filter allein", E2Zugang.unterzeile(m).contains("Filter JFIF:"),
                    E2Zugang.unterzeile(m));
            fake.vergessen();
            E2Zugang.filterAufheben(m);
            D2Ansicht.warte(() -> E2Zugang.fertig(m), 8000);
            p.pruefe("„Filter aufheben“ ohne Suchwort: die Liste ist leer, gefragt wird nichts", E2Zugang.treffer(m)
                    .equals("–") && fake.ausgefuehrt().isEmpty() && String.valueOf(E2Zugang.leer(m)).startsWith(
                    "Ein Wort oder mehrere eingeben"), E2Zugang.treffer(m) + " · " + fake.ausgefuehrt().size());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                m.sitzungGeaendert(null);
                f[0].dispose();
            });
            v.schliessen();
        }
    }

    // ================================================================ 5 Betrachter

    private static void betrachter(Pruefer p) throws Exception {
        p.abschnitt("5 Betrachter: die Kopfzeile");
        FakeJdbc fake = new FakeJdbc();
        fake.inhalt(11, D1Zugang.muster(2_600_000));
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        Mediatabelle tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
        Medium m = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 1));
        JFrame[] fenster = new JFrame[1];
        List<Probeabspieler> spieler = Collections.synchronizedList(new ArrayList<>());
        Modul b = E2Betrachter.neu(s, null, fenster);
        try {
            SwingUtilities.invokeAndWait(() -> {
                D2Zugang.probeEinsetzen(b, spieler);
                E2Betrachter.oeffnen(b, tab, m, null);
            });
            D2Ansicht.warte(() -> D2Zugang.film(b) != null && !D2Zugang.laedt(b), 8000);
            String kopf = E2Betrachter.kopfzeile(b);
            p.pruefe("die Zeile unter dem Titel nennt Maße, Dauer und Format der Fassung", kopf != null
                    && kopf.endsWith(" · 1920 × 1080 · 1:01 · MP4"), kopf);
            Medium neu = new Medium(m.id(), m.kennung(), m.titel(), m.art(), m.schlagworte(), m.sprache(), m.dauerMs(),
                    m.textQuelle(), m.textDatei(), m.textSha256(), m.textGeladen(), m.textZeichen(), m.angelegt(),
                    m.geaendert(), m.eigene(), anders(m.fassungen()), m.marken(), m.text());
            int vorher = spieler.size();
            SwingUtilities.invokeAndWait(() -> E2Betrachter.oeffnen(b, tab, neu, null));
            Thread.sleep(300);
            p.pruefe("neu gelesene Eigenschaften sind kein anderer Inhalt: Der Film wird nicht neu geladen",
                    spieler.size() == vorher && !D2Zugang.laedt(b) && String.valueOf(E2Betrachter.kopfzeile(b))
                    .endsWith(" · 1280 × 720 · 1:01 · MP4"), spieler.size() + " Abspieler · "
                    + E2Betrachter.kopfzeile(b));
        } finally {
            E2Betrachter.schliessen(b, fenster[0]);
            v.schliessen();
        }
    }

    /** Dieselben Fassungen, an denen nur die Eigenschaften anders gelesen sind. */
    private static List<Fassung> anders(List<Fassung> l) {
        List<Fassung> aus = new ArrayList<>();
        for (Fassung f : l) {
            aus.add(new Fassung(f.id(), f.bezeichnung(), f.haupt(), f.speicherart(), f.quelle(), f.datei(), f.url(),
                    f.dateiname(), f.mime(), f.bytes(), f.sha256(), f.position(), f.angelegt(), f.geaendert(),
                    f.eigenschaften() == null ? null : f.eigenschaften().replace("\"breite\":1920,\"hoehe\":1080",
                    "\"breite\":1280,\"hoehe\":720"), "25.12.2026 08:00", f.gelesenVon()));
        }
        return aus;
    }

    // ================================================================ 6 Versionen und Skripte

    private static void skripte(Pruefer p) throws Exception {
        p.abschnitt("6 Versionen und Skripte");
        p.pruefe("Studio ab 0.11.0, Schema ab 0.5.1", Version.mindestens("0.11.0") && Version.SCHEMA_ERWARTET
                .compareTo("0.5.1") >= 0, Version.STUDIO + " · " + Version.SCHEMA_ERWARTET + " · "
                + Version.SCHEMA_STAND);
        File db = new File("db");
        if (!db.isDirectory()) {
            p.info("Der Ordner db/ liegt nicht im Arbeitsverzeichnis – die Skripte werden nicht geprüft.");
            return;
        }
        String info = lies(new File(db, "20_katalog/20_mdb_info.sql"));
        p.pruefe("mdb_info nennt dieselbe Version und denselben Stand wie das Studio", info.contains("c_version   "
                + "CONSTANT VARCHAR2(20) := '" + Version.SCHEMA_ERWARTET + "'") && info.contains("c_stand     CONSTANT"
                + " VARCHAR2(20) := '" + Version.SCHEMA_STAND + "'"), null);
        for (String skript : List.of("install.sql", Pruefstand.NACHTRAG)) {
            List<String> fehlt = new ArrayList<>();
            int n = 0;
            Matcher m = Pattern.compile("(?m)^@(db/\\S+\\.sql)\\s*$").matcher(lies(new File(db, skript)));
            while (m.find()) {
                n++;
                if (!new File(m.group(1)).isFile()) {
                    fehlt.add(m.group(1));
                }
            }
            p.pruefe("db/" + skript + ": jede der " + n + " aufgerufenen Dateien ist da", n > 0 && fehlt.isEmpty(),
                    fehlt.toString());
        }
        String nachtrag = lies(new File(db, Pruefstand.NACHTRAG));
        String install = lies(new File(db, "install.sql"));
        p.pruefe("Installation und Nachtrag übersetzen MDB_EIGENSCHAFTEN vor Generator, Lader und MDB_MEDIEN",
                vor(install, "32b_mdb_eigenschaften.sql", "33_mdb_tabellen.sql") && vor(install,
                "32b_mdb_eigenschaften.sql", "44_mdb_laden.sql") && vor(nachtrag, "32b_mdb_eigenschaften.sql",
                "33_mdb_tabellen.sql") && vor(nachtrag, "33_mdb_tabellen.sql", "60_mdb_medien.sql") && vor(nachtrag,
                "24_mdb_fehler.sql", "32b_mdb_eigenschaften.sql"), null);
        p.pruefe("der Nachtrag rüstet erst nach, liest dann nach und schließt je Mediatabelle ab", vor(nachtrag,
                "mdb_tabellen.nachruesten(t.name);", "mdb_eigenschaften.nachlesen(t.name, 'N', l_g, l_n, l_o);")
                && vor(nachtrag, "alle Objekte gueltig", "mdb_tabellen.nachruesten(t.name);") && nachtrag.contains(
                "mdb_eigenschaften.nachlesen(t.name, 'N', l_g, l_n, l_o);\n    COMMIT;"), null);
        String paket = lies(new File(db, "30_generator/32b_mdb_eigenschaften.sql"));
        p.pruefe("MDB_EIGENSCHAFTEN ruft ORDX dynamisch (übersetzt auch ohne ORDX) und liest mit „tiefe=struktur“",
                paket.contains("CREATE OR REPLACE PACKAGE BODY mdb_eigenschaften") && paket.contains(
                ":2 := ordx.ordx_format.analysieren(l_b, :3, :4); END;") && paket.contains(
                ":2 := ordx.ordx_format.analysieren(l_f, :3, :4); END;") && paket.contains("c_optionen   CONSTANT"
                + " VARCHAR2(30) := '" + EigenschaftenDienst.OPTIONEN + "'") && !Pattern.compile(
                "(?m)^\\s*[a-z_]+\\s*:=\\s*ordx\\.").matcher(paket).find(), null);
        String generator = lies(new File(db, "30_generator/33_mdb_tabellen.sql"));
        p.pruefe("der Generator: drei Spalten, Prüfbedingung IS JSON, Sicht mit den Werten als Spalten, nachruesten",
                generator.contains("'  eigenschaften    CLOB,'") && generator.contains("'  eig_gelesen_am   DATE,'")
                && generator.contains("'  eig_gelesen_von  VARCHAR2(10),'") && generator.contains(
                "_fassung_eig_ck CHECK (eigenschaften IS JSON)") && generator.contains("JSON_VALUE(f.eigenschaften,"
                + " ''$.dauer_ms'' RETURNING NUMBER) AS eig_dauer_ms") && generator.contains("PROCEDURE"
                + " nachruesten(p_name VARCHAR2) IS"), null);
        p.pruefe("der Trigger der Fassungen lässt geaendert_am, wenn nur Eigenschaften geschrieben werden",
                generator.contains("'  ELSIF NOT UPDATING(''EIGENSCHAFTEN'') THEN'"), null);
        String lader = lies(new File(db, "40_lader/44_mdb_laden.sql"));
        String medien = lies(new File(db, "60_medien/60_mdb_medien.sql"));
        p.gleich("Lader und MDB_MEDIEN lesen, sobald eine Fassung entsteht oder ihr Inhalt wechselt", "4 · 2",
                zaehle(lader, "mdb_eigenschaften.inhalt_neu(") + " · " + zaehle(medien, "mdb_eigenschaften.inhalt_neu("));
        p.pruefe("die überholten Nachträge verweisen auf den neuesten und ändern nichts", lies(new File(db,
                "nachtrag_0.5.0.sql")).contains("@db/" + Pruefstand.NACHTRAG) && !lies(new File(db, "nachtrag_0.5.0.sql"))
                .contains("\n@db/") && new File(db, "nachtrag_0.5.0_system.sql").isFile(), null);
        boolean ascii = true;
        for (String d : List.of("30_generator/32b_mdb_eigenschaften.sql", Pruefstand.NACHTRAG,
                "30_generator/33_mdb_tabellen.sql")) {
            for (byte x : Files.readAllBytes(new File(db, d).toPath())) {
                ascii &= x >= 0 && x != '\r';
            }
        }
        p.pruefe("die neuen Skripte sind reines ASCII mit Zeilenenden LF", ascii, null);
    }

    private static int zaehle(String text, String teil) {
        int n = 0;
        for (int i = text.indexOf(teil); i >= 0; i = text.indexOf(teil, i + 1)) {
            n++;
        }
        return n;
    }

    private static boolean vor(String text, String erst, String dann) {
        int a = text.indexOf(erst);
        int b = text.indexOf(dann);
        return a >= 0 && b > a;
    }

    private static String lies(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
