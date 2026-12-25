package com.dan.mediadbstudio.oberflaeche;

import com.dan.fcodeeditor.FCodeEditor;
import com.dan.fcodeeditor.FCodeEditorStyler;
import com.dan.fcodeeditor.FCodeLanguage;
import com.dan.fscrollpane.FScrollBarUI;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;

/**
 * Ein {@link FCodeEditor} zum Lesen von SQL im Aussehen des Studios (Befund B2): dunkler Grund in den
 * Farben des Themas und die Rollbalken von FStyle. Ohne das zeigt der Editor weißes Papier und die
 * Rollbalken von Swing – helle Schlüsselwörter sind darauf kaum zu lesen.
 */
public final class Codeblatt {

    private Codeblatt() {
    }

    /** Ein Editor für SQL, nur zum Lesen, schon gefärbt. */
    public static FCodeEditor sql() {
        FCodeEditor e = new FCodeEditor();
        e.setLanguage(FCodeLanguage.SQL);
        e.setEditable(false);
        e.setAnimated(false);
        faerben(e);
        return e;
    }

    /** Färbt den Editor in den Farben des aktuellen Themas; nach einem Themenwechsel erneut rufen. */
    public static void faerben(FCodeEditor e) {
        FCodeEditorStyler s = new FCodeEditorStyler();
        s.background = Look.flaeche();
        s.plainText = Look.text();
        s.keywordColor = Look.primaer();
        s.stringColor = Look.gold();
        // der Akzent selbst ist auf dem dunklen Grund kaum zu lesen (1,6 : 1 in Labor, 2,6 : 1 in Nautik) – aufgehellt bleibt es
        // derselbe Ton (seit 0.14.4)
        s.numberColor = Look.lesbar(Look.akzent(), Look.flaeche());
        s.commentColor = Look.leise();
        s.operatorColor = Look.text();
        s.punctuationColor = Look.leise();
        s.keyColor = Look.primaer();
        s.customColor = Look.ok();
        s.gutterBackground = Look.grund();
        s.gutterText = Look.leise();
        s.currentLineHighlight = Look.alpha(Look.primaer(), 28);
        s.caretColor = Look.text();
        s.selectionColor = Look.alpha(Look.primaer(), 90);
        s.glassRim = Look.rand();
        s.font = Look.mono(13f);
        s.apply(e);
        rollbalken(e);
    }

    /** Setzt den Text und zeigt seinen Anfang (der Editor stünde sonst am Ende). */
    public static void setze(FCodeEditor e, String text) {
        e.setText(text == null ? "" : text);
        anfang(e);
    }

    private static void anfang(Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof JTextPane) {
                ((JTextPane) k).setCaretPosition(0);
            } else if (k instanceof Container) {
                anfang((Container) k);
            }
        }
    }

    /** Gibt den Rollbalken im Editor das Aussehen von FStyle. */
    private static void rollbalken(Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof JScrollPane) {
                JScrollPane p = (JScrollPane) k;
                p.setBorder(null);
                p.getViewport().setBackground(Look.flaeche());
                for (JScrollBar b : new JScrollBar[] {p.getVerticalScrollBar(), p.getHorizontalScrollBar()}) {
                    if (b != null && !(b.getUI() instanceof FScrollBarUI)) {
                        b.setUI(new FScrollBarUI());
                    }
                    if (b != null) {
                        b.setBackground(Look.flaeche());
                    }
                }
            } else if (k instanceof javax.swing.JLabel) {
                // die Zeile unter dem Text: Sprache, Zeile und Spalte, Zeichenzahl
                k.setForeground(Look.leise());
            } else if (k instanceof Container) {
                rollbalken((Container) k);
            }
        }
    }

    /** Für die Prüfklassen: Hat das Blatt dunkles Papier und die Rollbalken von FStyle? */
    public static boolean dunkel(FCodeEditor e) {
        return dunkel((Container) e, new boolean[2]);
    }

    /**
     * Für die Prüfklassen: der schwächste Kontrast der eingefärbten Zeichen gegen das Papier; Leerraum zählt nicht. 21,
     * wenn nichts dasteht.
     */
    public static double kontrast(FCodeEditor e) {
        JTextPane t = text(e);
        double k = 21;
        if (t != null) {
            String s = t.getText();
            javax.swing.text.StyledDocument d = t.getStyledDocument();
            for (int i = 0; i < Math.min(s.length(), d.getLength()); i++) {
                if (!Character.isWhitespace(s.charAt(i))) {
                    k = Math.min(k, Look.kontrast(d.getForeground(d.getCharacterElement(i).getAttributes()),
                            t.getBackground()));
                }
            }
        }
        return k;
    }

    private static JTextPane text(Container c) {
        for (Component k : c.getComponents()) {
            JTextPane t = k instanceof JTextPane p ? p : k instanceof Container x ? text(x) : null;
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    private static boolean dunkel(Container c, boolean[] gefunden) {
        boolean ok = true;
        for (Component k : c.getComponents()) {
            if (k instanceof JTextPane) {
                Color g = k.getBackground();
                gefunden[0] = true;
                ok &= g.getRed() + g.getGreen() + g.getBlue() < 3 * 96;
            } else if (k instanceof JScrollBar) {
                gefunden[1] = true;
                ok &= ((JScrollBar) k).getUI() instanceof FScrollBarUI;
            }
            if (k instanceof Container) {
                ok &= dunkel((Container) k, gefunden);
            }
        }
        return ok && (c instanceof FCodeEditor ? gefunden[0] && gefunden[1] : true);
    }
}
