package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.DefaultCaret;

/**
 * Das mehrzeilige Gegenstück zu {@link Kurzfeld} (Stufe H3): bricht um und wächst mit dem Text, mindestens so hoch wie
 * {@code zeilen}. Tab geht zum nächsten Feld.
 */
public class Langfeld extends JTextArea implements Breitenhoehe {

    private static final long serialVersionUID = 1L;

    private final String platzhalter;
    private final int zeilen;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Runnable beiAenderung = () -> { };
    private boolean still;

    public Langfeld(String platzhalter, int zeilen) {
        this.platzhalter = platzhalter == null ? "" : platzhalter;
        this.zeilen = zeilen;
        setOpaque(false);
        setLineWrap(true);
        setWrapStyleWord(true);
        setBorder(BorderFactory.createEmptyBorder(5, 9, 5, 9));
        setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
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
        // nicht hier: während der Meldung des Dokuments darf die Schrift nicht wechseln
        SwingUtilities.invokeLater(this::schriftSetzen);
        revalidate();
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
        // Die Schreibmarke bleibt dabei stehen: Rückte sie mit, rollte sie danach ihr Feld ins Bild – eine Rollfläche mit
        // mehreren Feldern stand dann beim letzten statt am Anfang (seit 0.14.5)
        DefaultCaret marke = getCaret() instanceof DefaultCaret c ? c : null;
        int wie = marke == null ? 0 : marke.getUpdatePolicy();
        still = true;
        try {
            if (marke != null) {
                marke.setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
            }
            setText(neu);
            if (getCaretPosition() != 0) {
                setCaretPosition(0);
            }
        } finally {
            if (marke != null) {
                marke.setUpdatePolicy(wie);
            }
            still = false;
        }
        schriftSetzen();
    }

    /** Die Schrift des Themas, oder eine Ersatzschrift, solange im Text ein Zeichen steht, das ihr fehlt. */
    private void schriftSetzen() {
        Font f = Look.fuerText(Look.schrift(FFontRole.BODY).deriveFont(12.5f), getText());
        if (!f.equals(getFont())) {
            setFont(f);
        }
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
        schriftSetzen();
        setForeground(Look.text());
        setDisabledTextColor(Look.leise());
        setCaretColor(Look.primaer());
        setSelectionColor(Look.alpha(Look.primaer(), 110));
        setSelectedTextColor(Look.text());
        repaint();
    }

    @Override
    public int hoeheBei(int breite) {
        int mindestens = zeilen * getFontMetrics(getFont()).getHeight() + 10;
        if (breite != getWidth()) {
            setSize(breite, Math.max(1, getHeight()));
        }
        return Math.max(mindestens, super.getPreferredSize().height);
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 240;
        return new Dimension(w, hoeheBei(w));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(isEnabled() ? Look.flaeche() : Look.alpha(Look.flaeche(), 120));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g2.setStroke(new BasicStroke(hasFocus() ? 1.5f : 1f));
            g2.setColor(hasFocus() ? Look.alpha(Look.primaer(), 210) : Look.haarlinie());
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            if (getText().isEmpty() && !platzhalter.isEmpty()) {
                g2.setFont(getFont());
                g2.setColor(Look.alpha(Look.leise(), 170));
                g2.drawString(platzhalter, 9, 5 + g2.getFontMetrics().getAscent());
            }
        } finally {
            g2.dispose();
        }
        super.paintComponent(g);
    }
}
