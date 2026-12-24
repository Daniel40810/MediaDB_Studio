package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FTheme;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

/** Ein kleiner gemalter Schalter an/aus; Klick oder Leertaste kippt ihn und meldet. */
public class Kippschalter extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int B = 26;
    private static final int H = 14;

    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private boolean an;
    private Runnable beiWechsel = () -> { };

    public Kippschalter() {
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setFocusable(true);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled()) {
                    requestFocusInWindow();
                    kippen();
                }
            }
        });
        getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "kippen");
        getActionMap().put("kippen", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (Kippschalter.this.isEnabled()) {
                    kippen();
                }
            }
        });
    }

    /** Kippt wie ein Klick (mit Meldung). */
    public void kippen() {
        an = !an;
        repaint();
        beiWechsel.run();
    }

    public void beiWechsel(Runnable r) {
        beiWechsel = r == null ? () -> { } : r;
    }

    public boolean an() {
        return an;
    }

    /** Setzt den Zustand ohne Meldung. */
    public void setze(boolean ja) {
        if (ja != an) {
            an = ja;
            repaint();
        }
    }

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
    public Dimension getPreferredSize() {
        return new Dimension(B + 4, H + 6);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int y = (getHeight() - H) / 2;
            int d = isEnabled() ? 255 : 90;
            g2.setColor(an ? Look.alpha(Look.primaer(), Math.min(d, 210)) : Look.alpha(Look.leise(), Math.min(d, 70)));
            g2.fillRoundRect(1, y, B, H, H, H);
            g2.setColor(isFocusOwner() ? Look.primaer() : Look.haarlinie());
            g2.drawRoundRect(1, y, B, H, H, H);
            g2.setColor(an ? Look.grund() : Look.alpha(Look.text(), Math.min(d, 190)));
            int k = H - 4;
            g2.fillOval(an ? 1 + B - k - 2 : 3, y + 2, k, k);
        } finally {
            g2.dispose();
        }
    }
}
