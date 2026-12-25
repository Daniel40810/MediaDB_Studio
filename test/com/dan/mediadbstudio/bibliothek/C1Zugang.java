package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Seite;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Die Prüfungen von {@code C1SmokeTest} und der Teil von {@code C1Check}, der das Modul bedient – im Paket des
 * Moduls, weil sie dieselben Methoden rufen wie Pille, Suchfeld, Liste und Schalter.
 */
public final class C1Zugang {

    /** Wohin die Ergebnisse gehen (der {@code Pruefer} der Prüfklasse). */
    public interface Melder {
        void abschnitt(String titel);

        void pruefe(String name, boolean ok, String detail);

        void gleich(String name, Object soll, Object ist);

        void info(String text);
    }

    /** Was die Prüfungen vom Stellvertreter der Datenbank brauchen. */
    public interface Stellvertreter {
        void vergessen();

        /** Alle ausgeführten Anweisungen mit ihren Bindewerten, in der Reihenfolge des Laufs. */
        List<String> anweisungen();

        /** Setzt die Zahl der Medien in ERKLAERVIDEO. */
        void medien(int anzahl);

        void antwort(String teil, List<Object[]> zeilen);

        void scheitert(String teil, String meldung);

        void alteVersion();

        void zuruecksetzen();
    }

    /** Was {@code C1Check} vom Modul an der echten Datenbank wissen will. */
    public record Befund(int medien, long treffer, String bereich, String kennung, String kopfName, String kopfZeile,
            int fassungen, int marken, int textZeichen, int eigene, long msListe, long msMedium, String meldung,
            int trefferSuche, String bereichSuche) {
    }

    private C1Zugang() {
    }

    public static void pruefen(Melder p, Sitzung s, Stellvertreter f) throws Exception {
        dienst(p, s, f);
        modul(p, s, f);
    }

    // ================================================================ 1 Datenschicht

