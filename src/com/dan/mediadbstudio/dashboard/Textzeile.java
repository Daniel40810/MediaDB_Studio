package com.dan.mediadbstudio.dashboard;

import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import javax.swing.JComponent;

/**
 * Eine Zeile Text, die das Dashboard selbst misst und malt ({@link Look#glatt}, {@link Look#masse}). Ein
 * {@code JLabel} misst mit gerundeten Zeichenbreiten: Bei 125 % Anzeigegröße gemessen und für ein Prüfbild mit 100 %
 * gemalt, fehlte am Ende ein Zeichen. Was nicht in die Breite passt, endet mit „…“ und steht ganz im Tooltip.
 */
class Textzeile extends JComponent {

    private static final long serialVersionUID = 1L;
    private String text;
    private boolean gekuerzt;

    Textzeile(String text) {
        this.text = text == null ? "" : text;
        setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        setForeground(Look.text());
    }

    final String getText() {
        return text;
    }

    final void setText(String t) {
        String neu = t == null ? "" : t;
        if (!neu.equals(text)) {
            text = neu;
            revalidate();
            repaint();
        }
    }

    /** Schrift und Farbe auf einmal. */
    final void zeichnen(float groesse, boolean fett, Color farbe) {
        setFont(Look.schrift(FFontRole.BODY).deriveFont(fett ? Font.BOLD : Font.PLAIN, groesse));
        setForeground(farbe);
    }

    /** War die Zeile beim letzten Malen zu schmal für ihren Text? */
    final boolean gekuerzt() {
        return gekuerzt;
    }

    @Override
    public Dimension getPreferredSize() {
        if (isPreferredSizeSet()) {
            return super.getPreferredSize();
        }
        FontMetrics fm = Look.masse(this, getFont());
        Insets in = getInsets();
        return new Dimension(fm.stringWidth(text) + 3 + in.left + in.right, fm.getHeight() + 2 + in.top + in.bottom);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(20, getPreferredSize().height);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setFont(getFont());
            g2.setColor(getForeground());
            FontMetrics fm = g2.getFontMetrics();
            Insets in = getInsets();
            int frei = getWidth() - in.left - in.right;
            String s = Querbalken.kuerzen(fm, text, frei);
            if (gekuerzt != !s.equals(text)) {
                gekuerzt = !gekuerzt;
                if (getToolTipText() == null || gekuerzt) {
                    setToolTipText(gekuerzt ? text : null);
                }
            }
            g2.drawString(s, in.left, in.top + (getHeight() - in.top - in.bottom + fm.getAscent() - fm.getDescent()) / 2);
        } finally {
            g2.dispose();
        }
    }
}
