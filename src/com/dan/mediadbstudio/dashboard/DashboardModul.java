package com.dan.mediadbstudio.dashboard;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftabpane.FTabPane;
import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Lauf;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.oberflaeche.Feldliste;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.CardLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Das Dashboard (Stufe F3): alle Mediatabellen im Ganzen. Fünf Reiter – Übersicht, Bestand, Speicher, Läufe, Zustand –
 * und der Bericht „Stand des Bestands“. Es liest nur und ändert nichts.
 *
 * <p>Gelesen wird jedes Mal, wenn das Modul nach vorn kommt, und mit F5 (Entscheidung 18 zu Stufe F); solange es
 * liest, bleibt stehen, was es zuletzt wusste. Die Zahlen rechnet das Paket {@code MDB_DASHBOARD}. Nach dem Dashboard
 * von ORD_Studio.</p>
 */
public final class DashboardModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("dashboard");
    private static final String LEER = "leer";
    private static final String INHALT = "inhalt";
    private static final String GETRENNT = "Nicht verbunden – Verbinden … (Strg+Umschalt+C)";

    public static final String UEBERSICHT = "Übersicht";
    public static final String BESTAND = "Bestand";
    public static final String SPEICHER = "Speicher";
    public static final String LAEUFE = "Läufe";
    public static final String ZUSTAND = "Zustand";
    public static final List<String> REITER = List.of(UEBERSICHT, BESTAND, SPEICHER, LAEUFE, ZUSTAND);

    /** Wohin das Dashboard führt; alle Aufrufe auf dem EDT. Eine Mediatabelle {@code null}: die zuletzt gewählte. */
    public interface Ziele {
        /** Eine Mediatabelle in der Bibliothek, mit einem Medium oder ({@code null}) von vorn. */
        void bibliothek(String tabelle, Long mediumId);

        /** Die Suche mit diesem Filter und ohne Suchwort; was {@code null} ist, filtert nicht. */
        void suche(String tabelle, String art, String format);

        /** Den Abgleich einer Mediatabelle mit einer Quelle; {@code null}: mit allen. */
        void abgleich(String tabelle, String quelle);

        /** Das Umlagern mit den Fassungen einer Speicherart; {@code null}: mit allen. */
        void umlagern(String tabelle, String speicherart);

        /** Das Protokoll des Umlagerns einer Mediatabelle. */
        void umlagerprotokoll(String tabelle);

        /** Ein anderes Modul. */
        void modul(String kennung);
    }

    private final Consumer<String> melden;
    private final CardLayout karten = new CardLayout();
    private final JPanel ansicht = new JPanel(karten);
    private final Leer leer = new Leer();
    private final FTabPane reiter = new FTabPane();
    private final UebersichtAnsicht uebersicht;
    private final BestandAnsicht bestand;
    private final SpeicherAnsicht speicher;
    private final LaeufeAnsicht laeufe;
    private final ZustandAnsicht zustand;

    private Sitzung sitzung;
    private Stand stand;
    private boolean liest;
    /** Während des Lesens kam ein neuer Wunsch: danach noch einmal. */
    private boolean nochmal;
    private int lesungen;
    private int zeilenOffen;
    /** Das letzte Neulesen scheiterte, die Zahlen von vorher stehen noch da. */
    private boolean gescheitert;

    /**
     * @param ziele  führt in die anderen Module
     * @param melden zeigt eine Meldung in der Statuszeile
     */
    public DashboardModul(Ziele ziele, Consumer<String> melden) {
        this.melden = melden;
        uebersicht = new UebersichtAnsicht(ziele, this::reiterWaehlen, this::neuLesen, this::berichtSichernFragen);
        bestand = new BestandAnsicht(ziele, () -> reiterWaehlen(SPEICHER));
        speicher = new SpeicherAnsicht(ziele);
        laeufe = new LaeufeAnsicht(ziele);
        laeufe.beiLauf(this::laufzeilenLesen);
        zustand = new ZustandAnsicht(ziele);
        reiter.setCloseable(false);
        reiter.addTab(UEBERSICHT, uebersicht);
        reiter.addTab(BESTAND, bestand);
        reiter.addTab(SPEICHER, speicher);
        reiter.addTab(LAEUFE, laeufe);
        reiter.addTab(ZUSTAND, zustand);
        ansicht.setOpaque(false);
        ansicht.add(leer, LEER);
        ansicht.add(reiter, INHALT);
        leerZeigen(GETRENNT);
    }

    private void leerZeigen(String t) {
        leer.text = t;
        karten.show(ansicht, LEER);
        leer.repaint();
    }

    // ------------------------------------------------------------------ Modul

    @Override
    public String kennung() {
        return EINTRAG.kennung();
    }

    @Override
    public String titel() {
        return EINTRAG.titel();
    }

    @Override
    public FIcon glyphe() {
        return EINTRAG.glyphe();
    }

    @Override
    public String stufe() {
        return EINTRAG.stufe();
    }

    @Override
    public boolean geplant() {
        return false;
    }

    @Override
    public JComponent ansicht() {
        return ansicht;
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        if (s == sitzung) {
            return;
        }
        sitzung = s;
        stand = null;
        liest = false;
        nochmal = false;
        gescheitert = false;
        zeilenOffen = 0;
        uebersicht.leeren();
        bestand.leeren();
        speicher.leeren();
        laeufe.leeren();
        zustand.leeren();
        leerZeigen(s == null ? GETRENNT : "Das Dashboard wird gelesen …");
        if (s != null && ansicht.isShowing()) {
            neuLesen();
        }
    }

    @Override
    public void gezeigt() {
        if (!liest) {
            neuLesen();
        }
    }

    // ------------------------------------------------------------------ Lesen

    /** Liest alles neu; läuft schon ein Lesen, folgt danach genau eines. */
    public void neuLesen() {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            return;
        }
        if (liest) {
            nochmal = true;
            return;
        }
        liest = true;
        uebersicht.liest(s.beschreibung());
        s.auftrag("Dashboard lesen", DashboardDienst::lesen, d -> {
            if (s != sitzung) {
                return;
            }
            liest = false;
            lesungen++;
            uebernehmen(d, s);
            weiter();
        }, x -> {
            if (s != sitzung) {
                return;
            }
            liest = false;
            lesungen++;
            Protokoll.fehler("Dashboard nicht gelesen", x);
            if (stand == null) {
                leerZeigen("Das Dashboard ist nicht gelesen – " + Protokoll.kurz(x));
            } else {
                // die Zahlen von vorher bleiben stehen, mit ihrer Uhrzeit
                gescheitert = true;
                uebersicht.setzen(stand, s.beschreibung());
                melden.accept("Dashboard nicht neu gelesen: " + Protokoll.kurz(x));
            }
            weiter();
        });
    }

    private void weiter() {
        if (nochmal) {
            nochmal = false;
            neuLesen();
        }
    }

    private void uebernehmen(Stand d, Sitzung s) {
        if (!d.passt()) {
            stand = null;
            leerZeigen("Das Schema hat die Version " + d.schemaVersion() + ", dieses Studio erwartet "
                    + Version.SCHEMA_ERWARTET + " – das Dashboard bleibt aus. Als MEDIADB den Nachtrag unter db/"
                    + " einspielen.");
            return;
        }
        for (java.util.Map.Entry<String, String> e : d.probleme().entrySet()) {
            Protokoll.warnung("Dashboard: mdb_dashboard." + e.getKey() + " nicht lesbar – " + e.getValue());
        }
        stand = d;
        uebersicht.setzen(d, s.beschreibung());
        bestand.setzen(d);
        speicher.setzen(d);
        laeufe.setzen(d);
        zustand.setzen(d);
        karten.show(ansicht, INHALT);
        if (gescheitert) {
            // die Meldung vom Scheitern stünde sonst weiter in der Statuszeile
            gescheitert = false;
            melden.accept("Dashboard wieder gelesen in " + d.dauerMs() + " ms");
        }
    }

    private void laufzeilenLesen(Lauf l) {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            return;
        }
        zeilenOffen++;
        s.auftrag("Dashboard: Zeilen von " + DashboardDienst.laufText(l.was()) + " " + l.id(), a -> DashboardDienst
                .laufzeilen(a, l.was(), l.id()), z -> {
                    if (s == sitzung) {
                        zeilenOffen--;
                        laeufe.zeilenSetzen(l, z);
                    }
                }, x -> {
                    if (s == sitzung) {
                        zeilenOffen--;
                        Protokoll.fehler("Dashboard: Zeilen des Laufs nicht gelesen", x);
                        laeufe.zeilenFehler(l, Protokoll.kurz(x));
                    }
                });
    }

    /** Ist etwas da, das sich neu lesen ließe? */
    public boolean kannLesen() {
        return sitzung != null && !sitzung.geschlossen();
    }

    // ------------------------------------------------------------------ Reiter

    /** Der Titel des vorderen Reiters. */
    public String vorderer() {
        int i = reiter.getSelectedIndex();
        return i < 0 ? null : reiter.getTitleAt(i);
    }

    public void reiterWaehlen(String titel) {
        for (int i = 0; i < reiter.getTabCount(); i++) {
            if (reiter.getTitleAt(i).equals(titel)) {
                reiter.setSelectedIndex(i);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ Bericht

    /** Gibt es einen Stand, über den sich berichten lässt? */
    public boolean kannBericht() {
        return stand != null && sitzung != null;
    }

    /** Der Bericht „Stand des Bestands“ als Markdown, aus dem, was gerade dasteht; {@code null} ohne Stand. */
    public String bericht() {
        return kannBericht() ? Bericht.text(sitzung.beschreibung(), Version.STUDIO, stand) : null;
    }

    /** „Bericht speichern …“ mit Dateiauswahl. */
    public void berichtSichernFragen() {
        if (!kannBericht() || GraphicsEnvironment.isHeadless()) {
            return;
        }
        File f = Dateiwahl.speichern(ansicht, "Stand des Bestands als Markdown speichern", "bericht",
                "Stand_des_Bestands_" + stand.gelesenUm().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) + ".md",
                Dateiwahl.MARKDOWN);
        if (f != null) {
            berichtSichern(f);
        }
    }

    /** Schreibt den Bericht; {@code true} bei Erfolg. */
    public boolean berichtSichern(File f) {
        String t = bericht();
        if (t == null) {
            return false;
        }
        try {
            Files.writeString(f.toPath(), t, StandardCharsets.UTF_8);
            melden.accept("Bericht gespeichert: " + f.getName());
            Protokoll.info("Dashboard: Bericht „Stand des Bestands“ gespeichert: " + f);
            return true;
        } catch (IOException x) {
            Protokoll.fehler("Dashboard: Bericht nicht gespeichert", x);
            melden.accept("Bericht nicht gespeichert: " + Protokoll.kurz(x));
            return false;
        }
    }

    /** Legt den Bericht in die Zwischenablage. */
    public void berichtKopieren() {
        String t = bericht();
        if (t == null || GraphicsEnvironment.isHeadless()) {
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(t), null);
        melden.accept("Bericht in der Zwischenablage (" + t.lines().count() + " Zeilen)");
    }

    // ------------------------------------------------------------------ Prüfklassen

    UebersichtAnsicht uebersicht() {
        return uebersicht;
    }

    BestandAnsicht bestand() {
        return bestand;
    }

    SpeicherAnsicht speicher() {
        return speicher;
    }

    LaeufeAnsicht laeufe() {
        return laeufe;
    }

    ZustandAnsicht zustand() {
        return zustand;
    }

    Stand stand() {
        return stand;
    }

    /** Was statt der Reiter dasteht, oder {@code null}. */
    String leertext() {
        return leer.isVisible() ? leer.text : null;
    }

    /** Wie oft gelesen wurde oder das Lesen scheiterte. */
    int lesungen() {
        return lesungen;
    }

    boolean arbeitet() {
        return liest || zeilenOffen > 0;
    }

    /** Fläche, solange es nichts zu zeigen gibt; jede Zeile umbrochen und mittig. */
    private static final class Leer extends JComponent {
        private static final long serialVersionUID = 1L;
        private String text = "";
        private final transient FTheme.ThemeListener themenBeobachter = t -> repaint();

        @Override
        public void addNotify() {
            super.addNotify();
            FTheme.getInstance().addThemeListener(themenBeobachter);
        }

        @Override
        public void removeNotify() {
            FTheme.getInstance().removeThemeListener(themenBeobachter);
            super.removeNotify();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                List<String> l = Feldliste.umbrechen(g2.getFontMetrics(), text, Math.max(200, Math.min(760, getWidth()
                        - 60)));
                int y = getHeight() / 2 - l.size() * 11;
                for (String z : l) {
                    g2.drawString(z, (getWidth() - g2.getFontMetrics().stringWidth(z)) / 2, y);
                    y += 22;
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
