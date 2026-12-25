package com.dan.mediadbstudio.tabellen;

import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Die Prüfungen von {@code B2SmokeTest}, im Paket des Moduls, weil sie Modul und Assistent von innen bedienen:
 * dieselben Methoden, die auch die Schalter rufen.
 */
public final class B2Zugang {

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

        /** Die ausgeführten Aufrufe {@code BEGIN … END;} mit ihren Bindewerten. */
        List<String> aufrufe();

        void scheitert(String teil, String meldung);

        void alteVersion();

        void zuruecksetzen();
    }

    private B2Zugang() {
    }

    public static void pruefen(Melder p, Sitzung s, Stellvertreter f) throws Exception {
        dienst(p, s, f);
        maske(p);
        modul(p, s, f);
        assistent(p, s, f);
    }

    // ================================================================ 1 Datenschicht

    private static void dienst(Melder p, Sitzung s, Stellvertreter f) throws Exception {
        p.abschnitt("1 Datenschicht");
        Stand st = s.jetzt("lesen", TabellenDienst::lesen);
        p.pruefe("Katalog gelesen: zwei Mediatabellen, Version passt", st.tabellen().size() == 2 && st.passt(),
                st.schemaVersion());
        Mediatabelle e = st.tabelle("erklaervideo");
        Mediatabelle foto = st.tabelle("FOTO");
        p.pruefe("ERKLAERVIDEO: angelegt, 40 Medien, vier Spalten", e != null && e.angelegt() && e.medien() == 40
                && e.spalten().size() == 4, String.valueOf(e));
        p.pruefe("FOTO: Entwurf mit zwei Spalten und Beschreibung", foto != null && !foto.angelegt()
                && foto.spalten().size() == 2 && "Urlaubsbilder".equals(foto.beschreibung()), String.valueOf(foto));
        p.gleich("Art lesbar: Text", "Text, 100 Zeichen", e.spalte("reihe").artText());
        p.gleich("Art lesbar: Auswahl", "Auswahl: ruhig | stürmisch", foto.spalte("STIMMUNG").artText());
        p.pruefe("DDL gelesen", s.jetzt("ddl", a -> TabellenDienst.ddl(a, "FOTO")).startsWith("CREATE TABLE foto"), null);
        p.gleich("Protokoll gelesen", 1, s.jetzt("protokoll", a -> TabellenDienst.protokoll(a, "ERKLAERVIDEO")).size());

        f.vergessen();
        Spalte neu = new Spalte("ORT", "Ort", "TEXT", 100, true, null, 0, false);
        s.jetzt("schreiben", a -> {
            TabellenDienst.entwerfen(a, "BILD", "Bilder", null);
            TabellenDienst.titelAendern(a, "BILD", "Bilder neu", "wozu");
            TabellenDienst.spalte(a, "BILD", neu);
            TabellenDienst.spalteAendern(a, "BILD", neu);
            TabellenDienst.spaltentitel(a, "BILD", "ORT", "Aufnahmeort");
            TabellenDienst.spalteVerschieben(a, "BILD", "ORT", 2);
            TabellenDienst.spalteEntfernen(a, "BILD", "ORT");
            TabellenDienst.anlegen(a, "BILD");
            TabellenDienst.entfernen(a, "BILD", true);
            return null;
        });
        List<String> soll = List.of(
                "BEGIN mdb_tabellen.entwerfen(?, ?, ?); END; [BILD, Bilder, null]",
                "BEGIN mdb_tabellen.titel_aendern(?, ?, ?); END; [BILD, Bilder neu, wozu]",
                "BEGIN mdb_tabellen.spalte(?, ?, ?, ?, ?, ?, ?); END; [BILD, ORT, Ort, TEXT, 100, J, null]",
                "BEGIN mdb_tabellen.spalte_aendern(?, ?, ?, ?, ?, ?, ?); END; [BILD, ORT, Ort, TEXT, 100, J, null]",
                "BEGIN mdb_tabellen.spalte_aendern(?, ?, ?); END; [BILD, ORT, Aufnahmeort]",
                "BEGIN mdb_tabellen.spalte_verschieben(?, ?, ?); END; [BILD, ORT, 2]",
                "BEGIN mdb_tabellen.spalte_entfernen(?, ?); END; [BILD, ORT]",
                "BEGIN mdb_tabellen.anlegen(?); END; [BILD]",
                "BEGIN mdb_tabellen.entfernen(?, ?); END; [BILD, J]");
        List<String> ist = f.aufrufe();
        p.pruefe("neun Aufrufe von MDB_TABELLEN mit ihren Bindewerten", soll.equals(ist), abweichung(soll, ist));

        p.pruefe("Name leer, zu lang, mit Umlaut, mit Ziffer vorn: abgelehnt",
                TabellenDienst.nameFehler(" ", 20, "x") != null && TabellenDienst.nameFehler("A".repeat(21), 20, "x") != null
                        && TabellenDienst.nameFehler("BÄR", 20, "x") != null
                        && TabellenDienst.nameFehler("1A", 20, "x") != null, TabellenDienst.nameFehler("BÄR", 20, "x"));
        p.pruefe("Name foto_2 taugt (wird groß geschrieben)", TabellenDienst.nameFehler("foto_2", 20, "x") == null, null);
    }

    private static String abweichung(List<String> soll, List<String> ist) {
        for (int i = 0; i < Math.max(soll.size(), ist.size()); i++) {
            String a = i < soll.size() ? soll.get(i) : "(fehlt)";
            String b = i < ist.size() ? ist.get(i) : "(fehlt)";
            if (!a.equals(b)) {
                return "Stelle " + (i + 1) + ": soll „" + a + "“, ist „" + b + "“";
            }
        }
        return ist.size() + " Aufrufe";
    }

    // ================================================================ 2 Spaltenmaske

    private static void maske(Melder p) throws Exception {
        p.abschnitt("2 Spaltenmaske");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Spaltenmaske nicht geprüft");
            return;
        }
        String[] aus = new String[6];
        Spalte[] wert = new Spalte[2];
        SwingUtilities.invokeAndWait(() -> {
            Spaltenmaske m = new Spaltenmaske();
            aus[0] = m.fehler();
            m.name.setze("ort");
            aus[1] = m.fehler();
            m.titel.setze("Aufnahmeort");
            m.laenge.setze("5000");
            aus[2] = m.fehler();
            m.laenge.setze("120");
            aus[3] = m.fehler();
            wert[0] = m.wert();
            m.art.setSelectedIndex(4);
            aus[4] = m.fehler() + " · Länge frei: " + m.laenge.isEnabled() + " · Auswahl frei: " + m.auswahl.isEnabled();
            m.auswahl.setze("ruhig|stürmisch");
            m.pflicht.setze(true);
            aus[5] = m.fehler();
            wert[1] = m.wert();
        });
        p.pruefe("leer: Name fehlt", aus[0] != null && aus[0].contains("fehlt"), aus[0]);
        p.pruefe("ohne Titel abgelehnt", aus[1] != null && aus[1].contains("Titel"), aus[1]);
        p.pruefe("Länge 5000 abgelehnt", aus[2] != null && aus[2].contains("4000"), aus[2]);
        p.gleich("Text mit Länge 120: Wert", "ORT · Aufnahmeort · TEXT · 120 · false · null",
                aus[3] == null ? text(wert[0]) : aus[3]);
        p.gleich("Auswahl ohne Werte abgelehnt, Länge gesperrt, Auswahl frei",
                "Eine Auswahl braucht ihre Werte, getrennt durch |. · Länge frei: false · Auswahl frei: true", aus[4]);
        p.gleich("Auswahl als Pflicht: Wert", "ORT · Aufnahmeort · AUSWAHL · null · true · ruhig|stürmisch",
                aus[5] == null ? text(wert[1]) : aus[5]);
    }

    private static String text(Spalte s) {
        return s.name() + " · " + s.titel() + " · " + s.art() + " · " + s.laenge() + " · " + s.pflicht() + " · " + s.auswahl();
    }

    // ================================================================ 3 Modul

    private static void modul(Melder p, Sitzung s, Stellvertreter f) throws Exception {
        p.abschnitt("3 Modul Mediatabellen");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        TabellenModul[] m = new TabellenModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new TabellenModul();
            fenster[0] = rahmen(m[0].ansicht(), 1500, 820);
        });
        p.pruefe("ohne Sitzung: leer, gesperrt, Hinweis", m[0].gesperrt() && m[0].unterzeile().startsWith("Nicht verbunden")
                && !m[0].neu.isEnabled(), m[0].unterzeile());
        lade(m[0], () -> m[0].sitzungGeaendert(s));
        p.pruefe("mit Sitzung: zwei Mediatabellen, nicht gesperrt", m[0].stand() != null
                && m[0].stand().tabellen().size() == 2 && !m[0].gesperrt(), m[0].unterzeile());
        p.gleich("Liste: zwei Zeilen, die erste gewählt", "2 · ERKLAERVIDEO", m[0].liste.getRowCount() + " · "
                + m[0].gewaehlt().name());
        p.pruefe("angelegt: Spalte hinzufügen und entfernen sichtbar, Fortsetzen nicht", m[0].spalteDazu.isVisible()
                && m[0].spalteWeg.isVisible() && !m[0].fortsetzen.isVisible() && m[0].spaltenTabelle.getRowCount() == 4, null);
        warte(() -> !m[0].ddl.getText().isEmpty(), 3000);
        p.pruefe("DDL und Protokoll der gewählten Mediatabelle geladen", m[0].ddl.getText().startsWith("CREATE TABLE erklaervideo")
                && m[0].protokollTabelle.getRowCount() == 1, m[0].ddl.getText().split("\n")[0]);
        SwingUtilities.invokeAndWait(() -> m[0].waehle("FOTO"));
        warte(() -> m[0].ddl.getText().startsWith("CREATE TABLE foto"), 3000);
        p.pruefe("Entwurf gewählt: Fortsetzen sichtbar, Spalten-Schalter nicht, zwei Spalten", m[0].fortsetzen.isVisible()
                && !m[0].spalteDazu.isVisible() && m[0].spaltenTabelle.getRowCount() == 2
                && m[0].ddl.getText().startsWith("CREATE TABLE foto"), null);
        bild(fenster[0], "b2_mediatabellen.png", p);
        SwingUtilities.invokeAndWait(() -> m[0].reiter("DDL"));
        p.pruefe("Blatt DDL: dunkles Papier, Rollbalken von FStyle (Befund B2)", "DDL".equals(m[0].blattVorn())
                && com.dan.mediadbstudio.oberflaeche.Codeblatt.dunkel(m[0].ddl), null);
        double[] kontrast = new double[1];
        warte(() -> {
            kontrast[0] = com.dan.mediadbstudio.oberflaeche.Codeblatt.kontrast(m[0].ddl);
            return kontrast[0] >= 4.5;
        }, 2000);
        p.pruefe("Blatt DDL: Schlüsselwörter, Zahlen, Texte und Zeichen heben sich alle mit mindestens 4,5 : 1 vom Papier"
                + " ab (seit 0.14.4)", kontrast[0] >= 4.5 && kontrast[0] < 21 && m[0].ddl.getText().matches("(?s).*\\d.*"),
                String.format("schwächster Kontrast %.1f : 1", kontrast[0]));
        bild(fenster[0], "b2_ddl.png", p);
        SwingUtilities.invokeAndWait(() -> m[0].reiter("Spalten"));
        List<String> kurz = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            kurz.addAll(gekuerzt(m[0].liste, 2, 3));
            kurz.addAll(gekuerzt(m[0].spaltenTabelle, 0, 1, 2, 3, 4));
        });
        p.pruefe("Liste der Mediatabellen: „Zustand“ und „Medien“ sind mit Kopf und Werten ganz zu lesen, die Spalten"
                + " daneben auch (seit 0.14.4)", kurz.isEmpty(), kurz.toString());

        SwingUtilities.invokeAndWait(() -> m[0].waehle("ERKLAERVIDEO"));
        f.vergessen();
        lade(m[0], () -> m[0].spalteHinzufuegen(new Spalte("ORT", "Ort", "TEXT", null, false, null, 0, false)));
        lade(m[0], () -> m[0].spalteEntfernen("ORT"));
        lade(m[0], () -> m[0].titelSetzen("Erklärfilme", null));
        lade(m[0], () -> m[0].entferne(true));
        List<String> soll = List.of(
                "BEGIN mdb_tabellen.spalte(?, ?, ?, ?, ?, ?, ?); END; [ERKLAERVIDEO, ORT, Ort, TEXT, null, N, null]",
                "BEGIN mdb_tabellen.spalte_entfernen(?, ?); END; [ERKLAERVIDEO, ORT]",
                "BEGIN mdb_tabellen.titel_aendern(?, ?, ?); END; [ERKLAERVIDEO, Erklärfilme, null]",
                "BEGIN mdb_tabellen.entfernen(?, ?); END; [ERKLAERVIDEO, J]");
        p.pruefe("vier Änderungen gehen als Aufrufe von MDB_TABELLEN hinaus", soll.equals(f.aufrufe()),
                abweichung(soll, f.aufrufe()));
        p.gleich("Meldung nach der letzten Änderung", "ERKLAERVIDEO entfernt.", m[0].meldung());

        f.scheitert("mdb_tabellen.spalte_entfernen", "ORA-20913: Die Spalte REIHE hat in 40 Medien einen Wert");
        lade(m[0], () -> m[0].spalteEntfernen("REIHE"));
        p.pruefe("Fehler der Datenbank steht in der Meldung", m[0].meldung().contains("ORA-20913"), m[0].meldung());

        // falsche Schema-Version: das Modul zeigt nur an
        f.zuruecksetzen();
        f.alteVersion();
        lade(m[0], m[0]::aktualisieren);
        f.vergessen();
        SwingUtilities.invokeAndWait(() -> m[0].entferne(true));
        Thread.sleep(200);
        p.pruefe("alte Schema-Version: gesperrt, Schalter aus, kein Aufruf", m[0].gesperrt() && !m[0].neu.isEnabled()
                && !m[0].entfernen.isEnabled() && f.aufrufe().isEmpty() && m[0].unterzeile().contains("zeigt nur an"),
                m[0].unterzeile());
        f.zuruecksetzen();
        SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
    }

    // ================================================================ 4 Assistent

    private static void assistent(Melder p, Sitzung s, Stellvertreter f) throws Exception {
        p.abschnitt("4 Assistent");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Assistent nicht geprüft");
            return;
        }
        int[] geaendert = new int[1];
        Assistent[] a = new Assistent[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            a[0] = new Assistent(s, null, () -> geaendert[0]++);
            fenster[0] = rahmen(a[0], 980, 640);
        });
        p.pruefe("vier Schritte, die Schalter von FWizard sind aus", a[0].modell.getSteps().size() == 4
                && a[0].eigeneSchalterAus() && a[0].schritt() == 0 && !a[0].zurueck.isEnabled(), null);
        f.vergessen();
        SwingUtilities.invokeAndWait(a[0]::weiter);
        p.pruefe("ohne Namen: bleibt in Schritt 1, Meldung, kein Aufruf", a[0].schritt() == 0 && f.aufrufe().isEmpty()
                && a[0].meldung.getText().contains("fehlt"), a[0].meldung.getText());
        SwingUtilities.invokeAndWait(() -> {
            a[0].name.setze("mdb_x");
            a[0].titel.setze("Bilder");
            a[0].weiter();
        });
        p.pruefe("Name mit MDB_ abgelehnt", a[0].schritt() == 0 && a[0].meldung.getText().contains("MDB_"),
                a[0].meldung.getText());
        f.scheitert("mdb_tabellen.entwerfen", "ORA-20911: Die Mediatabelle FOTO steht schon im Katalog.");
        tue(a[0], () -> {
            a[0].name.setze("foto");
            a[0].weiter();
        });
        p.pruefe("Datenbank lehnt ab: bleibt in Schritt 1, Meldung mit ORA-20911, nichts gespeichert", a[0].schritt() == 0
                && !a[0].gespeichert() && a[0].meldung.getText().contains("ORA-20911"), a[0].meldung.getText());
        f.zuruecksetzen();
        f.vergessen();
        tue(a[0], a[0]::weiter);
        p.pruefe("Schritt 1 → 2: Entwurf im Katalog, Name liegt fest", a[0].schritt() == 1 && a[0].gespeichert()
                && "FOTO".equals(a[0].tabelle()) && !a[0].name.isEnabled() && geaendert[0] == 1
                && f.aufrufe().equals(List.of("BEGIN mdb_tabellen.entwerfen(?, ?, ?); END; [FOTO, Bilder, null]")),
                String.valueOf(f.aufrufe()));
        p.gleich("Schritt 2 zeigt die Spalten des Entwurfs", 2, a[0].spaltenTabelle.getRowCount());

        f.vergessen();
        SwingUtilities.invokeAndWait(a[0]::spalteUebernehmen);
        p.pruefe("leere Maske: Meldung, kein Aufruf", f.aufrufe().isEmpty() && a[0].meldung.getText().contains("fehlt"),
                a[0].meldung.getText());
        tue(a[0], () -> {
            a[0].maske.name.setze("kamera");
            a[0].maske.titel.setze("Kamera");
            a[0].spalteUebernehmen();
        });
        tue(a[0], () -> {
            a[0].waehle("ORT");
            a[0].maske.titel.setze("Ort der Aufnahme");
            a[0].spalteUebernehmen();
        });
        tue(a[0], () -> a[0].spalteVerschieben("ORT", 1));
        SwingUtilities.invokeAndWait(() -> a[0].spalteVerschieben("ORT", -1));
        tue(a[0], () -> a[0].spalteEntfernen("STIMMUNG"));
        List<String> soll = List.of(
                "BEGIN mdb_tabellen.spalte(?, ?, ?, ?, ?, ?, ?); END; [FOTO, KAMERA, Kamera, TEXT, null, N, null]",
                "BEGIN mdb_tabellen.spalte_aendern(?, ?, ?, ?, ?, ?, ?); END; [FOTO, ORT, Ort der Aufnahme, TEXT, 100, N, null]",
                "BEGIN mdb_tabellen.spalte_verschieben(?, ?, ?); END; [FOTO, ORT, 2]",
                "BEGIN mdb_tabellen.spalte_entfernen(?, ?); END; [FOTO, STIMMUNG]");
        p.pruefe("Schritt 2: neue Spalte, ändern, verschieben (nach oben am Anfang: nichts), entfernen",
                soll.equals(f.aufrufe()), abweichung(soll, f.aufrufe()));
        bild(fenster[0], "b2_assistent.png", p);

        tue(a[0], a[0]::weiter);
        p.pruefe("DDL-Vorschau: dunkles Papier, Rollbalken von FStyle (Befund B2)",
                com.dan.mediadbstudio.oberflaeche.Codeblatt.dunkel(a[0].ddl), null);
        p.pruefe("Schritt 2 → 3: DDL-Vorschau", a[0].schritt() == 2 && a[0].ddl.getText().startsWith("CREATE TABLE foto"),
                a[0].ddl.getText().split("\n")[0]);
        SwingUtilities.invokeAndWait(a[0]::zurueck);
        p.gleich("Zurück führt zu Schritt 2", 1, a[0].schritt());
        tue(a[0], a[0]::weiter);
        SwingUtilities.invokeAndWait(a[0]::weiter);
        p.pruefe("Schritt 4: Schalter heißt „Anlegen“", a[0].schritt() == 3 && "Anlegen".equals(a[0].weiter.getText())
                && !a[0].angelegt(), a[0].weiter.getText());
        f.scheitert("mdb_tabellen.anlegen", "ORA-20916: Anlegen gescheitert");
        tue(a[0], a[0]::weiter);
        p.pruefe("Anlegen scheitert: Meldung, nicht angelegt, Zurück bleibt möglich", !a[0].angelegt()
                && a[0].meldung.getText().contains("ORA-20916") && a[0].zurueck.isEnabled(), a[0].meldung.getText());
        f.zuruecksetzen();
        f.vergessen();
        tue(a[0], a[0]::weiter);
        p.pruefe("Anlegen: Aufruf, Ergebnis, Schalter „Fertig“, kein Zurück", a[0].angelegt()
                && f.aufrufe().equals(List.of("BEGIN mdb_tabellen.anlegen(?); END; [FOTO]"))
                && "Fertig".equals(a[0].weiter.getText()) && !a[0].zurueck.isEnabled()
                && a[0].ergebnis.getText().startsWith("Angelegt: FOTO"), a[0].ergebnis.getText());

        // einen Entwurf fortsetzen
        Stand st = s.jetzt("lesen", TabellenDienst::lesen);
        Assistent[] b = new Assistent[1];
        SwingUtilities.invokeAndWait(() -> {
            fenster[0].dispose();
            b[0] = new Assistent(s, st.tabelle("FOTO"), null);
        });
        p.pruefe("Entwurf fortsetzen: beginnt in Schritt 2 mit Namen, Titel und Spalten", b[0].schritt() == 1
                && b[0].gespeichert() && !b[0].name.isEnabled() && "Fotos".equals(b[0].titel.getText())
                && b[0].spalten().size() == 2, b[0].tabelle());
        f.vergessen();
        SwingUtilities.invokeAndWait(b[0]::zurueck);
        tue(b[0], () -> {
            b[0].titel.setze("Fotos vom Meer");
            b[0].weiter();
        });
        p.pruefe("Schritt 1 eines Entwurfs ändert den Titel, legt nicht neu an", b[0].schritt() == 1
                && f.aufrufe().equals(List.of("BEGIN mdb_tabellen.titel_aendern(?, ?, ?); END; [FOTO, Fotos vom Meer, Urlaubsbilder]")),
                String.valueOf(f.aufrufe()));
    }

    // ================================================================ Hilfen

    private static JFrame rahmen(JComponent inhalt, int b, int h) {
        JFrame f = new JFrame("B2 SmokeTest");
        f.setContentPane(inhalt);
        f.setPreferredSize(new Dimension(b, h));
        f.pack();
        f.setVisible(true);
        return f;
    }

    /** Welche der genannten Spalten schmaler sind, als ihr Kopf oder einer ihrer Werte braucht. */
    private static List<String> gekuerzt(com.dan.ftable.FTable t, int... spalten) {
        List<String> l = new ArrayList<>();
        for (int i : spalten) {
            int breite = t.getColumnModel().getColumn(i).getWidth();
            int braucht = t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t, t.getColumnName(i), false,
                    false, -1, i).getPreferredSize().width;
            for (int z = 0; z < t.getRowCount(); z++) {
                braucht = Math.max(braucht, t.prepareRenderer(t.getCellRenderer(z, i), z, i).getPreferredSize().width);
            }
            if (breite < braucht) {
                l.add(t.getColumnName(i) + " " + breite + " statt " + braucht);
            }
        }
        return l;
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

    /** Führt {@code r} auf dem EDT aus und wartet, bis das Modul neu gelesen hat. */
    private static void lade(TabellenModul m, Runnable r) throws Exception {
        int vorher = m.ladungen();
        SwingUtilities.invokeAndWait(r);
        warte(() -> m.ladungen() > vorher && !m.laedt(), 5000);
    }

    /** Führt {@code r} auf dem EDT aus und wartet, bis der Assistent wieder frei ist. */
    private static void tue(Assistent a, Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
        warte(() -> !a.beschaeftigt(), 5000);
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
