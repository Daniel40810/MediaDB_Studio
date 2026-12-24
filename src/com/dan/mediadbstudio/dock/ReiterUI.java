package com.dan.mediadbstudio.dock;

import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.ftabpane.FTabbedPaneUI;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Path2D;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JTabbedPane;
import javax.swing.JViewport;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.event.ChangeListener;
import javax.swing.plaf.UIResource;

/**
 * Reiter, die blättern, wenn sie nicht in die Breite passen (Dock-Zonen, Betrachter): wie
 * {@link FTabbedPaneUI}, nur sehen die Pfeile am Rand aus wie das Studio – Swing malt dort helle Knöpfe –,
 * die Schließen-Kreuze bleiben beim Blättern an ihren Reitern, und der vordere Reiter ist ganz zu sehen,
 * auch wenn er eben dazukam oder das Fenster schmaler wurde.
 */
public final class ReiterUI extends FTabbedPaneUI {

    /** Während ein Reiter gemalt wird: seine Lage in der Leiste, nicht im Fenster (siehe unten). */
    private boolean malt;

    private final ComponentAdapter breite = new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent e) {
            SwingUtilities.invokeLater(ReiterUI.this::vorderenZeigen);
        }
    };
    private final ChangeListener wahl = e -> SwingUtilities.invokeLater(this::vorderenZeigen);

    @Override
    protected void installListeners() {
        super.installListeners();
        tabPane.addComponentListener(breite);
        tabPane.addChangeListener(wahl);
    }

    @Override
    protected void uninstallListeners() {
        tabPane.removeComponentListener(breite);
        tabPane.removeChangeListener(wahl);
        super.uninstallListeners();
    }

    /** Swing blättert nur bei der Wahl, und da kennt es einen neuen Reiter noch nicht. */
    private void vorderenZeigen() {
        JTabbedPane p = tabPane;
        int i = p == null ? -1 : p.getSelectedIndex();
        if (i < 0 || !p.isShowing()) {
            return;
        }
        p.validate();
        for (Component c : p.getComponents()) {
            if (c instanceof JViewport v && v.getView() instanceof JComponent reihe && i < rects.length) {
                reihe.scrollRectToVisible(new Rectangle(rects[i]));
            }
        }
    }

    @Override
    protected JButton createScrollButton(int richtung) {
        return new Pfeil(richtung);
    }

    @Override
    public void paint(Graphics g, JComponent c) {
        shadow = Look.haarlinie(); // der Riss am angeschnittenen Reiter, sonst fast weiß
        super.paint(g, c);
    }

    @Override
    protected void paintTab(Graphics g, int lage, Rectangle[] rects, int i, Rectangle symbol, Rectangle text) {
        malt = true;
        try {
            super.paintTab(g, lage, rects, i, symbol, text);
        } finally {
            malt = false;
        }
    }

    /**
     * FStyle fragt beim Malen des Kreuzes nach der sichtbaren Lage des Reiters. Gemalt wird aber in der
     * geblätterten Leiste: das Kreuz säße um die geblätterte Strecke daneben.
     */
    @Override
    public Rectangle getTabBounds(JTabbedPane p, int i) {
        return malt && i >= 0 && i < rects.length ? new Rectangle(rects[i]) : super.getTabBounds(p, i);
    }

    /** {@link UIResource}, sonst nimmt JTabbedPane den Knopf als weiteren Reiter auf. */
    private static final class Pfeil extends JButton implements UIResource {

        private static final long serialVersionUID = 1L;

        private final int richtung;

        Pfeil(int richtung) {
            this.richtung = richtung;
            setBorderPainted(false);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setFocusable(false);
            setRequestFocusEnabled(false);
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(18, 18);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Look.flaeche());
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(!isEnabled() ? Look.leise() : getModel().isRollover() ? Look.akzent() : Look.text());
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double x = getWidth() / 2.0;
            double y = getHeight() / 2.0;
            double r = richtung == SwingConstants.WEST || richtung == SwingConstants.NORTH ? -1 : 1;
            Path2D p = new Path2D.Double();
            p.moveTo(x - 2 * r, y - 4);
            p.lineTo(x + 2 * r, y);
            p.lineTo(x - 2 * r, y + 4);
            g2.draw(p);
            g2.dispose();
        }
    }
}
