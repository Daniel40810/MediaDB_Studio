package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Ein niedriges Textfeld im Stil von {@link Suchfeld} für Zeilen mit vielen Angaben (Werkstatt, Stufe
 * F1): gerundeter Rahmen, Platzhalter, auf Wunsch dicktengleich; rot umrandet, wenn die Eingabe nicht
 * gilt. {@link #setze} ändert den Text ohne Meldung.
 */
public class Kurzfeld extends JTextField {

    private static final long serialVersionUID = 1L;
    private static final int HOEHE = 24;

    private final String platzhalter;
    private final boolean mono;
    private final int breite;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiAenderung = () -> { };
    private boolean still;
    private boolean ungueltig;

    public Kurzfeld(String platzhalter, int breite, boolean mono) {
        this.platzhalter = platzhalter == null ? "" : platzhalter;
        this.breite = breite;
        this.mono = mono;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 9, 0, 9));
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
        faerben();
    }

    private void geaendert() {
        repaint();
        if (!still) {
            beiAenderung.run();
        }
    }

    /** Jede Änderung von Hand (oder über {@code setText}). */
    public void beiAenderung(Runnable r) {
        beiAenderung = r == null ? () -> { } : r;
    }

    /** Setzt den Text, ohne {@link #beiAenderung} zu rufen. */
    public void setze(String t) {
        String neu = t == null ? "" : t;
        if (neu.equals(getText())) {
            return;
        }
        still = true;
        try {
            setText(neu);
            setCaretPosition(0);
        } finally {
            still = false;
        }
    }

    public void setzeUngueltig(boolean ja) {
        if (ja != ungueltig) {
            ungueltig = ja;
            repaint();
        }
    }

    public boolean ungueltig() {
        return ungueltig;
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
        setFont(mono ? Look.mono(12f) : Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        setForeground(Look.text());
        setDisabledTextColor(Look.leise());
        setCaretColor(Look.primaer());
        setSelectionColor(Look.alpha(Look.primaer(), 110));
        setSelectedTextColor(Look.text());
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(breite, HOEHE);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(Math.min(breite, 60), HOEHE);
    }

    @Override
    public Insets getInsets() {
        return new Insets(0, 9, 0, 9);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int h = getHeight();
            int bogen = Math.min(h, 14);
            g2.setColor(isEnabled() ? Look.flaeche() : Look.alpha(Look.flaeche(), 120));
            g2.fillRoundRect(0, 0, getWidth() - 1, h - 1, bogen, bogen);
            g2.setStroke(new BasicStroke(hasFocus() || ungueltig ? 1.5f : 1f));
            g2.setColor(ungueltig ? Look.fehler() : hasFocus() ? Look.alpha(Look.primaer(), 210) : Look.haarlinie());
            g2.drawRoundRect(0, 0, getWidth() - 1, h - 1, bogen, bogen);
            if (getText().isEmpty() && !platzhalter.isEmpty()) {
                g2.setFont(getFont());
                g2.setColor(Look.alpha(Look.leise(), 170));
                g2.clipRect(8, 0, Math.max(0, getWidth() - 16), h);
                g2.drawString(platzhalter, 9,
                        (h + g2.getFontMetrics().getAscent() - g2.getFontMetrics().getDescent()) / 2);
            }
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