    private static void dienst(Melder p, Sitzung s, Stellvertreter f) throws Exception {
        p.abschnitt("1 Datenschicht");
        Stand st = s.jetzt("katalog", BibliothekDienst::katalog);
        Mediatabelle e = st.tabelle("ERKLAERVIDEO");
        p.pruefe("Katalog: ERKLAERVIDEO angelegt, FOTO im Entwurf", e != null && e.angelegt()
                && st.tabelle("FOTO") != null && !st.tabelle("FOTO").angelegt(), st.schemaVersion());

        f.vergessen();
        Seite alle = s.jetzt("liste", a -> BibliothekDienst.liste(a, "erklaervideo", null, 0));
        p.gleich("Liste ohne Suche: 40 Medien auf einer Seite", "40 · 40 · 1 · 1–40 von 40", alle.treffer() + " · "
                + alle.eintraege().size() + " · " + alle.seiten() + " · " + alle.bereich());
        p.gleich("zwei Anweisungen: Zahl der Treffer, dann die Zeilen", 2, f.anweisungen().size());
        p.pruefe("die Zeilen kommen seitenweise: OFFSET ? ROWS FETCH NEXT ? ROWS ONLY mit [0, 200]",
                f.anweisungen().get(1).contains("OFFSET ? ROWS FETCH NEXT ? ROWS ONLY")
                        && f.anweisungen().get(1).endsWith("[0, 200]"), f.anweisungen().get(1));
        p.gleich("erste Zeile: Kennung, Titel, Art, Dauer, Fassungen", "VIDEOS_CTX/E01 · Rundgang · FILM · 1:01 · 4"
                + " · BFILE BLOB URL", zeile(alle, 0));

        f.vergessen();
        Seite eins = s.jetzt("suche", a -> BibliothekDienst.liste(a, "ERKLAERVIDEO", "  rundgang   ctx ", 0));
        p.gleich("Suche „rundgang ctx“: beide Worte müssen vorkommen", "1 · VIDEOS_CTX/E01 · rundgang   ctx",
                eins.treffer() + " · " + eins.eintraege().get(0).kennung() + " · " + eins.suche());
        p.pruefe("je Wort drei Bindewerte, die Worte nie im Text der Anweisung", f.anweisungen().get(0)
                .endsWith("[rundgang, rundgang, rundgang, ctx, ctx, ctx]") && !f.anweisungen().get(0).split(" \\[")[0]
                .toLowerCase().contains("rundgang"), f.anweisungen().get(0));
        p.gleich("Suche „rundgang“ über alle Reihen", 4L, s.jetzt("suche", a -> BibliothekDienst.liste(a,
                "ERKLAERVIDEO", "rundgang", 0)).treffer());
        p.gleich("Suche in den Schlagworten: ordsys", 10L, s.jetzt("suche", a -> BibliothekDienst.liste(a,
                "ERKLAERVIDEO", "ordsys", 0)).treffer());

        f.vergessen();
        Seite keine = s.jetzt("suche", a -> BibliothekDienst.liste(a, "ERKLAERVIDEO", "100%_a\\b", 0));
        p.pruefe("%, _ und \\ sind gewöhnliche Zeichen: maskiert gebunden, keine Treffer, keine zweite Anweisung",
                keine.treffer() == 0 && keine.eintraege().isEmpty() && f.anweisungen().size() == 1
                        && f.anweisungen().get(0).contains("[100\\%\\_a\\\\b,") && "keine Treffer".equals(keine.bereich()),
                String.valueOf(f.anweisungen()));
        p.gleich("höchstens fünf Suchworte", 5, BibliothekDienst.worte("a b c d e f g").size());

        f.medien(450);
        f.vergessen();
        Seite erste = s.jetzt("seite", a -> BibliothekDienst.liste(a, "ERKLAERVIDEO", "", 0));
        Seite dritte = s.jetzt("seite", a -> BibliothekDienst.liste(a, "ERKLAERVIDEO", "", 2));
        Seite hinten = s.jetzt("seite", a -> BibliothekDienst.liste(a, "ERKLAERVIDEO", "", 9));
        p.gleich("450 Medien: Seite 1 von 3", "200 · 1–200 von 450 · 3", erste.eintraege().size() + " · "
                + erste.bereich() + " · " + erste.seiten());
        p.gleich("Seite 3: die letzten 50", "50 · 401–450 von 450", dritte.eintraege().size() + " · " + dritte.bereich());
        p.pruefe("eine Seite hinter dem Ende liefert die letzte", hinten.nummer() == 2
                && f.anweisungen().get(5).endsWith("[400, 200]"), f.anweisungen().get(5));
        f.medien(40);

        f.vergessen();
        Medium m = s.jetzt("medium", a -> BibliothekDienst.medium(a, e, 1));
        p.gleich("Medium in vier Anweisungen: Kern, Fassungen, Marken, Text", 4, f.anweisungen().size());
        p.gleich("Kern", "VIDEOS_CTX/E01 · Rundgang · FILM · de · 61300 · VIDEOS_CTX · e01_ctx_rundgang.txt", m.kennung()
                + " · " + m.titel() + " · " + m.art() + " · " + m.sprache() + " · " + m.dauerMs() + " · " + m.textQuelle()
                + " · " + m.textDatei());
        p.gleich("eigene Spalten mit Titel und Wert", "Reihe=CTX Studio - Erklärvideos, Staffel=1 - Einstieg,"
                + " Stand der App=null, Erstellt am=24.12.2026", werte(m));
        p.pruefe("das Datum kommt als Text aus der Datenbank: TO_CHAR(erstellt, 'DD.MM.YYYY')",
                f.anweisungen().get(0).contains("reihe, staffel, stand, TO_CHAR(erstellt, 'DD.MM.YYYY') FROM erklaervideo_v"),
                f.anweisungen().get(0));
        p.gleich("vier Fassungen, die erste ist die Hauptfassung", "Original/BFILE/true, Ohne Stimme/BFILE/false,"
                + " Standbild/BLOB/false, Standbild im Netz/URL/false", fassungen(m));
        p.gleich("Ort einer Fassung je Speicherart", "VIDEOS_CTX / e01_ctx_rundgang.mp4 | in der Datenbank ·"
                + " e01_ctx_rundgang.jpg | https://raw.githubusercontent.com/Daniel40810/MediaDB_Studio/main/medien/"
                + "standbilder/e01_ctx_rundgang.jpg", m.fassungen().get(0).ort() + " | " + m.fassungen().get(2).ort()
                + " | " + m.fassungen().get(3).ort());
        p.pruefe("der Inhalt einer Fassung wird nicht gelesen", !f.anweisungen().get(1).toLowerCase().contains("inhalt")
                && !f.anweisungen().get(1).toLowerCase().contains("zeiger"), f.anweisungen().get(1));
        p.gleich("Marken: sieben Kapitel, zwei Stellen Text", "9 · 7", m.marken().size() + " · " + m.kapitel());
        p.pruefe("Text der Beschreibung", m.text() != null && m.text().startsWith("KENNUNG: E01\nTITEL: Rundgang")
                && m.textZeichen() == m.text().length(), m.textZeichen() + " Zeichen");
        p.pruefe("ein Medium, das es nicht gibt: null", s.jetzt("medium", a -> BibliothekDienst.medium(a, e, 9999))
                == null, null);

        // Zahl, Ja/Nein, Datum – und eine Spalte, die noch nicht angelegt ist
        Mediatabelle beleg = new Mediatabelle("BELEG", "Belege", null, "ANGELEGT", 1, List.of(
                new Spalte("BETRAG", "Betrag", "ZAHL", null, false, null, 1, true),
                new Spalte("BEZAHLT", "Bezahlt", "JANEIN", null, false, null, 2, true),
                new Spalte("TAG", "Tag", "DATUM", null, false, null, 3, true),
                new Spalte("SPAETER", "Später", "TEXT", 50, false, null, 4, false)));
        List<Object[]> kern = new ArrayList<>();
        kern.add(new Object[] {new BigDecimal(7), "B-7", "Rechnung", "DOKUMENT", null, null, null, null, null, null, null,
            null, "24.12.2026 10:00", null, new BigDecimal("12.50"), "N", "24.12.2026"});
        f.antwort("FROM beleg_v WHERE medium_id", kern);
        f.antwort("FROM beleg_fassung_v WHERE medium_id", new ArrayList<>());
        f.antwort("FROM beleg_marke WHERE medium_id", new ArrayList<>());
        f.antwort("SELECT text FROM beleg WHERE medium_id", new ArrayList<>());
        f.vergessen();
        Medium b = s.jetzt("medium", a -> BibliothekDienst.medium(a, beleg, 7));
        p.gleich("Zahl mit Komma, Ja/Nein in Worten, Datum", "Betrag=12,5, Bezahlt=Nein, Tag=24.12.2026", werte(b));
        p.pruefe("ohne Textdatei, ohne Fassungen und Marken, ohne Text", !b.mitTextdatei() && b.fassungen().isEmpty()
                && b.marken().isEmpty() && b.text() == null && b.textZeichen() == 0, null);
        p.pruefe("eine Spalte, die noch nicht angelegt ist, wird nicht gelesen", !f.anweisungen().get(0).toLowerCase()
                .contains("spaeter"), f.anweisungen().get(0));
        f.zuruecksetzen();

        f.vergessen();
        boolean abgelehnt = true;
        for (String boese : new String[] {"erklaervideo m; DROP TABLE x", "", "1A", "A-B", "A".repeat(31)}) {
            try {
                s.jetzt("böse", a -> BibliothekDienst.liste(a, boese, "", 0));
                abgelehnt = false;
            } catch (Exception x) {
                abgelehnt &= String.valueOf(x).contains("Kein gültiger Name");
            }
        }
        p.pruefe("ein Name, den der Generator nicht zulässt, kommt in keine Anweisung", abgelehnt
                && f.anweisungen().isEmpty(), String.valueOf(f.anweisungen()));
        p.gleich("Dauer lesbar", "1:12 · 1:02:03 · 0:00 · ", BibliothekDienst.dauer(72_300L) + " · "
                + BibliothekDienst.dauer(3_723_000L) + " · " + BibliothekDienst.dauer(0L) + " · "
                + BibliothekDienst.dauer(null));
        p.gleich("Art und Speicherart lesbar", "Film · Dokument · eingelagert · Verweis · Adresse",
                BibliothekDienst.artText("FILM") + " · " + BibliothekDienst.artText("DOKUMENT") + " · "
                        + BibliothekDienst.speicherText("BLOB") + " · " + BibliothekDienst.speicherText("BFILE") + " · "
                        + BibliothekDienst.speicherText("URL"));
    }

