package com.dan.mediadbstudio.start;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Ampelliste;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import com.dan.mediadbstudio.oberflaeche.Kachel;
import com.dan.mediadbstudio.oberflaeche.Kennzahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

/**
 * Die Startübersicht: Kennzahl-Karten, letzter Ladelauf,
 * Umgebungscheck als Ampelliste und Kacheln zu den Modulen. Ohne Verbindung
 * zeigt sie, was lokal feststeht, und bietet „Verbinden …“ an.
 */
public final class StartModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("start");

    private final Consumer<String> oeffnen;
    private final Runnable verbinden;
    private final Predicate<String> geplant;

    private final Blatt blatt = new Blatt();
    private final FScrollPane rollen = new FScrollPane(blatt);
    private final JLabel titel = new JLabel("MediaDB");
    private final JLabel unterzeile = new JLabel(" ");
    private final FButton verbindenKnopf = new FButton("Verbinden …");
    private final FButton aktualisierenKnopf = new FButton("Aktualisieren");
    private final Map<String, Kennzahl> karten = new LinkedHashMap<>();
    private final JLabel laufZeile1 = new JLabel(" ");
    private final JLabel laufZeile2 = new JLabel(" ");
    private final Ampelliste ampeln = new Ampelliste();
    private final List<Kachel> kacheln = new ArrayList<>();
    private final List<JLabel> ueberschriften = new ArrayList<>();

    private Sitzung sitzung;
    private Uebersicht uebersicht;
    private Umgebungscheck.Lokal lokal;
    private Consumer<Uebersicht> geladen;
    private volatile boolean laedt;
    private volatile int ladungen;

    /**
     * @param oeffnen   öffnet ein Modul über seine Kennung
     * @param verbinden zeigt die Profilwahl
     * @param geplant   ist das Modul mit dieser Kennung noch geplant?
     */
    public StartModul(Consumer<String> oeffnen, Runnable verbinden, Predicate<String> geplant) {
        this.oeffnen = oeffnen;
        this.verbinden = verbinden;
        this.geplant = geplant;
        bauen();
        lokalLesen();
        zeigen(null);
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
        return rollen;
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        sitzung = s;
        if (s == null) {
            uebersicht = null;
            zeigen(null);
        } else {
            aktualisieren();
        }
    }

    // ------------------------------------------------------------------ Laden

    /** Liest die Übersicht neu (lokal sofort, die Datenbank auf dem Faden der Sitzung). */
    public void aktualisieren() {
        lokalLesen();
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            zeigen(null);
            ladungen++;
            return;
        }
        laedt = true;
        unterzeile.setText(s.beschreibung() + " · wird gelesen …");
        s.auftrag("Startübersicht lesen", a -> UebersichtLader.laden(a, s), u -> {
            laedt = false;
            if (s == sitzung) {
                uebersicht = u;
                zeigen(u);
            }
            ladungen++;
        }, x -> {
            laedt = false;
            Protokoll.fehler("Startübersicht nicht gelesen", x);
            zeigen(null);
            ladungen++;
        });
    }

    private void lokalLesen() {
        lokal = Umgebungscheck.lokal();
    }

    /** Meldet jede gezeigte Übersicht ({@code null} ohne Datenbank); auf dem EDT. */
    public void beiGeladen(Consumer<Uebersicht> c) {
        geladen = c;
    }

    /** Liest die Datenbank gerade? */
    public boolean laedt() {
        return laedt;
    }

    /** Wie oft die Übersicht fertig gezeigt wurde (für Prüfklassen). */
    public int ladungen() {
        return ladungen;
    }

    public Uebersicht uebersicht() {
        return uebersicht;
    }

    public Umgebungscheck.Lokal lokal() {
        return lokal;
    }

    public Kennzahl karte(String ueberschrift) {
        return karten.get(ueberschrift);
    }

    public Map<String, Kennzahl> karten() {
        return Collections.unmodifiableMap(karten);
    }

    public Ampelliste ampeln() {
        return ampeln;
    }

    public List<Kachel> kacheln() {
        return Collections.unmodifiableList(kacheln);
    }

    public String laufText() {
        return laufZeile1.getText() + " | " + laufZeile2.getText();
    }

    public String unterzeile() {
        return unterzeile.getText();
    }

    // ------------------------------------------------------------------ Anzeige

    private void zeigen(Uebersicht u) {
        boolean da = u != null;
        verbindenKnopf.setVisible(sitzung == null);
        aktualisierenKnopf.setVisible(sitzung != null);
        if (!da) {
            unterzeile.setText(sitzung == null
                    ? "Nicht verbunden – die Kennzahlen kommen aus dem Schema MEDIADB. Verbinden … (Strg+Umschalt+C)"
                    : sitzung.beschreibung() + " · Übersicht nicht lesbar, siehe Protokoll");
            for (Kennzahl k : karten.values()) {
                k.setzeText("–");
                k.setzeUntertitel(sitzung == null ? "nicht verbunden" : "nicht gelesen");
            }
            laufZeile1.setText("Ohne Verbindung unbekannt.");
            laufZeile2.setText(" ");
        } else {
            unterzeile.setText(u.benutzer + "@" + u.container
                    + (u.schemaDa() ? " · Schema " + u.schemaVersion + " (" + u.schemaStand + ")" : "")
                    + " · gelesen in " + u.dauerMs + " ms"
                    + (u.probleme.isEmpty() ? "" : " · " + u.probleme.size() + " Teile nicht lesbar"));
            Kennzahl t = karten.get("Mediatabellen");
            t.setzeWert(u.angelegt());
            t.setzeUntertitel(u.entwuerfe() == 0 ? "kein Entwurf" : u.entwuerfe() == 1 ? "dazu 1 Entwurf"
                    : "dazu " + u.entwuerfe() + " Entwürfe");
            Kennzahl m = karten.get("Medien");
            m.setzeWert(u.medien);
            m.setzeUntertitel(String.format(Locale.GERMANY, "%d Film · %d Ton · %d Bild · %d Dok.",
                    u.jeArt.getOrDefault("FILM", 0L), u.jeArt.getOrDefault("TON", 0L),
                    u.jeArt.getOrDefault("BILD", 0L), u.jeArt.getOrDefault("DOKUMENT", 0L))
                    + (u.jeArt.getOrDefault("SONSTIGES", 0L) > 0 ? " · " + u.jeArt.get("SONSTIGES") + " sonst." : ""));
            Kennzahl v = karten.get("Verweise");
            v.setzeWert(u.fassungen("BFILE").anzahl());
            v.setzeUntertitel("BFILE · " + Umgebungscheck.groesse(u.fassungen("BFILE").bytes()));
            Kennzahl e = karten.get("Eingelagert");
            e.setzeWert(u.fassungen("BLOB").anzahl());
            e.setzeUntertitel("BLOB · " + Umgebungscheck.groesse(u.fassungen("BLOB").bytes()));
            Kennzahl d = karten.get("Adressen");
            d.setzeWert(u.fassungen("URL").anzahl());
            d.setzeUntertitel("URL");
            Kennzahl b = karten.get("Belegt");
            b.setzeText(Umgebungscheck.groesse(u.belegtBytes));
            b.setzeUntertitel(u.jeTablespace.isEmpty() ? "keine Segmente" : String.join(", ", u.jeTablespace.keySet()));
            laufZeilen(u.lauf);
        }
        ampeln.setzePunkte(Umgebungscheck.pruefen(lokal, u));
        blatt.revalidate();
        blatt.repaint();
        if (geladen != null) {
            geladen.accept(u);
        }
    }

    private void laufZeilen(Uebersicht.Ladelauf r) {
        if (r == null) {
            laufZeile1.setText("Noch kein Ladelauf – die Probedaten lädt @db/laden.sql.");
            laufZeile2.setText(" ");
            return;
        }
        laufZeile1.setText("Lauf " + r.id() + " · " + r.beginn() + " · " + r.tabelle() + " · " + r.zustand() + " · "
                + r.sekunden() + " s");
        laufZeile2.setText(r.dateien() + " Textdateien: " + r.geladen() + " geladen, " + r.aktualisiert()
                + " aktualisiert, " + r.unveraendert() + " unverändert, " + r.fehler() + " Fehler");
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        rollen.setBorder(null);
        blatt.setLayout(new Stapel());
        blatt.setBorder(BorderFactory.createEmptyBorder(22, 28, 28, 28));

        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        JPanel texte = new JPanel();
        texte.setOpaque(false);
        texte.setLayout(new BoxLayout(texte, BoxLayout.Y_AXIS));
        texte.add(titel);
        texte.add(Box.createVerticalStrut(4));
        texte.add(unterzeile);
        kopf.add(texte, BorderLayout.CENTER);
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        knoepfe.setOpaque(false);
        verbindenKnopf.setVariant(FButtonVariant.PRIMARY);
        verbindenKnopf.addActionListener(e -> verbinden.run());
        aktualisierenKnopf.setVariant(FButtonVariant.GHOST);
        aktualisierenKnopf.addActionListener(e -> aktualisieren());
        knoepfe.add(verbindenKnopf);
        knoepfe.add(aktualisierenKnopf);
        kopf.add(knoepfe, BorderLayout.EAST);
        zeile(kopf);

        abschnitt("Kennzahlen");
        JPanel kartenRaster = raster(180, 104, 14);
        karte(kartenRaster, Glyphe.TABELLEN, "Mediatabellen", null);
        karte(kartenRaster, Glyphe.ARCHIV, "Medien", Look.primaer());
        karte(kartenRaster, Glyphe.BAUM, "Verweise", Look.akzent());
        karte(kartenRaster, Glyphe.LADEN, "Eingelagert", Look.ok());
        karte(kartenRaster, Glyphe.KARTE, "Adressen", Look.warnung());
        karte(kartenRaster, Glyphe.DASHBOARD, "Belegt", Look.gold());
        zeile(kartenRaster);

        abschnitt("Letzter Ladelauf");
        JPanel lauf = new JPanel();
        lauf.setOpaque(false);
        lauf.setLayout(new BoxLayout(lauf, BoxLayout.Y_AXIS));
        lauf.add(laufZeile1);
        lauf.add(Box.createVerticalStrut(3));
        lauf.add(laufZeile2);
        zeile(lauf);

        abschnitt("Umgebungscheck");
        zeile(ampeln);

        abschnitt("Module");
        JPanel kachelRaster = raster(230, 70, 12);
        for (Modulkatalog.Eintrag e : Modulkatalog.ALLE) {
            if (e.kennung().equals(EINTRAG.kennung())) {
                continue;
            }
            boolean g = geplant.test(e.kennung());
            String marke = e.stufe();
            Kachel k = new Kachel(e.glyphe(), e.titel(), e.zeile(), marke, g, () -> oeffnen.accept(e.kennung()));
            kacheln.add(k);
            kachelRaster.add(k);
        }
        zeile(kachelRaster);
        faerben();
    }

    private void karte(JPanel raster, FIcon g, String name, java.awt.Color akzent) {
        Kennzahl k = new Kennzahl(g, name);
        k.setzeAkzent(akzent);
        karten.put(name, k);
        raster.add(k);
    }

    private void abschnitt(String text) {
        blatt.add(Box.createVerticalStrut(22));
        JLabel l = new JLabel(text.toUpperCase(Locale.GERMANY));
        ueberschriften.add(l);
        zeile(l);
        blatt.add(Box.createVerticalStrut(10));
    }

    private void zeile(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        blatt.add(c);
    }

    private static JPanel raster(int b, int h, int luecke) {
        JPanel p = new JPanel(new Raster(b, h, luecke));
        p.setOpaque(false);
        return p;
    }

    /** Setzt Farben und Schriften nach dem aktuellen Thema. */
    private void faerben() {
        blatt.setBackground(Look.grund());
        rollen.getViewport().setBackground(Look.grund());
        titel.setFont(Look.schrift(FFontRole.DISPLAY).deriveFont(30f));
        titel.setForeground(Look.text());
        unterzeile.setFont(Look.schrift(FFontRole.BODY));
        unterzeile.setForeground(Look.leise());
        for (JLabel l : ueberschriften) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD));
            l.setForeground(Look.gold());
        }
        laufZeile1.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD));
        laufZeile1.setForeground(Look.text());
        laufZeile2.setFont(Look.schrift(FFontRole.BODY));
        laufZeile2.setForeground(Look.leise());
        karten.get("Medien").setzeAkzent(Look.primaer());
        karten.get("Verweise").setzeAkzent(Look.akzent());
        karten.get("Eingelagert").setzeAkzent(Look.ok());
        karten.get("Adressen").setzeAkzent(Look.warnung());
        karten.get("Belegt").setzeAkzent(Look.gold());
        titel.setHorizontalAlignment(SwingConstants.LEFT);
    }

    /** Das Blatt folgt der Breite des Rollbereichs (Kacheln brechen um). */
    private final class Blatt extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;
        private final transient FTheme.ThemeListener themaBeobachter = t -> {
            faerben();
            repaint();
        };

        Blatt() {
            setOpaque(true);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            FTheme.getInstance().addThemeListener(themaBeobachter);
        }

        @Override
        public void removeNotify() {
            FTheme.getInstance().removeThemeListener(themaBeobachter);
            super.removeNotify();
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return Math.max(24, r.height - 48);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** Stapelt die Zeilen in voller Breite mit ihrer bevorzugten Höhe (die vom Raster von der Breite abhängt). */
    static final class Stapel implements LayoutManager {
        @Override
        public void addLayoutComponent(String n, Component c) {
        }

        @Override
        public void removeLayoutComponent(Component c) {
        }

        private static int hoehe(Component k, int w) {
            if (k.getWidth() != w) {
                k.setSize(w, Math.max(1, k.getHeight()));
            }
            return k.getPreferredSize().height;
        }

        @Override
        public Dimension preferredLayoutSize(Container c) {
            Insets i = c.getInsets();
            int w = Math.max(200, c.getWidth() - i.left - i.right);
            int h = i.top + i.bottom;
            int breit = 0;
            for (Component k : c.getComponents()) {
                if (k.isVisible()) {
                    h += hoehe(k, w);
                    breit = Math.max(breit, k.getMinimumSize().width);
                }
            }
            return new Dimension(breit + i.left + i.right, h);
        }

        @Override
        public Dimension minimumLayoutSize(Container c) {
            return preferredLayoutSize(c);
        }

        @Override
        public void layoutContainer(Container c) {
            Insets i = c.getInsets();
            int w = c.getWidth() - i.left - i.right;
            int y = i.top;
            for (Component k : c.getComponents()) {
                if (k.isVisible()) {
                    int h = hoehe(k, w);
                    k.setBounds(i.left, y, w, h);
                    y += h;
                }
            }
        }
    }

    /** Raster mit fester Mindestbreite je Zelle; die Spaltenzahl folgt der Breite. */
    static final class Raster implements LayoutManager {
        private final int breite;
        private final int hoehe;
        private final int luecke;

        Raster(int breite, int hoehe, int luecke) {
            this.breite = breite;
            this.hoehe = hoehe;
            this.luecke = luecke;
        }

        private int spalten(Container c) {
            Insets i = c.getInsets();
            int w = c.getWidth() > 0 ? c.getWidth() : (c.getParent() == null ? 1000 : c.getParent().getWidth());
            w -= i.left + i.right;
            return Math.max(1, Math.min(c.getComponentCount(), (w + luecke) / (breite + luecke)));
        }

        @Override
        public void addLayoutComponent(String n, Component c) {
        }

        @Override
        public void removeLayoutComponent(Component c) {
        }

        @Override
        public Dimension preferredLayoutSize(Container c) {
            int n = c.getComponentCount();
            int sp = spalten(c);
            int zeilen = (n + sp - 1) / Math.max(1, sp);
            Insets i = c.getInsets();
            return new Dimension(sp * breite + (sp - 1) * luecke + i.left + i.right,
                    zeilen * hoehe + Math.max(0, zeilen - 1) * luecke + i.top + i.bottom);
        }

        @Override
        public Dimension minimumLayoutSize(Container c) {
            return new Dimension(breite, hoehe);
        }

        @Override
        public void layoutContainer(Container c) {
            Insets i = c.getInsets();
            int sp = spalten(c);
            int w = c.getWidth() - i.left - i.right;
            int zb = Math.max(breite, (w - (sp - 1) * luecke) / sp);
            for (int k = 0; k < c.getComponentCount(); k++) {
                int x = i.left + (k % sp) * (zb + luecke);
                int y = i.top + (k / sp) * (hoehe + luecke);
                c.getComponent(k).setBounds(x, y, zb, hoehe);
            }
        }
    }
}
