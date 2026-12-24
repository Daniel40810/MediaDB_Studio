package com.dan.mediadbstudio.app;

import com.dan.ficons.FIconComponent;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFrame;

/**
 * Das Hauptfenster startet maximiert (Wunsch vom 20.12.2026).
 *
 * <p>{@code FFrame} ist rahmenlos und maximiert selbst: sein Knopf in der Titelleiste setzt die
 * Grenzen auf die Arbeitsfläche (ohne Taskleiste) und merkt sich die alten für „Wiederherstellen“.
 * {@code setExtendedState(MAXIMIZED_BOTH)} ginge daran vorbei – ohne Rahmen deckte es unter
 * Windows die Taskleiste zu, und der Knopf könnte danach nicht wiederherstellen. Deshalb drückt
 * der Start diesen Knopf; nur wenn es ihn nicht gibt, maximiert {@code setExtendedState} auf die
 * Arbeitsfläche. Sobald {@code FFrame} ein öffentliches {@code setMaximized} hat, fällt das weg.</p>
 *
 * <p>Gedrückt wird über die ActionListener des Knopfs, nicht mit einem nachgebauten
 * {@code MouseEvent}: Unter X11 kann das allererste {@code MouseEvent} auf dem EDT mit dem
 * Toolkit-Faden verklemmen (Klasseninitialisierung gegen die AWT-Sperre) – im Container hing so ein
 * Start. {@code FIconComponent} gibt seine Listener nicht heraus; gelesen wird das Feld
 * {@code actionListeners}. Fehlt es einmal, greift {@code setExtendedState}.</p>
 */
final class Fensterzustand {

    /** Kurzinfo des Knopfs, solange das Fenster nicht maximiert ist. */
    static final String MAXIMIEREN = "Maximieren";
    /** Kurzinfo des Knopfs im maximierten Fenster. */
    static final String WIEDERHERSTELLEN = "Wiederherstellen";

    private Fensterzustand() {
    }

    /** Maximiert das sichtbare Fenster auf die Arbeitsfläche seines Bildschirms. */
    static void maximieren(JFrame f) {
        if (maximiert(f)) {
            return;
        }
        FIconComponent k = knopf(f.getRootPane(), MAXIMIEREN);
        if (k != null && k.isShowing() && druecken(k) && maximiert(f)) {
            return;
        }
        f.setMaximizedBounds(arbeitsflaeche(f));
        f.setExtendedState(f.getExtendedState() | JFrame.MAXIMIZED_BOTH);
    }

    /** Löst den Knopf aus wie ein Klick: alle seine ActionListener, auf dem EDT. */
    private static boolean druecken(FIconComponent k) {
        try {
            Field feld = FIconComponent.class.getDeclaredField("actionListeners");
            feld.setAccessible(true);
            if (!(feld.get(k) instanceof List<?> liste) || liste.isEmpty()) {
                return false;
            }
            ActionEvent e = new ActionEvent(k, ActionEvent.ACTION_PERFORMED, MAXIMIEREN);
            for (Object o : new ArrayList<>(liste)) {
                if (o instanceof ActionListener a) {
                    a.actionPerformed(e);
                }
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException x) {
            return false;
        }
    }

    /** Ist das Fenster maximiert (über den Knopf des FFrame oder den Fensterzustand)? */
    static boolean maximiert(JFrame f) {
        if ((f.getExtendedState() & JFrame.MAXIMIZED_BOTH) == JFrame.MAXIMIZED_BOTH) {
            return true;
        }
        return knopf(f.getRootPane(), WIEDERHERSTELLEN) != null;
    }

    /** Der Bildschirm des Fensters ohne Taskleiste. */
    static Rectangle arbeitsflaeche(JFrame f) {
        GraphicsConfiguration gc = f.getGraphicsConfiguration();
        Rectangle r = gc.getBounds();
        Insets i = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(r.x + i.left, r.y + i.top, r.width - i.left - i.right, r.height - i.top - i.bottom);
    }

    /** Der Knopf der Titelleiste mit dieser Kurzinfo oder {@code null}. */
    private static FIconComponent knopf(Container c, String kurzinfo) {
        if (c == null) {
            return null;
        }
        for (Component k : c.getComponents()) {
            if (k instanceof FIconComponent ic && kurzinfo.equals(ic.getToolTipText())) {
                return ic;
            }
            if (k instanceof Container u) {
                FIconComponent t = knopf(u, kurzinfo);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }
}
