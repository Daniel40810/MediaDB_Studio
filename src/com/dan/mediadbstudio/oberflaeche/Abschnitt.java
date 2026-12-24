package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Ein aufklappbarer Abschnitt des Detailblatts (Entscheidung B-6 A): Kopfzeile mit
 * Pfeil, Titel und einem Vermerk rechts, darunter der Inhalt.
 */
public class Abschnitt extends JPanel implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    private static final int KOPF = 30;
    private static final int EINZUG = 4;

    private final String titel;
    private final Kopf kopf = new Kopf();
    private final JComponent inhalt;
    private String vermerk = "";
    private boolean offen = true;

    public Abschnitt(String titel, JComponent inhalt) {
        this.titel = titel;
        this.inhalt = inhalt;
        setOpaque(false);
        setLayout(new Aufbau());
        add(kopf);
        add(inhalt);
    }

    public String titel() {
        return titel;
    }

    public void setzeVermerk(String v) {
        vermerk = v == null ? "" : v;
        kopf.repaint();
    }

    public String vermerk() {
        return vermerk;
    }

    public boolean offen() {
        return offen;
    }

    public void setzeOffen(boolean ja) {
        offen = ja;
        inhalt.setVisible(ja);
        revalidate();
        repaint();
    }

    public JComponent inhalt() {
        return inhalt;
    }

    @Override
    public int hoeheBei(int breite) {
        return KOPF + (offen ? 6 + Stapel.hoehe(inhalt, breite - EINZUG) + 8 : 0);
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 320;
        return new Dimension(w, hoeheBei(w));
    }

    private final class Aufbau implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return getPreferredSize();
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(100, KOPF);
        }

        @Override
        public void layoutContainer(Container parent) {
            int w = parent.getWidth();
            kopf.setBounds(0, 0, w, KOPF);
            if (offen) {
                inhalt.setBounds(EINZUG, KOPF + 6, w - EINZUG, Stapel.hoehe(inhalt, w - EINZUG));
            }
        }
    }

    private final class Kopf extends JComponent {
        private static final long serialVersionUID = 1L;
        private boolean ueber;

        Kopf() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    setzeOffen(!offen);
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    ueber = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    ueber = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                int h = getHeight();
                g2.setColor(Look.alpha(Look.flaeche(), ueber ? 255 : 200));
                g2.fillRoundRect(0, 0, getWidth(), h, 10, 10);
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(Look.primaer());
                Path2D p = new Path2D.Float();
                float cx = 14;
                float cy = h / 2f;
                if (offen) {
                    p.moveTo(cx - 4, cy - 2);
                    p.lineTo(cx, cy + 2);
                    p.lineTo(cx + 4, cy - 2);
                } else {
                    p.moveTo(cx - 2, cy - 4);
                    p.lineTo(cx + 2, cy);
                    p.lineTo(cx - 2, cy + 4);
                }
                g2.draw(p);
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 12.5f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Look.text());
                int base = (h + fm.getAscent() - fm.getDescent()) / 2;
                g2.drawString(titel, 28, base);
                if (!vermerk.isEmpty()) {
                    g2.setFont(Look.schrift(FFontRole.CAPTION));
                    FontMetrics fv = g2.getFontMetrics();
                    g2.setColor(Look.leise());
                    int frei = getWidth() - 40 - fm.stringWidth(titel) - 10;
                    String v = vermerk;
                    if (fv.stringWidth(v) > frei) {
                        int n = v.length();
                        while (n > 1 && fv.stringWidth(v.substring(0, n) + "…") > frei) {
                            n--;
                        }
                        v = v.substring(0, n) + "…";
                    }
                    g2.drawString(v, getWidth() - 10 - fv.stringWidth(v), base);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
