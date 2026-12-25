package com.dan.mediadbstudio.oberflaeche;

import com.dan.ftable.FTable;
import java.awt.event.MouseEvent;
import java.util.HashSet;
import java.util.Set;
import javax.swing.table.TableColumn;

/** Misst, wie breit eine Tabellenspalte sein muss, damit nichts darin gekürzt wird. */
public final class Spaltenbreite {

    /** Breiter hält {@link #festhalten} keine Spalte fest; ein sehr langer Name soll die übrigen nicht verdrängen. */
    private static final int HOECHSTENS = 280;

    private Spaltenbreite() {
    }

    /** Was eine Spalte braucht, damit weder ihr Kopf noch einer ihrer Werte gekürzt wird. */
    public static int bedarf(FTable t, int spalte) {
        int b = t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t,
                t.getColumnModel().getColumn(spalte).getHeaderValue(), false, false, -1, spalte).getPreferredSize().width;
        // in langen Listen wiederholen sich die Werte; jeder wird nur einmal gemessen
        Set<Object> gemessen = new HashSet<>();
        for (int z = 0; z < t.getRowCount(); z++) {
            if (!gemessen.add(t.getValueAt(z, spalte))) {
                continue;
            }
            b = Math.max(b, t.prepareRenderer(t.getCellRenderer(z, spalte), z, spalte).getPreferredSize().width);
        }
        return b + 6;
    }

    /** Gibt den genannten Spalten, was sie brauchen, und lässt sie nicht schmaler werden; die anderen geben nach. */
    public static void festhalten(FTable t, int... spalten) {
        for (int i : spalten) {
            TableColumn c = t.getColumnModel().getColumn(i);
            int b = Math.min(HOECHSTENS, bedarf(t, i));
            c.setPreferredWidth(b);
            c.setMinWidth(b);
        }
    }

    /** Eine Tabelle, die eine gekürzte Zelle ganz als Sprechblase zeigt, sonst den gewohnten Hinweis der Tabelle. */
    public static FTable lesbar() {
        return new FTable() {
            private static final long serialVersionUID = 1L;

            @Override
            public String getToolTipText(MouseEvent e) {
                String g = gekuerzt(this, rowAtPoint(e.getPoint()), columnAtPoint(e.getPoint()));
                return g != null ? g : super.getToolTipText(e);
            }
        };
    }

    /** Der ganze Text einer Zelle, wenn die Spalte ihn kürzt, sonst {@code null}. */
    public static String gekuerzt(FTable t, int zeile, int spalte) {
        if (zeile < 0 || spalte < 0 || t.getValueAt(zeile, spalte) == null) {
            return null;
        }
        int b = t.prepareRenderer(t.getCellRenderer(zeile, spalte), zeile, spalte).getPreferredSize().width;
        return b > t.getColumnModel().getColumn(spalte).getWidth() ? t.getValueAt(zeile, spalte).toString() : null;
    }

    /** Wünscht für eine Spalte, was sie braucht, höchstens aber so viel; wird es eng, gibt sie nach. */
    public static void wuenschen(FTable t, int spalte, int hoechstens) {
        t.getColumnModel().getColumn(spalte).setPreferredWidth(Math.min(hoechstens, bedarf(t, spalte)));
    }
}
