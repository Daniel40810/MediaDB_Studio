package com.dan.mediadbstudio.betrachter.dokument;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JTextArea;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultCaret;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;

/**
 * Text im Betrachter (Entscheidung C1-6 A): dicktengleich, nur lesend, mit Zeilennummern,
 * auf Wunsch mit sichtbaren Steuerzeichen (Tab →, Leerzeichen ·, Zeilenende LF, CRLF oder CR
 * so, wie es in der Datei steht) und Umbruch. Die Suche markiert alle Treffer, der aktuelle
 * leuchtet kräftiger; eine Fehlerzeile (F19) liegt rot hinterlegt.
 */
public class Textflaeche extends JTextArea implements Durchsuchbar {

    private static final long serialVersionUID = 1L;

    private final Klartext klartext;
    private final Zeilenleiste leiste = new Zeilenleiste();
    private final List<int[]> treffer = new ArrayList<>();
    private final List<Object> marken = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private boolean steuerzeichen;
    private int fehlerZeile = -1;
    private int vorn = -1;

    public Textflaeche(Klartext k) {
        super(k.text());
        this.klartext = k;
        setEditable(false);
        setOpaque(false);
        setTabSize(4);
        setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        ((DefaultCaret) getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        getCaret().setVisible(true);
        setCaretPosition(0);
        faerben();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setFont(Look.mono(13f));
        setForeground(Look.text());
        setCaretColor(Look.primaer());
        setSelectionColor(Look.alpha(Look.primaer(), 110));
        setSelectedTextColor(Look.text());
        markenSetzen();
        leiste.repaint();
        repaint();
    }

    /** In einer Rollfläche mit Zeilennummern. */
    public JComponent mitRand() {
        FScrollPane r = new FScrollPane(this) {
            private static final long serialVersionUID = 1L;
            private final FTheme.ThemeListener grund = t -> getViewport().setBackground(Look.flaeche());

            @Override
            public void addNotify() {
                super.addNotify();
                FTheme.getInstance().addThemeListener(grund);
                getViewport().setBackground(Look.flaeche());
            }

            @Override
            public void removeNotify() {
                FTheme.getInstance().removeThemeListener(grund);
                super.removeNotify();
            }
        };
        r.setBorder(BorderFactory.createEmptyBorder());
        r.setRowHeaderView(leiste);
        r.getVerticalScrollBar().setUnitIncrement(18);
        r.getHorizontalScrollBar().setUnitIncrement(18);
        r.getViewport().setOpaque(true);
        r.getViewport().setBackground(Look.flaeche());
        return r;
    }

    public Klartext klartext() {
        return klartext;
    }

    public void setzeSteuerzeichen(boolean ja) {
        steuerzeichen = ja;
        repaint();
    }

    public boolean steuerzeichen() {
        return steuerzeichen;
    }

    public void setzeUmbruch(boolean ja) {
        setLineWrap(ja);
        setWrapStyleWord(false);
        revalidate();
        leiste.revalidate();
        leiste.repaint();
        repaint();
    }

    /** Markiert eine Fehlerzeile (ab 1) und springt zur Spalte; 0 hebt auf. */
    public void markiereFehler(int zeile, int spalte) {
        fehlerZeile = zeile - 1;
        if (zeile > 0) {
            zeigeZeile(zeile, spalte);
        }
        leiste.repaint();
        repaint();
    }

    public int fehlerZeile() {
        return fehlerZeile + 1;
    }

    /** Rollt zu Zeile (ab 1) und setzt die Schreibmarke an die Spalte (ab 1). */
    public void zeigeZeile(int zeile, int spalte) {
        try {
            int z = Math.max(0, Math.min(getLineCount() - 1, zeile - 1));
            int a = getLineStartOffset(z);
            int e = getLineEndOffset(z);
            int p = Math.max(a, Math.min(Math.max(a, e - 1), a + Math.max(0, spalte - 1)));
            setCaretPosition(p);
            sichtbar(a);
        } catch (BadLocationException e) {
            // Zeile außerhalb: nichts
        }
    }

    private void sichtbar(int offset) {
        try {
            Rectangle2D r = modelToView2D(offset);
            if (r != null) {
                Rectangle v = getVisibleRect();
                Rectangle ziel = new Rectangle(0, (int) r.getY() - v.height / 3, 1, v.height);
                scrollRectToVisible(ziel);
                Rectangle h = new Rectangle((int) r.getX() - 40, (int) r.getY(), 80, (int) r.getHeight());
                scrollRectToVisible(h);
            }
        } catch (BadLocationException e) {
            // außerhalb
        }
    }

    /** Die Zeile (ab 1), in der die Schreibmarke steht. */
    public int zeileVorn() {
        try {
            return getLineOfOffset(getCaretPosition()) + 1;
        } catch (BadLocationException e) {
            return 1;
        }
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(Suchmuster muster) {
        Rollen.lasse(this);
        treffer.clear();
        treffer.addAll(muster.finden(getText()));
        vorn = treffer.isEmpty() ? -1 : 0;
        markenSetzen();
        return treffer.size();
    }

    @Override
    public void zeigeTreffer(int i) {
        if (treffer.isEmpty()) {
            return;
        }
        vorn = ((i % treffer.size()) + treffer.size()) % treffer.size();
        markenSetzen();
        int[] t = treffer.get(vorn);
        setCaretPosition(t[1]);
        sichtbar(t[0]);
        Rollen.halte(this, t[0], t[1]);
    }

    @Override
    public List<Stelle> stellen() {
        return Durchsuchbar.stellen(getText(), treffer);
    }

    public List<int[]> treffer() {
        return Collections.unmodifiableList(treffer);
    }

    private void markenSetzen() {
        Highlighter h = getHighlighter();
        if (h == null) {
            return;
        }
        for (Object m : marken) {
            h.removeHighlight(m);
        }
        marken.clear();
        Highlighter.HighlightPainter alle = new DefaultHighlighter.DefaultHighlightPainter(Look.alpha(Look.primaer(), 80));
        Highlighter.HighlightPainter aktuell = new DefaultHighlighter.DefaultHighlightPainter(
                Look.alpha(Look.akzent(), 170));
        for (int i = 0; i < treffer.size(); i++) {
            int[] t = treffer.get(i);
            try {
                marken.add(h.addHighlight(t[0], t[1], i == vorn ? aktuell : alle));
            } catch (BadLocationException e) {
                // passt nicht mehr
            }
        }
        repaint();
    }

    // ------------------------------------------------------------------ Malen

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(Look.flaeche());
            Rectangle clip = g2.getClipBounds();
            if (clip == null) {
                clip = new Rectangle(0, 0, getWidth(), getHeight());
            }
            g2.fillRect(clip.x, clip.y, clip.width, clip.height);
            if (fehlerZeile >= 0 && fehlerZeile < getLineCount()) {
                Rectangle2D a = modelToView2D(getLineStartOffset(fehlerZeile));
                Rectangle2D e = modelToView2D(Math.max(getLineStartOffset(fehlerZeile),
                        getLineEndOffset(fehlerZeile) - 1));
                if (a != null && e != null) {
                    g2.setColor(Look.alpha(Look.fehler(), 55));
                    g2.fillRect(0, (int) a.getY(), getWidth(), (int) (e.getMaxY() - a.getY()));
                    g2.setColor(Look.fehler());
                    g2.fillRect(0, (int) a.getY(), 3, (int) (e.getMaxY() - a.getY()));
                }
            }
        } catch (BadLocationException e) {
            // nichts
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
        if (steuerzeichen) {
            Graphics2D g3 = (Graphics2D) g.create();
            try {
                Look.glatt(g3);
                steuerzeichenMalen(g3);
            } finally {
                g3.dispose();
            }
        }
    }

    private void steuerzeichenMalen(Graphics2D g) {
        Rectangle v = getVisibleRect();
        int von = viewToModel2D(new Point(0, v.y));
        int bis = viewToModel2D(new Point(v.x + v.width, v.y + v.height));
        String t = getText();
        bis = Math.min(t.length(), Math.max(bis, von) + 1);
        Color farbe = Look.alpha(Look.leise(), 170);
        g.setColor(farbe);
        FontMetrics fm = getFontMetrics(getFont());
        java.awt.Font klein = Look.mono(9f);
        FontMetrics km = Look.masse(this, klein);
        try {
            for (int i = Math.max(0, von - 1); i < bis; i++) {
                char c = t.charAt(i);
                if (c != '\t' && c != ' ' && c != '\n') {
                    continue;
                }
                Rectangle2D r = modelToView2D(i);
                if (r == null) {
                    continue;
                }
                float y = (float) (r.getY() + fm.getAscent());
                if (c == ' ') {
                    float x = (float) (r.getX() + fm.charWidth(' ') / 2.0);
                    g.fill(new java.awt.geom.Ellipse2D.Float(x - 1.2f, (float) (r.getCenterY() - 1.2), 2.4f, 2.4f));
                } else if (c == '\t') {
                    Rectangle2D n = modelToView2D(i + 1);
                    double x1 = n != null && n.getY() == r.getY() ? n.getX() : r.getX() + fm.charWidth(' ') * 4;
                    double mx = r.getX() + 2;
                    double ex = Math.max(mx + 6, x1 - 3);
                    double cy = r.getCenterY();
                    g.draw(new java.awt.geom.Line2D.Double(mx, cy, ex, cy));
                    g.draw(new java.awt.geom.Line2D.Double(ex - 3.5, cy - 3, ex, cy));
                    g.draw(new java.awt.geom.Line2D.Double(ex - 3.5, cy + 3, ex, cy));
                } else {
                    int zeile = getLineOfOffset(i);
                    byte e = klartext.ende(zeile);
                    String s = e == Klartext.CRLF ? "CRLF" : e == Klartext.CR ? "CR" : "LF";
                    int w = km.stringWidth(s) + 6;
                    int x = (int) r.getX() + 3;
                    int h = km.getAscent() + 3;
                    int top = (int) (r.getCenterY() - h / 2.0);
                    g.setColor(Look.alpha(Look.leise(), 60));
                    g.fillRoundRect(x, top, w, h, 5, 5);
                    g.setColor(farbe);
                    g.setFont(klein);
                    g.drawString(s, x + 3, top + km.getAscent() + 1);
                    g.setFont(getFont());
                }
                if (y < 0) {
                    break;
                }
            }
        } catch (BadLocationException e) {
            // außerhalb
        }
    }

    /** Zeilennummern links der Textfläche; die Fehlerzeile rot. */
    private final class Zeilenleiste extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = Look.masse(this, Look.mono(11.5f));
            int stellen = Math.max(3, String.valueOf(Math.max(1, Textflaeche.this.getLineCount())).length());
            return new Dimension(fm.charWidth('0') * stellen + 18, Textflaeche.this.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                Rectangle c = g2.getClipBounds();
                if (c == null) {
                    c = new Rectangle(0, 0, getWidth(), getHeight());
                }
                g2.setColor(com.dan.fstyle.FColors.blend(Look.flaeche(), Look.grund(), 0.55f));
                g2.fillRect(c.x, c.y, c.width, c.height);
                g2.setColor(Look.haarlinie());
                g2.fillRect(getWidth() - 1, c.y, 1, c.height);
                g2.setFont(Look.mono(11.5f));
                FontMetrics fm = g2.getFontMetrics();
                JTextArea t = Textflaeche.this;
                int von = t.viewToModel2D(new Point(0, c.y));
                int bis = t.viewToModel2D(new Point(0, c.y + c.height));
                int z0 = t.getLineOfOffset(Math.max(0, von));
                int z1 = t.getLineOfOffset(Math.max(0, Math.min(t.getDocument().getLength(), bis)));
                for (int z = z0; z <= z1; z++) {
                    Rectangle2D r = t.modelToView2D(t.getLineStartOffset(z));
                    if (r == null) {
                        continue;
                    }
                    String s = String.valueOf(z + 1);
                    int y = (int) (r.getY() + (r.getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                    g2.setColor(z == fehlerZeile ? Look.fehler() : Look.alpha(Look.leise(), 190));
                    g2.drawString(s, getWidth() - 9 - fm.stringWidth(s), y);
                }
            } catch (BadLocationException e) {
                // nichts
            } finally {
                g2.dispose();
            }
        }
    }
}