    private static String zeile(Seite s, int i) {
        BibliothekDienst.Eintrag e = s.eintraege().get(i);
        return e.kennung() + " · " + e.titel() + " · " + e.art() + " · " + BibliothekDienst.dauer(e.dauerMs()) + " · "
                + e.fassungen() + " · " + e.speicherarten();
    }

    private static String werte(Medium m) {
        List<String> l = new ArrayList<>();
        for (BibliothekDienst.Wert w : m.eigene()) {
            l.add(w.titel() + "=" + w.text());
        }
        return String.join(", ", l);
    }

    private static String fassungen(Medium m) {
        List<String> l = new ArrayList<>();
        for (Fassung x : m.fassungen()) {
            l.add(x.bezeichnung() + "/" + x.speicherart() + "/" + x.haupt());
        }
        return String.join(", ", l);
    }

    // ================================================================ 2 Modul

    private static void modul(Melder p, Sitzung s, Stellvertreter f) throws Exception {
        p.abschnitt("2 Modul Bibliothek");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        // erst lesen, wenn das Modul zu sehen ist
        BibliothekModul[] m = new BibliothekModul[1];
        JFrame[] fenster = new JFrame[1];
        f.vergessen();
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            m[0].sitzungGeaendert(s);
        });
        Thread.sleep(150);
        p.pruefe("verbunden, aber nicht zu sehen: nichts gelesen", m[0].veraltet() && f.anweisungen().isEmpty()
                && m[0].unterzeile().endsWith("noch nicht gelesen"), m[0].unterzeile());
        int vorher = m[0].ladungen();
        SwingUtilities.invokeAndWait(() -> fenster[0] = rahmen(m[0].ansicht(), 1600, 860));
        warte(() -> m[0].ladungen() > vorher && !m[0].laedt(), 5000);
        p.pruefe("sobald es zu sehen ist: gelesen", !m[0].veraltet() && m[0].seite() != null && m[0].medium() != null,
                m[0].unterzeile());
        p.gleich("zehn Anweisungen: Katalog 3, Seite 2, Medium 4, Vorschaubild 1 (seit D1)", 10, f.anweisungen().size());
        p.gleich("Pille: nur angelegte Mediatabellen, ERKLAERVIDEO gewählt", "1 · ERKLAERVIDEO · Mediatabelle:"
                + " ERKLAERVIDEO · Erklärvideos", m[0].tabellenwahl.werte().size() + " · " + m[0].tabelle() + " · "
                + m[0].tabellenwahl.text());
        p.gleich("Liste: 40 Zeilen, die erste gewählt, kein Blättern", "40 · 0 · 1–40 von 40 · false",
                m[0].liste.getRowCount() + " · " + m[0].liste.getSelectedRow() + " · " + m[0].bereich() + " · "
                        + m[0].weiter.isVisible());
        p.gleich("Zeile der Liste", "VIDEOS_CTX/E01 | Rundgang | Film | 1:01 | 4 · BFILE BLOB URL", zeile(m[0].liste, 0));
        p.gleich("Kopf des Detailblatts", "Rundgang | VIDEOS_CTX/E01 · Film · 1:01 · 4 Fassungen · 9 Marken",
                m[0].kopfName() + " | " + m[0].kopfZeile());
        p.gleich("Blatt Kern: Kennung, Art, Dauer", "VIDEOS_CTX/E01 · Film · 1:01  (61300 ms)", m[0].kern.wert("Kennung")
                + " · " + m[0].kern.wert("Art") + " · " + m[0].kern.wert("Dauer"));
        p.gleich("Blatt Kern: eigene Spalten nach ihrem Titel, leere mit Strich", "CTX Studio - Erklärvideos · – ·"
                + " 24.12.2026", m[0].eigene.wert("Reihe") + " · " + m[0].eigene.wert("Stand der App") + " · "
                + m[0].eigene.wert("Erstellt am"));
        p.gleich("Blatt Kern: Textdatei", "VIDEOS_CTX · e01_ctx_rundgang.txt", m[0].textdatei.wert("Quelle") + " · "
                + m[0].textdatei.wert("Datei"));
        bild(fenster[0], "c1_bibliothek.png", p);

        SwingUtilities.invokeAndWait(() -> m[0].reiter("Fassungen"));
        p.gleich("Blatt Fassungen: vier Zeilen, die erste gewählt und unten ausführlich", "4 · Original  ·  Hauptfassung"
                + " · VIDEOS_CTX · e01_ctx_rundgang.mp4", m[0].fassungenTabelle.getRowCount() + " · "
                + m[0].fassungFelder.wert("Fassung") + " · " + m[0].fassungFelder.wert("Quelle") + " · "
                + m[0].fassungFelder.wert("Datei"));
        p.gleich("Zeile einer Fassung", "1 | Original | ja | BFILE · Verweis | VIDEOS_CTX / e01_ctx_rundgang.mp4 |"
                + " video/mp4 | 16,1 MB", zeile(m[0].fassungenTabelle, 0));
        SwingUtilities.invokeAndWait(() -> m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(3, 3));
        p.pruefe("Fassung mit Adresse gewählt: Adresse statt Quelle und Datei, Größe unbekannt",
                String.valueOf(m[0].fassungFelder.wert("Adresse")).startsWith("https://raw.githubusercontent.com/")
                        && m[0].fassungFelder.wert("Quelle") == null && "–".equals(m[0].fassungFelder.wert("Größe")),
                m[0].fassungFelder.wert("Adresse"));
        SwingUtilities.invokeAndWait(() -> m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(2, 2));
        p.gleich("eingelagerte Fassung", "in der Datenbank eingelagert · 26,5 KB  (27149 Byte)",
                m[0].fassungFelder.wert("Inhalt") + " · " + m[0].fassungFelder.wert("Größe"));
        bild(fenster[0], "c1_fassungen.png", p);

        SwingUtilities.invokeAndWait(() -> m[0].reiter("Marken"));
        p.gleich("Blatt Marken", "9 · 7 Kapitel · 2 Stellen gesprochener Text · aus der Textdatei · 0:08 | Kapitel |"
                + " Verbinden", m[0].markenTabelle.getRowCount() + " · " + m[0].markenZeile() + " · "
                + zeile(m[0].markenTabelle, 2));
        List<String> kurz = new ArrayList<>();
        java.awt.Dimension gross = fenster[0].getSize();
        SwingUtilities.invokeAndWait(() -> {
            fenster[0].setSize(1240, gross.height);
            fenster[0].validate();
        });
        Thread.sleep(200);
        SwingUtilities.invokeAndWait(() -> {
            javax.swing.JTable t = m[0].markenTabelle;
            for (int i = 0; i < 2; i++) {
                int braucht = t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t, t.getColumnName(i),
                        false, false, -1, i).getPreferredSize().width;
                for (int z = 0; z < t.getRowCount(); z++) {
                    braucht = Math.max(braucht, t.prepareRenderer(t.getCellRenderer(z, i), z, i).getPreferredSize().width);
                }
                if (t.getColumnModel().getColumn(i).getWidth() < braucht) {
                    kurz.add(t.getColumnName(i) + " " + t.getColumnModel().getColumn(i).getWidth() + " statt " + braucht);
                }
            }
        });
        p.pruefe("Blatt Marken: „Ab“ und „Art“ sind ganz zu lesen, der Text nimmt den Rest (seit 0.14.5)", kurz.isEmpty(),
                m[0].markenTabelle.getWidth() + " Punkte breit " + kurz);
        SwingUtilities.invokeAndWait(() -> {
            fenster[0].setSize(gross);
            fenster[0].validate();
        });
        bild(fenster[0], "c1_marken.png", p);
        SwingUtilities.invokeAndWait(() -> m[0].reiter("Text"));
        p.pruefe("Blatt Text: die Beschreibung, nur zum Lesen, Anfang oben", "Text".equals(m[0].blattVorn())
                && m[0].text.getText().startsWith("KENNUNG: E01") && !m[0].text.isEditable()
                && m[0].text.getCaretPosition() == 0, null);
        bild(fenster[0], "c1_text.png", p);
        SwingUtilities.invokeAndWait(() -> m[0].reiter("Kern"));

        // wählen
        f.vergessen();
        int d = m[0].details();
        SwingUtilities.invokeAndWait(() -> m[0].waehle(m[0].seite().eintraege().get(11).id()));
        warte(() -> m[0].details() > d && !m[0].laedt(), 5000);
        p.gleich("ein anderes Medium gewählt: vier Anweisungen und das Vorschaubild, Liste und Blatt folgen", "5 · 11 · VIDEOS_GEOTIFF/E02"
                + " · Query-Labor", f.anweisungen().size() + " · " + m[0].liste.getSelectedRow() + " · "
                + m[0].medium().kennung() + " · " + m[0].kopfName());
        int d2 = m[0].details();
        SwingUtilities.invokeAndWait(() -> {
            // wie mit den Pfeiltasten durch die Liste: nur das letzte Medium wird gelesen
            m[0].liste.getSelectionModel().setSelectionInterval(12, 12);
            m[0].liste.getSelectionModel().setSelectionInterval(13, 13);
            m[0].liste.getSelectionModel().setSelectionInterval(14, 14);
        });
        f.vergessen();
        warte(() -> m[0].details() > d2 && !m[0].laedt(), 5000);
        p.gleich("drei Zeilen schnell hintereinander: nur die letzte wird gelesen", "5 · VIDEOS_GEOTIFF/E05",
                f.anweisungen().size() + " · " + m[0].medium().kennung());

        // suchen
        lade(m[0], () -> m[0].suche("rundgang"));
        p.gleich("Suche „rundgang“: vier Zeilen, die erste gewählt", "4 · 1–4 von 4 · VIDEOS_CTX/E01",
                m[0].liste.getRowCount() + " · " + m[0].bereich() + " · " + m[0].medium().kennung());
        lade(m[0], () -> m[0].suche("gibtsnicht"));
        p.gleich("Suche ohne Treffer: leere Liste, leeres Blatt, Hinweis im Kopf", "0 · keine Treffer · Keine Treffer"
                + " für „gibtsnicht“ · true", m[0].liste.getRowCount() + " · " + m[0].bereich() + " · " + m[0].kopfName()
                + " · " + (m[0].medium() == null && m[0].kern.felder().isEmpty() && m[0].text.getText().isEmpty()));
        f.vergessen();
        int l0 = m[0].ladungen();
        SwingUtilities.invokeAndWait(() -> {
            // getippt wie am Suchfeld: drei Änderungen, eine Suche
            m[0].suchfeld.setText("d");
            m[0].suchfeld.setText("da");
            m[0].suchfeld.setText("dashboard");
        });
        warte(() -> m[0].ladungen() > l0 && !m[0].laedt(), 5000);
        long zaehlungen = f.anweisungen().stream().filter(x -> x.startsWith("SELECT COUNT(*) FROM erklaervideo m")).count();
        p.gleich("getippt: das Suchfeld wartet, dann eine Suche", "1 · 4", zaehlungen + " · " + m[0].liste.getRowCount());
        lade(m[0], () -> m[0].suche(""));
        p.gleich("Suche geleert: wieder alle", 40, m[0].liste.getRowCount());

        // blättern
        f.medien(450);
        lade(m[0], m[0]::aktualisieren);
        p.gleich("450 Medien: Seite 1 von 3, Weiter frei, Zurück nicht", "200 · 1–200 von 450 · Seite 1 von 3 · true"
                + " · false", m[0].liste.getRowCount() + " · " + m[0].bereich() + " · " + (m[0].weiter.isVisible()
                && m[0].weiter.isEnabled()) + " · " + m[0].zurueck.isEnabled());
        lade(m[0], () -> m[0].blaettern(1));
        p.gleich("Weiter: Seite 2", "200 · 201–400 von 450 · Seite 2 von 3", m[0].liste.getRowCount() + " · "
                + m[0].bereich());
        long merke = m[0].seite().eintraege().get(57).id();
        int d3 = m[0].details();
        SwingUtilities.invokeAndWait(() -> m[0].waehle(merke));
        warte(() -> m[0].details() > d3 && !m[0].laedt(), 5000);
        lade(m[0], m[0]::aktualisieren);
        p.pruefe("Aktualisieren hält Mediatabelle, Seite und Auswahl", m[0].seite().nummer() == 1
                && m[0].medium() != null && m[0].medium().id() == merke && m[0].liste.getSelectedRow() == 57,
                m[0].bereich() + " · Zeile " + m[0].liste.getSelectedRow());
        lade(m[0], () -> m[0].blaettern(5));
        p.gleich("Blättern über das Ende hinaus: letzte Seite, Weiter gesperrt", "50 · 401–450 von 450 · Seite 3 von 3"
                + " · false", m[0].liste.getRowCount() + " · " + m[0].bereich() + " · " + m[0].weiter.isEnabled());
        lade(m[0], () -> m[0].suche("thesaurus"));
        p.pruefe("eine Suche beginnt wieder auf Seite 1", m[0].seite().nummer() == 0 && m[0].seite().treffer() > 0
                && !m[0].weiter.isVisible(), m[0].bereich());
        f.medien(40);
        lade(m[0], () -> m[0].suche(""));

        // wieder nach vorn, Fehler, alte Version, getrennt
        int l1 = m[0].ladungen();
        f.vergessen();
        SwingUtilities.invokeAndWait(m[0]::gezeigt);
        warte(() -> m[0].ladungen() > l1 && !m[0].laedt(), 5000);
        p.gleich("kommt das Modul wieder nach vorn, liest es neu – das Vorschaubild hat es noch", 9, f.anweisungen().size());
        f.scheitert("FROM (SELECT m.medium_id", "ORA-00942: Tabelle oder View nicht vorhanden");
        lade(m[0], m[0]::aktualisieren);
        p.pruefe("Liste nicht lesbar: Meldung unten, Liste und Blatt leer", m[0].meldung().contains("ORA-00942")
                && m[0].liste.getRowCount() == 0 && m[0].medium() == null, m[0].meldung());
        f.zuruecksetzen();
        f.alteVersion();
        lade(m[0], m[0]::aktualisieren);
        p.pruefe("Schema mit anderer Version: Hinweis, gesperrt – gelesen wird trotzdem", m[0].gesperrt()
                && m[0].unterzeile().contains("zeigt nur an") && m[0].liste.getRowCount() == 40, m[0].unterzeile());
        f.zuruecksetzen();
        lade(m[0], m[0]::aktualisieren);
        p.pruefe("danach wieder frei, Meldung geleert", !m[0].gesperrt() && m[0].meldung().isBlank(), m[0].unterzeile());
        SwingUtilities.invokeAndWait(() -> m[0].sitzungGeaendert(null));
        p.pruefe("getrennt: leer mit Hinweis", m[0].liste.getRowCount() == 0 && m[0].medium() == null
                && m[0].unterzeile().startsWith("Nicht verbunden") && "Kein Medium gewählt".equals(m[0].kopfName())
                && !m[0].suchfeld.isEnabled(), m[0].unterzeile());
        SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
    }

    // ================================================================ Modul an der echten Datenbank (C1Check)

    /**
     * Öffnet das Modul mit einer echten Sitzung, wählt die Mediatabelle und das Medium und sucht einmal.
     *
     * @param bildDatei Name des Bildes in {@code docs/pruefung} oder {@code null}
     */
    public static Befund amSchema(Sitzung s, String tabelle, String kennung, String suche, String bildDatei, Melder p)
            throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        BibliothekModul[] m = new BibliothekModul[1];
        JFrame[] fenster = new JFrame[1];
        long t0 = System.nanoTime();
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            fenster[0] = rahmen(m[0].ansicht(), 1600, 860);
            m[0].sitzungGeaendert(s);
        });
        warte(() -> m[0].ladungen() > 0 && !m[0].laedt(), 20000);
        if (m[0].stand() != null && !tabelle.equals(m[0].tabelle())) {
            lade(m[0], () -> m[0].waehleTabelle(tabelle));
        }
        long msListe = (System.nanoTime() - t0) / 1_000_000L;
        long msMedium = 0;
        Seite se = m[0].seite();
        if (se != null && kennung != null) {
            for (BibliothekDienst.Eintrag e : se.eintraege()) {
                if (e.kennung().equals(kennung)) {
                    int d = m[0].details();
                    long t1 = System.nanoTime();
                    SwingUtilities.invokeAndWait(() -> m[0].waehle(e.id()));
                    warte(() -> m[0].details() > d && !m[0].laedt(), 20000);
                    msMedium = (System.nanoTime() - t1) / 1_000_000L;
                }
            }
        }
        if (bildDatei != null) {
            bild(fenster[0], bildDatei, p);
        }
        Medium me = m[0].medium();
        String meldung = m[0].meldung();
        String kopfName = m[0].kopfName();
        String kopfZeile = m[0].kopfZeile();
        String bereich = m[0].bereich();
        int zeilen = m[0].liste.getRowCount();
        int trefferSuche = -1;
        String bereichSuche = null;
        if (suche != null && se != null) {
            lade(m[0], () -> m[0].suche(suche));
            trefferSuche = m[0].liste.getRowCount();
            bereichSuche = m[0].bereich();
        }
        SwingUtilities.invokeAndWait(() -> {
            m[0].sitzungGeaendert(null);
            fenster[0].dispose();
        });
        return new Befund(zeilen, se == null ? -1 : se.treffer(), bereich, me == null ? null : me.kennung(), kopfName,
                kopfZeile, me == null ? -1 : me.fassungen().size(), me == null ? -1 : me.marken().size(),
                me == null || me.text() == null ? -1 : me.text().length(), me == null ? -1 : me.eigene().size(),
                msListe, msMedium, meldung, trefferSuche, bereichSuche);
    }

    // ================================================================ Hilfen

    private static String zeile(javax.swing.JTable t, int zeile) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < t.getColumnCount(); i++) {
            l.add(String.valueOf(t.getValueAt(zeile, i)));
        }
        return String.join(" | ", l);
    }

    private static JFrame rahmen(JComponent inhalt, int b, int h) {
        JFrame f = new JFrame("C1");
        f.setContentPane(inhalt);
        f.setPreferredSize(new Dimension(b, h));
        f.pack();
        f.setVisible(true);
        return f;
    }

    private static void bild(JFrame f, String datei, Melder p) throws Exception {
        Thread.sleep(300);
        BufferedImage b = new BufferedImage(f.getContentPane().getWidth(), f.getContentPane().getHeight(),
                BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = b.createGraphics();
            f.getContentPane().paint(g);
            g.dispose();
        });
        File ordner = new File("docs/pruefung");
        if (ordner.isDirectory()) {
            ImageIO.write(b, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        }
    }

    /** Führt {@code r} auf dem EDT aus und wartet, bis das Modul die Seite und das Medium gelesen hat. */
    private static void lade(BibliothekModul m, Runnable r) throws Exception {
        int vorher = m.ladungen();
        SwingUtilities.invokeAndWait(r);
        warte(() -> m.ladungen() > vorher && !m.laedt(), 20000);
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
