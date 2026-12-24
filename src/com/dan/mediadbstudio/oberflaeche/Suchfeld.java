package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import javax.swing.BorderFactory;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Schmales Suchfeld im Stil des Studios: Lupe links, Platzhalter, ein × zum Leeren.
 * Meldet jede Änderung sofort (Entscheidung B-5 A: die Suche läuft im Speicher).
 */
public class Suchfeld extends JTextField {

    private static final long serialVersionUID = 1L;
    private static final int HOEHE = 30;

    private final String platzhalter;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiAenderung;

    public Suchfeld(String platzhalter) {
        this.platzhalter = platzhalter;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 30, 0, 28));
        getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                geaendert();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                geaendert();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                geaendert();
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (aufKreuz(e.getX()) && !getText().isEmpty()) {
                    setText("");
                    e.consume();
                }
            }
        });
        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                setCursor(aufKreuz(e.getX()) && !getText().isEmpty() ? Cursor.getDefaultCursor()
                        : Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
            }
        });
        faerben();
    }

    private boolean aufKreuz(int x) {
        return x > getWidth() - 26;
    }

    private void geaendert() {
        repaint();
        if (beiAenderung != null) {
            beiAenderung.run();
        }
    }

    public void beiAenderung(Runnable r) {
        this.beiAenderung = r;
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
        setFont(Look.schrift(FFontRole.BODY));
        setForeground(Look.text());
        setCaretColor(Look.primaer());
        setSelectionColor(Look.alpha(Look.primaer(), 110));
        setSelectedTextColor(Look.text());
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(280, HOEHE);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(140, HOEHE);
    }

    @Override
    public Insets getInsets() {
        return new Insets(0, 30, 0, 28);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int h = getHeight();
            g2.setColor(Look.flaeche());
            g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
            g2.setStroke(new BasicStroke(hasFocus() ? 1.6f : 1f));
            g2.setColor(hasFocus() ? Look.alpha(Look.primaer(), 210) : Look.haarlinie());
            g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, h, h);
            // Lupe
            g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(hasFocus() ? Look.primaer() : Look.leise());
            float cy = h / 2f;
            g2.draw(new Ellipse2D.Float(11, cy - 6, 10, 10));
            g2.draw(new Line2D.Float(19.5f, cy + 2.5f, 23, cy + 6));
            if (getText().isEmpty()) {
                g2.setFont(getFont());
                g2.setColor(Look.alpha(Look.leise(), 170));
                g2.drawString(platzhalter, 30, (h + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2);
            } else {
                // × zum Leeren
                float x = getWidth() - 16;
                g2.setColor(Look.leise());
                g2.draw(new Line2D.Float(x - 4, cy - 4, x + 4, cy + 4));
                g2.draw(new Line2D.Float(x - 4, cy + 4, x + 4, cy - 4));
            }
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
