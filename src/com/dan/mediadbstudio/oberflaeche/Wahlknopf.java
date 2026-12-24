package com.dan.mediadbstudio.oberflaeche;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import java.awt.BasicStroke;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Ein {@link FButton}, dem man ansieht, ob er gerade gilt: mit Rahmen und Hauch in der Primärfarbe (Stufe H3). Die Varianten
 * von FButton unterscheiden sich dafür zu wenig. Für die Sichten im Kopf eines Reiters und für die Handlung, die ansteht.
 */
public class Wahlknopf extends FButton {

    private static final long serialVersionUID = 1L;
    private boolean aktiv;

    public Wahlknopf(String text, String hilfe) {
        super(text);
        setVariant(FButtonVariant.GHOST);
        setToolTipText(hilfe);
        setFocusable(false);
    }

    public void setzeAktiv(boolean ja) {
        if (aktiv != ja) {
            aktiv = ja;
            repaint();
        }
    }

    public boolean aktiv() {
        return aktiv;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (!aktiv || !isEnabled()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth() - 5;
            int h = getHeight() - 5;
            g2.setColor(Look.alpha(Look.primaer(), 38));
            g2.fillRoundRect(2, 2, w, h, 16, 16);
            g2.setStroke(new BasicStroke(1.4f));
            g2.setColor(Look.alpha(Look.primaer(), 220));
            g2.drawRoundRect(2, 2, w, h, 16, 16);
        } finally {
            g2.dispose();
        }
    }
}
