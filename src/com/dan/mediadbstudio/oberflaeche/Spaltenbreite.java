package com.dan.mediadbstudio.oberflaeche;

import com.dan.ftable.FTable;
import javax.swing.table.TableColumn;

/** Misst, wie breit eine Tabellenspalte sein muss, damit nichts darin gekürzt wird. */
public final class Spaltenbreite {

    private Spaltenbreite() {
    }

    /** Was eine Spalte braucht, damit weder ihr Kopf noch einer ihrer Werte gekürzt wird. */
    public static int bedarf(FTable t, int spalte) {
        int b = t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t,
                t.getColumnModel().getColumn(spalte).getHeaderValue(), false, false, -1, spalte).getPreferredSize().width;
        for (int z = 0; z < t.getRowCount(); z++) {
            b = Math.max(b, t.prepareRenderer(t.getCellRenderer(z, spalte), z, spalte).getPreferredSize().width);
        }
        return b + 6;
    }

    /** Gibt den genannten Spalten, was sie brauchen, und lässt sie nicht schmaler werden; die anderen geben nach. */
    public static void festhalten(FTable t, int... spalten) {
        for (int i : spalten) {
            TableColumn c = t.getColumnModel().getColumn(i);
            int b = bedarf(t, i);
            c.setPreferredWidth(b);
            c.setMinWidth(b);
        }
    }
}
