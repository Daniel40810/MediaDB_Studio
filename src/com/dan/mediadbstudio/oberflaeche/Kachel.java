package com.dan.mediadbstudio.oberflaeche;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import java.awt.AlphaComposite;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * Klickbare Kachel mit Glyphe, Titel und Zeile darunter (nach den Schnellstart-
 * Kacheln aus CTX_Studio). Geplante Module erscheinen blass mit ihrer Stufe.
 */
public class Kachel extends JComponent {

    private static final long serialVersionUID = 1L;

    private final FIcon glyphe;
    private final String titel;
    private final String zeile;
    private final String marke;
    private final boolean geplant;
    private final Runnable aktion;
    private float hover;
    private float hoverZiel;
    private final Timer timer;

    /**
     * @param marke   kleine Marke oben rechts, z. B. „B“ oder „A1“
     * @param geplant blass zeichnen (Modul noch nicht gebaut)
     */
    public Kachel(FIcon glyphe, String titel, String zeile, String marke, boolean geplant, Runnable aktion) {
        this.glyphe = glyphe;
        this.titel = titel;
        this.zeile = zeile;
        this.marke = marke;
        this.geplant = geplant;
        this.aktion = aktion;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(titel + " – " + zeile);
        timer = new Timer(16, e -> {
            hover += (hoverZiel - hover) * 0.22f;
            if (Math.abs(hoverZiel - hover) < 0.004f) {
                hover = hoverZiel;
                ((Timer) e.getSource()).stop();
            }
            repaint();
        });
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hoverZiel = 1;
                timer.start();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverZiel = 0;
                timer.start();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (aktion != null) {
                    aktion.run();
                }
            }
        });
    }

    public String titel() {
        return titel;
    }

    public boolean geplant() {
        return geplant;
    }

    /** Wie ein Klick (für Prüfklassen). */
    public void klicken() {
        if (aktion != null) {
            aktion.run();
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(210, 68);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            if (geplant) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f + 0.25f * hover));
            }
            RoundRectangle2D r = new RoundRectangle2D.Float(3, 3 - hover * 2, getWidth() - 6, getHeight() - 7, 14, 14);
            g2.setColor(FColors.withAlpha(Look.primaer(), (int) (40 * hover)));
            g2.fill(new RoundRectangle2D.Float(1, 2 - hover * 2, getWidth() - 2, getHeight() - 3, 16, 16));
            g2.setColor(FColors.blend(Look.flaeche(), Look.primaer(), 0.04f + 0.06f * hover));
            g2.fill(r);
            g2.setColor(FColors.withAlpha(Look.rand(), 60 + (int) (80 * hover)));
            g2.draw(r);
            Graphics2D gi = (Graphics2D) g2.create();
            gi.translate(14, (int) (r.getY() + (r.getHeight() - 26) / 2));
            glyphe.paintGlyph(gi, 26);
            gi.dispose();
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD));
            g2.setColor(Look.text());
            g2.drawString(titel, 52, (int) r.getY() + 25);
            g2.setFont(Look.schrift(FFontRole.CAPTION));
            g2.setColor(Look.leise());
            g2.drawString(zeile, 52, (int) r.getY() + 43);
            if (marke != null && !marke.isEmpty()) {
                int mb = g2.getFontMetrics().stringWidth(marke) + 12;
                int mx = (int) (r.getX() + r.getWidth() - mb - 8);
                int my = (int) r.getY() + 8;
                g2.setColor(FColors.withAlpha(geplant ? Look.leise() : Look.gold(), 50));
                g2.fillRoundRect(mx, my, mb, 16, 16, 16);
                g2.setColor(geplant ? Look.leise() : Look.gold());
                g2.drawString(marke, mx + 6, my + 12);
            }
        } finally {
            g2.dispose();
        }
    }
}
