package com.dan.mediadbstudio.oberflaeche;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;

/**
 * Prüft, ob in einem Modul bei einer Fenstergröße alles frei steht: kein Schalter abgeschnitten, keiner über einem
 * anderen oder über einer der genannten Flächen. Verglichen wird, was tatsächlich zu sehen ist; was eine Rollfläche
 * oben oder unten verdeckt, zählt nicht. Entstanden nach E3: Die Prüfbilder waren 1600 × 900 groß, am Bildschirm
 * (1426 × 640) lagen Schalter über den Feldern.
 */
public final class Auslegung {

    private Auslegung() {
    }

    /** Nennt die Spalten unter den genannten, deren Kopf oder Werte bei dieser Fenstergröße gekürzt sind. */
    public static List<String> gekuerzt(JFrame fenster, int breite, int hoehe, com.dan.ftable.FTable t, int... spalten)
            throws Exception {
        SwingUtilities.invokeAndWait(() -> fenster.setSize(breite, hoehe));
        for (int i = 0; i < 6; i++) {
            Thread.sleep(80);
            SwingUtilities.invokeAndWait(() -> {
            });
        }
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (int s : spalten) {
                int braucht = t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t, t.getColumnName(s),
                        false, false, -1, s).getPreferredSize().width;
                for (int z = 0; z < t.getRowCount(); z++) {
                    braucht = Math.max(braucht, t.prepareRenderer(t.getCellRenderer(z, s), z, s).getPreferredSize().width);
                }
                int hat = t.getColumnModel().getColumn(s).getWidth();
                if (hat < braucht) {
                    l.add(t.getColumnName(s) + " " + hat + " statt " + braucht);
                }
            }
        });
        return l;
    }

    /** Stellt das Fenster auf die Größe, wartet das Auslegen ab und nennt, was nicht frei steht. */
    public static List<String> pruefe(JFrame fenster, int breite, int hoehe, JComponent wurzel, JComponent... flaechen)
            throws Exception {
        SwingUtilities.invokeAndWait(() -> fenster.setSize(breite, hoehe));
        for (int i = 0; i < 6; i++) {
            Thread.sleep(80);
            SwingUtilities.invokeAndWait(() -> {
            });
        }
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            List<AbstractButton> knoepfe = new ArrayList<>();
            sammle(wurzel, knoepfe);
            List<Rectangle> wo = new ArrayList<>();
            for (AbstractButton k : knoepfe) {
                Rectangle zusehen = k.getVisibleRect();
                boolean rollt = SwingUtilities.getAncestorOfClass(JViewport.class, k) != null;
                boolean weggerollt = rollt && zusehen.isEmpty();
                if (!weggerollt && (zusehen.width < k.getWidth() || (!rollt && zusehen.height < k.getHeight()))) {
                    l.add("abgeschnitten: " + k.getText());
                }
                Rectangle r = SwingUtilities.convertRectangle(k, zusehen, wurzel);
                wo.add(r);
                for (JComponent f : flaechen) {
                    Rectangle fr = SwingUtilities.convertRectangle(f, f.getVisibleRect(), wurzel);
                    if (f.isShowing() && !SwingUtilities.isDescendingFrom(k, f) && !r.isEmpty() && !fr.isEmpty()
                            && r.intersects(fr)) {
                        l.add(k.getText() + " über " + f.getClass().getSimpleName());
                    }
                }
            }
            for (int i = 0; i < knoepfe.size(); i++) {
                for (int j = i + 1; j < knoepfe.size(); j++) {
                    if (!wo.get(i).isEmpty() && !wo.get(j).isEmpty() && wo.get(i).intersects(wo.get(j))) {
                        l.add(knoepfe.get(i).getText() + " über " + knoepfe.get(j).getText());
                    }
                }
            }
            // auch Pillen und Leisten dürfen nicht über den Rand ihres Platzes ragen
            for (JComponent f : flaechen) {
                boolean rollt = SwingUtilities.getAncestorOfClass(JViewport.class, f) != null;
                if (f.isShowing() && !rollt && f.getVisibleRect().width < f.getWidth()) {
                    l.add("abgeschnitten: " + f.getClass().getSimpleName());
                }
            }
        });
        return l;
    }

    private static void sammle(Container c, List<AbstractButton> l) {
        for (Component k : c.getComponents()) {
            if (k instanceof AbstractButton a && a.isShowing()) {
                l.add(a);
            } else if (k instanceof Container u && k.isVisible()) {
                sammle(u, l);
            }
        }
    }
}
