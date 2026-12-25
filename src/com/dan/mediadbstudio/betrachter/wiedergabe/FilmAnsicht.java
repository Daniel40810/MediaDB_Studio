package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GraphicsConfiguration;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.PointerInfo;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.function.BiConsumer;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

/**
 * Film oder Ton im Betrachter (Teilstufe D2, Entscheidungen 4, 5 und 9 zu Stufe D): oben die
 * {@link Videoflaeche}, darunter die {@link Transportleiste}. Die Ansicht öffnet im Zustand „bereit“ und spielt erst
 * auf Wunsch; sie hält an, sobald sie nicht mehr zu sehen ist, und gibt den Abspieler mit {@link #schliessen()}
 * frei.
 *
 * <p>Tasten, solange die Fläche den Fokus hat: Leertaste oder K spielt und hält an, ← und → springen 5 Sekunden,
 * ↑ und ↓ stellen die Lautstärke, M schaltet den Ton, F11 oder F das Vollbild (Esc verlässt es), Pos1 springt an
 * den Anfang, Bild ↑ und Bild ↓ zu den Sprungmarken. Ein Klick auf das Bild spielt oder hält an, ein Doppelklick
 * schaltet das Vollbild.</p>
 */
public final class FilmAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;
    /** So weit springen ← und →. */
    public static final long SPRUNG_MS = 5_000;
    /** Im Vollbild verschwindet die Leiste nach dieser Zeit ohne Mausbewegung. */
    static final int LEISTE_WEG_MS = 2_500;

    // Lautstärke und Ton aus gelten für den nächsten Film weiter
    private static int lautstaerkeZuletzt = 80;
    private static boolean stummZuletzt;

    private final transient Abspieler abspieler;
    private final boolean ton;
    private final Videoflaeche flaeche;
    private final Transportleiste leiste = new Transportleiste();
    private final Buehne buehne = new Buehne();
    private final JLabel platzhalter = new JLabel("Die Wiedergabe läuft im Vollbild – Esc holt sie zurück.",
            SwingConstants.CENTER);
    private final Timer uhr;
    private final Timer mauswache;
    private final Timer klick;
    private transient BiConsumer<String, Boolean> melder = (t, f) -> { };
    private JFrame vollbildFenster;
    private long[] marken = new long[0];
    private transient Medienquelle quelle;
    private Point mausZuletzt;
    private long mausSeit;
    private boolean zu;

    /**
     * @param ton        {@code true} für Ton: ohne Bild, ohne Vollbild
     * @param titel      der Titel des Mediums
     * @param unterzeile was darunter steht, etwa Dateiname und Größe
     */
    public FilmAnsicht(Abspieler abspieler, boolean ton, String titel, String unterzeile) {
        super(new BorderLayout());
        this.abspieler = abspieler;
        this.ton = ton;
        this.flaeche = new Videoflaeche(abspieler, ton, titel, unterzeile);
        setOpaque(true);
        setBackground(new Color(6, 8, 12));
        buehne.add(leiste);
        buehne.add(flaeche);
        add(buehne, BorderLayout.CENTER);
        platzhalter.setForeground(new Color(170, 182, 196));
        platzhalter.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));

        uhr = new Timer(100, e -> zeigeZeit());
        mauswache = new Timer(250, e -> mausPruefen());
        Object mehrfach = Toolkit.getDefaultToolkit().getDesktopProperty("awt.multiClickInterval");
        klick = new Timer(Math.min(300, mehrfach instanceof Integer i ? i : 300), e -> umschalten());
        klick.setRepeats(false);

        abspieler.setzeLautstaerke(lautstaerkeZuletzt);
        abspieler.setzeStumm(stummZuletzt);
        leiste.lautstaerke.setzeAnteil(lautstaerkeZuletzt / 100.0);
        leiste.setzeStumm(stummZuletzt);
        leiste.vollbild.setVisible(!ton);
        leiste.stelle.setzeHinweis(a -> abspieler.dauerMs() > 0 ? Transportleiste.zeittext(Math.round(a
                * abspieler.dauerMs())) : null);
        verdrahten();
        tasten();
        abspieler.beobachten(new Abspieler.Beobachter() {
            @Override
            public void zustand(Zustand z) {
                zeigeZustand();
            }

            @Override
            public void dauer(long ms) {
                zeigeZustand();
            }

            @Override
            public void bildgroesse() {
                flaeche.repaint();
            }

            @Override
            public void bild() {
                flaeche.repaint();
            }

            @Override
            public void fehler(String text) {
                flaeche.setzeFehler(text);
                melder.accept("Wiedergabe gescheitert: " + text, true);
            }
        });
        // nicht mehr zu sehen (anderer Reiter, anderes Modul): anhalten, Vollbild verlassen
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !isShowing() && !zu) {
                setzeVollbild(false);
                if (abspieler.zustand() == Zustand.SPIELT || abspieler.zustand() == Zustand.LAEDT) {
                    abspieler.pause();
                }
            }
        });
        zeigeZustand();
    }

    private void verdrahten() {
        leiste.spielen.beobachten(this::umschalten);
        leiste.zurueck.beobachten(() -> springeUm(-SPRUNG_MS));
        leiste.vor.beobachten(() -> springeUm(SPRUNG_MS));
        leiste.kapitelZurueck.beobachten(() -> zurMarke(false));
        leiste.kapitelVor.beobachten(() -> zurMarke(true));
        leiste.ton.beobachten(() -> setzeStumm(!abspieler.stumm()));
        leiste.vollbild.beobachten(() -> setzeVollbild(!vollbild()));
        leiste.stelle.beobachten((anteil, zieht) -> {
            long d = abspieler.dauerMs();
            if (d > 0) {
                long hin = Math.round(anteil * d);
                // beim Ziehen läuft nur die Zeit mit; gesprungen wird beim Loslassen – ein Sprung, ein Stück
                // aus der Datenbank
                leiste.setzeZeiten(hin, d);
                if (!zieht) {
                    abspieler.springe(hin);
                }
            }
        });
        leiste.lautstaerke.beobachten((anteil, zieht) -> setzeLautstaerke((int) Math.round(anteil * 100)));
        leiste.tempo.beobachten(() -> {
            try {
                abspieler.setzeTempo(Float.parseFloat(leiste.tempo.gewaehlt()));
            } catch (RuntimeException x) {
                // die Pille kennt nur die Tempi der Leiste
            }
        });
        flaeche.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                flaeche.requestFocusInWindow();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) {
                    return;
                }
                if (e.getClickCount() == 2 && !ton) {
                    klick.stop();
                    setzeVollbild(!vollbild());
                } else if (e.getClickCount() == 1) {
                    // erst nach der Frist für den Doppelklick: der soll nicht zweimal umschalten
                    klick.restart();
                }
            }
        });
    }

    private void tasten() {
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "spielen", this::umschalten);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_K, 0), "spielen", this::umschalten);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), "zurueck", () -> springeUm(-SPRUNG_MS));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), "vor", () -> springeUm(SPRUNG_MS));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "lauter", () -> setzeLautstaerke(abspieler.lautstaerke() + 5));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "leiser", () -> setzeLautstaerke(abspieler.lautstaerke() - 5));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_M, 0), "stumm", () -> setzeStumm(!abspieler.stumm()));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_HOME, 0), "anfang", () -> springe(0));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0), "marke.zurueck", () -> zurMarke(false));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0), "marke.vor", () -> zurMarke(true));
        if (!ton) {
            taste(KeyStroke.getKeyStroke(KeyEvent.VK_F11, 0), "vollbild", () -> setzeVollbild(!vollbild()));
            taste(KeyStroke.getKeyStroke(KeyEvent.VK_F, 0), "vollbild", () -> setzeVollbild(!vollbild()));
            taste(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "vollbild.aus", () -> setzeVollbild(false));
            taste(KeyStroke.getKeyStroke(KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK), "vollbild.aus",
                    () -> setzeVollbild(false));
        }
    }

    private void taste(KeyStroke k, String name, Runnable r) {
        buehne.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(k, "wiedergabe." + name);
        buehne.getActionMap().put("wiedergabe." + name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    // ------------------------------------------------------------------ bedienen

    /** Lädt ein Medium in den Abspieler, ohne es zu starten. */
    public void lade(Medienquelle q) {
        quelle = q;
        abspieler.lade(q);
    }

    /** Was geladen ist; {@code null}, solange nichts geladen wurde. */
    public Medienquelle quelle() {
        return quelle;
    }

    /** Wohin Meldungen gehen: der Text und ob er ein Fehler ist. */
    public void beiMeldung(BiConsumer<String, Boolean> m) {
        melder = m == null ? (t, f) -> { } : m;
    }

    /** Spielt oder hält an – Leertaste, Klick, der große Knopf. */
    public void umschalten() {
        Zustand z = abspieler.zustand();
        if (z == Zustand.SPIELT) {
            abspieler.pause();
        } else if (z != Zustand.LEER && z != Zustand.FEHLER && z != Zustand.LAEDT) {
            abspieler.spielen();
        }
    }

    public void springe(long ms) {
        Zustand z = abspieler.zustand();
        if (z != Zustand.LEER && z != Zustand.FEHLER) {
            abspieler.springe(ms);
            zeigeZeit();
        }
    }

    /** Springt von der jetzigen Stelle aus. */
    public void springeUm(long ms) {
        springe(Math.max(0, abspieler.zeitMs() + ms));
    }

    public void setzeLautstaerke(int prozent) {
        int p = Math.max(0, Math.min(100, prozent));
        lautstaerkeZuletzt = p;
        abspieler.setzeLautstaerke(p);
        leiste.lautstaerke.setzeAnteil(p / 100.0);
        if (p > 0 && abspieler.stumm()) {
            setzeStumm(false);
        }
    }

    public void setzeStumm(boolean stumm) {
        stummZuletzt = stumm;
        abspieler.setzeStumm(stumm);
        leiste.setzeStumm(stumm);
    }

    /**
     * Die Sprungmarken des Mediums in Millisekunden (Entscheidung 10; gefüllt ab D3): Striche auf der Leiste, Ziele
     * für „Kapitel vor“ und „Kapitel zurück“.
     */
    public void setzeMarken(long[] ms) {
        marken = ms == null ? new long[0] : ms.clone();
        Arrays.sort(marken);
        zeigeZustand();
    }

    /** Springt zur nächsten Marke oder zu der davor; kurz hinter einer Marke geht „zurück“ zur vorigen. */
    public void zurMarke(boolean vor) {
        long jetzt = abspieler.zeitMs();
        Long ziel = null;
        if (vor) {
            for (long m : marken) {
                if (m > jetzt + 250) {
                    ziel = m;
                    break;
                }
            }
        } else {
            for (long m : marken) {
                if (m < jetzt - 2_000) {
                    ziel = m;
                }
            }
            if (ziel == null && marken.length > 0) {
                ziel = 0L;
            }
        }
        if (ziel != null) {
            springe(ziel);
        }
    }

    // ------------------------------------------------------------------ zeigen

    private void zeigeZustand() {
        if (zu) {
            return;
        }
        Zustand z = abspieler.zustand();
        long d = abspieler.dauerMs();
        boolean da = z != Zustand.LEER && z != Zustand.FEHLER;
        leiste.setzeSpielt(z == Zustand.SPIELT || z == Zustand.LAEDT);
        leiste.spielen.setEnabled(da && z != Zustand.LAEDT);
        leiste.zurueck.setEnabled(da);
        leiste.vor.setEnabled(da);
        leiste.stelle.setEnabled(da && d > 0);
        leiste.tempo.setEnabled(da);
        leiste.kapitelZurueck.setEnabled(da && marken.length > 0);
        leiste.kapitelVor.setEnabled(da && marken.length > 0);
        double[] striche = new double[d > 0 ? marken.length : 0];
        for (int i = 0; i < striche.length; i++) {
            striche[i] = (double) marken[i] / d;
        }
        leiste.stelle.setzeMarken(striche);
        if (z == Zustand.SPIELT) {
            if (!uhr.isRunning()) {
                uhr.start();
            }
        } else {
            uhr.stop();
        }
        zeigeZeit();
        if (vollbild()) {
            leisteZeigen(true);
        }
        flaeche.repaint();
    }

    private void zeigeZeit() {
        if (!leiste.stelle.zieht()) {
            leiste.setzeZeiten(abspieler.zeitMs(), abspieler.dauerMs());
        }
    }

    // ------------------------------------------------------------------ Vollbild

    public boolean vollbild() {
        return vollbildFenster != null;
    }

    /** Schaltet das Vollbild: Bild und Leiste ziehen in ein eigenes Fenster über den ganzen Bildschirm und zurück. */
    public void setzeVollbild(boolean an) {
        if (an == vollbild() || (an && (ton || zu || !isShowing()))) {
            return;
        }
        if (an) {
            Window eltern = SwingUtilities.getWindowAncestor(this);
            GraphicsConfiguration gc = eltern != null ? eltern.getGraphicsConfiguration() : getGraphicsConfiguration();
            JFrame f = new JFrame(eltern instanceof java.awt.Frame fr ? fr.getTitle() : "MediaDB_Studio", gc);
            f.setUndecorated(true);
            f.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            f.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    setzeVollbild(false);
                }
            });
            if (eltern instanceof java.awt.Frame fr) {
                f.setIconImages(fr.getIconImages());
            }
            f.getContentPane().setBackground(Color.BLACK);
            remove(buehne);
            add(platzhalter, BorderLayout.CENTER);
            revalidate();
            repaint();
            buehne.vollbild = true;
            f.getContentPane().add(buehne, BorderLayout.CENTER);
            Rectangle r = gc.getBounds();
            f.setBounds(r);
            vollbildFenster = f;
            f.setVisible(true);
            leiste.setzeVollbild(true);
            mausZuletzt = null;
            mausSeit = System.currentTimeMillis();
            mauswache.start();
            SwingUtilities.invokeLater(flaeche::requestFocusInWindow);
        } else {
            JFrame f = vollbildFenster;
            vollbildFenster = null;
            mauswache.stop();
            buehne.vollbild = false;
            f.getContentPane().remove(buehne);
            f.dispose();
            remove(platzhalter);
            add(buehne, BorderLayout.CENTER);
            leisteZeigen(true);
            leiste.setzeVollbild(false);
            revalidate();
            repaint();
            SwingUtilities.invokeLater(flaeche::requestFocusInWindow);
        }
    }

    /** Im Vollbild: Ruht die Maus beim Spielen, verschwinden Leiste und Zeiger; bewegt sie sich, sind sie wieder da. */
    private void mausPruefen() {
        if (!vollbild()) {
            return;
        }
        PointerInfo pi = MouseInfo.getPointerInfo();
        Point jetzt = pi == null ? null : pi.getLocation();
        long t = System.currentTimeMillis();
        boolean bewegt = jetzt != null && !jetzt.equals(mausZuletzt);
        boolean aufLeiste = false;
        if (jetzt != null && leiste.isShowing()) {
            Point p = new Point(jetzt);
            SwingUtilities.convertPointFromScreen(p, leiste);
            aufLeiste = leiste.contains(p);
        }
        if (bewegt || aufLeiste || abspieler.zustand() != Zustand.SPIELT || leiste.stelle.zieht()) {
            mausZuletzt = jetzt;
            mausSeit = t;
            leisteZeigen(true);
        } else if (t - mausSeit >= LEISTE_WEG_MS) {
            leisteZeigen(false);
        }
    }

    private void leisteZeigen(boolean ja) {
        if (leiste.isVisible() != ja) {
            leiste.setVisible(ja);
            flaeche.setCursor(ja ? Cursor.getDefaultCursor() : Toolkit.getDefaultToolkit().createCustomCursor(
                    new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), new Point(0, 0), "kein Zeiger"));
            buehne.revalidate();
            buehne.repaint();
        }
    }

    // ------------------------------------------------------------------ Ende

    /** Hält an und gibt den Abspieler frei – und mit ihm die Verbindung, aus der er liest. */
    public void schliessen() {
        if (zu) {
            return;
        }
        setzeVollbild(false);
        zu = true;
        uhr.stop();
        mauswache.stop();
        klick.stop();
        abspieler.schliessen();
    }

    public boolean geschlossen() {
        return zu;
    }

    // ------------------------------------------------------------------ für Modul und Prüfklassen

    public Abspieler abspieler() {
        return abspieler;
    }

    public boolean ton() {
        return ton;
    }

    public Transportleiste leiste() {
        return leiste;
    }

    public Videoflaeche flaeche() {
        return flaeche;
    }

    public long[] marken() {
        return marken.clone();
    }

    /** Was die Ansicht gerade sagt: Zustand, Zeit, Dauer – für Prüfklassen. */
    public String infoText() {
        return (ton ? "Ton" : "Film") + " · " + abspieler.zustand().text() + " · " + leiste.zeit() + " / "
                + leiste.dauer();
    }

    /** Bild über die ganze Fläche, die Leiste darunter – im Vollbild liegt sie über dem Bild. */
    private final class Buehne extends JPanel {

        private static final long serialVersionUID = 1L;
        private boolean vollbild;

        Buehne() {
            super(null);
            setOpaque(true);
            setBackground(new Color(6, 8, 12));
        }

        @Override
        public boolean isOptimizedDrawingEnabled() {
            // im Vollbild überdeckt die Leiste das Bild
            return !vollbild;
        }

        @Override
        public void doLayout() {
            int w = getWidth();
            int h = getHeight();
            Dimension d = leiste.getPreferredSize();
            if (vollbild) {
                int b = Math.min(w - 48, 1400);
                flaeche.setBounds(0, 0, w, h);
                leiste.setBounds((w - b) / 2, h - d.height - 18, b, d.height);
            } else {
                int lh = leiste.isVisible() ? d.height : 0;
                flaeche.setBounds(0, 0, w, Math.max(0, h - lh));
                leiste.setBounds(0, h - lh, w, lh);
            }
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension f = flaeche.getPreferredSize();
            Dimension l = leiste.getPreferredSize();
            return new Dimension(Math.max(f.width, l.width), f.height + l.height);
        }

        @Override
        public Dimension getMinimumSize() {
            Dimension l = leiste.getMinimumSize();
            return new Dimension(Math.max(320, l.width), 90 + leiste.getPreferredSize().height);
        }
    }
}
