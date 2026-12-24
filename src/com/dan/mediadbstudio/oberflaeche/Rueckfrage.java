package com.dan.mediadbstudio.oberflaeche;

import com.dan.foptionpane.FOptionPane;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextArea;

/**
 * Rückfragen im Dialog der FStyle, mit dem ganzen Text. Gibt man {@link FOptionPane} nur einen Text, ist der Dialog immer
 * 420 × 210 groß und schneidet ab, was nicht hineinpasst; gibt man ihm eine Komponente, richtet er sich nach ihr. Hier
 * bricht der Text um, und erst was höher wäre als der halbe Bildschirm, rollt.
 */
public final class Rueckfrage {

    /** Schmaler wird der Text nicht: so breit ist er im kleinsten Dialog. */
    private static final int SCHMAL = 340;
    private static final int BREIT = 520;
    /** Der Abstand zwischen Sinnbild und Text; den rechnet FOptionPane nicht mit. */
    private static final int SINNBILDLUECKE = 12;

    private Rueckfrage() {
    }

    /** Fragt mit „Ja“ und „Nein“. */
    public static boolean ja(Component besitzer, String text, String titel) {
        return FOptionPane.showConfirmDialog(besitzer, feld(text), titel, FOptionPane.YES_NO_OPTION)
                == FOptionPane.YES_OPTION;
    }

    /** Der Text als Komponente für {@link FOptionPane}: umgebrochen, so hoch, wie er wird, und in der Mitte. */
    public static JComponent feld(String text) {
        JTextArea t = new JTextArea(text);
        t.setEditable(false);
        t.setFocusable(false);
        t.setOpaque(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setBorder(BorderFactory.createEmptyBorder());
        t.setMargin(new Insets(0, 0, 0, 0));
        t.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
        t.setForeground(Look.text());

        FontMetrics fm = t.getFontMetrics(t.getFont());
        int breite = SCHMAL;
        for (String zeile : text.split("\n", -1)) {
            breite = Math.max(breite, Math.min(BREIT, fm.stringWidth(zeile) + 4));
        }
        t.setSize(breite, Short.MAX_VALUE);
        int hoehe = t.getPreferredSize().height;
        int hoechstens = GraphicsEnvironment.isHeadless() ? 400
                : GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().height / 2;

        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        if (hoehe <= hoechstens) {
            GridBagConstraints c = new GridBagConstraints();
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            p.add(t, c);
        } else {
            hoehe = hoechstens;
            breite += 24;
            FScrollPane r = new FScrollPane(t);
            r.setBorder(BorderFactory.createEmptyBorder());
            r.setBodyColor(Look.flaeche());
            r.getVerticalScrollBar().setUnitIncrement(18);
            t.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
            t.setCaretPosition(0);
            p.setLayout(new BorderLayout());
            p.add(r, BorderLayout.CENTER);
        }
        p.setPreferredSize(new Dimension(breite + SINNBILDLUECKE, hoehe));
        return p;
    }
}
