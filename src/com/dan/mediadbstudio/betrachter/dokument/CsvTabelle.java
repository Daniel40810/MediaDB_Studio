package com.dan.mediadbstudio.betrachter.dokument;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftable.FTable;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;

/**
 * Eine CSV-Datei als Tabelle (Entscheidungen C1-7 A und C1b-7 A): sortierbar nach der Art der
 * Spalte (Zahlen nach Wert, Datum nach Zeit, Text nach Alphabet, Leeres zuletzt), Zahlen
 * rechtsbündig, darunter eine Fußzeile mit Summe und Mittel jeder Zahlenspalte. Die Suche
 * markiert Zellen.
 */
public class CsvTabelle extends JPanel implements Durchsuchbar {

    private static final long serialVersionUID = 1L;
    private static final Locale DE = Locale.GERMANY;

    private final CsvDaten csv;
    private final boolean kopf;
    private final CsvDaten.Spaltenart[] arten;
    private final Modell modell = new Modell();
    private final Tabelle tabelle = new Tabelle();
    private final TableRowSorter<Modell> sortierer;
    private final Maler maler = new Maler();
    private final Fusszeile fuss = new Fusszeile();
    private final JViewport fussRahmen = new JViewport();
    private final FScrollPane rollen;
    private final List<int[]> treffer = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int vorn = -1;
    private Suchmuster gesucht = Suchmuster.text("");

    public CsvTabelle(CsvDaten csv, boolean kopf) {
        super(new BorderLayout());
        this.csv = csv;
        this.kopf = kopf && csv.zeilen().size() > 1;
        this.arten = new CsvDaten.Spaltenart[csv.spalten()];
        for (int s = 0; s < arten.length; s++) {
            arten[s] = csv.art(s, this.kopf);
        }
        sortierer = new TableRowSorter<>(modell);
        tabelle.setModel(modell);
        tabelle.setRowSorter(sortierer);
        tabelle.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tabelle.setCellSelectionEnabled(true);
        tabelle.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabelle.setFillsViewportHeight(true);
        tabelle.getTableHeader().setReorderingAllowed(false);
        FontMetrics fm = Look.masse(this, Look.schrift(FFontRole.BODY).deriveFont(12.5f));
        FontMetrics unten = Look.masse(this, Look.mono(11.5f));
        for (int s = 0; s < arten.length; s++) {
            TableColumn c = tabelle.getColumnModel().getColumn(s);
            c.setHeaderValue(csv.name(s, this.kopf));
            int w = fm.stringWidth(csv.name(s, this.kopf)) + 34;
            for (int z = this.kopf ? 1 : 0; z < Math.min(csv.zeilen().size(), 200); z++) {
                w = Math.max(w, fm.stringWidth(csv.feld(z, s)) + 20);
            }
            // auch die Fußzeile mit Summe und Mittel soll hineinpassen
            w = Math.max(w, unten.stringWidth(fusstext(s)) + 20);
            c.setPreferredWidth(Math.min(360, Math.max(70, w)));
            sortierer.setComparator(s, vergleicher(arten[s]));
        }
        tabelle.getColumnModel().addColumnModelListener(new javax.swing.event.TableColumnModelListener() {
            @Override
            public void columnAdded(javax.swing.event.TableColumnModelEvent e) {
                fuss.revalidate();
            }

            @Override
            public void columnRemoved(javax.swing.event.TableColumnModelEvent e) {
                fuss.revalidate();
            }

            @Override
            public void columnMoved(javax.swing.event.TableColumnModelEvent e) {
                fuss.repaint();
            }

            @Override
            public void columnMarginChanged(javax.swing.event.ChangeEvent e) {
                fuss.revalidate();
                fuss.repaint();
            }

            @Override
            public void columnSelectionChanged(javax.swing.event.ListSelectionEvent e) {
            }
        });
        rollen = new FScrollPane(tabelle);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.getViewport().addChangeListener(e -> {
            Point p = rollen.getViewport().getViewPosition();
            fussRahmen.setViewPosition(new Point(p.x, 0));
        });
        fussRahmen.setView(fuss);
        add(rollen, BorderLayout.CENTER);
        add(fussRahmen, BorderLayout.SOUTH);
        faerben();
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
        Color bg = Look.grund();
        setBackground(bg);
        tabelle.setBackground(bg);
        tabelle.setBodyColor(bg);
        tabelle.setTextColor(Look.text());
        tabelle.setTextSecondaryColor(Look.leise());
        tabelle.setGridColor(Look.haarlinie());
        tabelle.setAccentColor(Look.primaer());
        tabelle.setSelectionColor(Look.alpha(Look.primaer(), 90));
        tabelle.setHeaderTopColor(Look.flaeche());
        tabelle.setHeaderBottomColor(FColors.blend(Look.flaeche(), Look.grund(), 0.5f));
        tabelle.setRowHeight(25);
        tabelle.setShowGrid(false);
        tabelle.setIntercellSpacing(new Dimension(0, 0));
        tabelle.getTableHeader().setBackground(Look.flaeche());
        rollen.getViewport().setBackground(bg);
        rollen.setBodyColor(bg);
        // die Spalten füllen die Breite nicht immer; daneben steht der Kopf im Rahmen, nicht im Weiß von Swing
        if (rollen.getColumnHeader() != null) {
            rollen.getColumnHeader().setOpaque(true);
            rollen.getColumnHeader().setBackground(Look.flaeche());
        }
        fussRahmen.setBackground(Look.flaeche());
        repaint();
    }

    private Comparator<String> vergleicher(CsvDaten.Spaltenart a) {
        Comparator<String> leerZuletzt = (x, y) -> Boolean.compare(x.isBlank(), y.isBlank());
        return switch (a) {
            case GANZZAHL, DEZIMAL -> leerZuletzt.thenComparing((x, y) -> {
                BigDecimal bx = csv.zahl(x);
                BigDecimal by = csv.zahl(y);
                if (bx == null || by == null) {
                    return Boolean.compare(bx == null, by == null);
                }
                return bx.compareTo(by);
            });
            case DATUM -> leerZuletzt.thenComparing((x, y) -> {
                LocalDateTime dx = CsvDaten.datum(x);
                LocalDateTime dy = CsvDaten.datum(y);
                if (dx == null || dy == null) {
                    return Boolean.compare(dx == null, dy == null);
                }
                return dx.compareTo(dy);
            });
            default -> leerZuletzt.thenComparing(java.text.Collator.getInstance(DE)::compare);
        };
    }

    // ------------------------------------------------------------------ Zugriff

    public FTable tabelle() {
        return tabelle;
    }

    public boolean kopf() {
        return kopf;
    }

    public CsvDaten.Spaltenart art(int spalte) {
        return arten[spalte];
    }

    /** Datenzeilen (ohne Kopfzeile). */
    public int zeilen() {
        return modell.getRowCount();
    }

    /** Die Werte einer Spalte in der Reihenfolge der Anzeige. */
    public List<String> spalteAngezeigt(int spalte) {
        List<String> l = new ArrayList<>();
        for (int v = 0; v < tabelle.getRowCount(); v++) {
            l.add((String) modell.getValueAt(tabelle.convertRowIndexToModel(v), spalte));
        }
        return l;
    }

    /** Sortiert nach einer Spalte (wie ein Klick auf die Kopfzeile). */
    public void sortieren(int spalte, boolean aufsteigend) {
        sortierer.setSortKeys(List.of(new javax.swing.RowSorter.SortKey(spalte, aufsteigend
                ? javax.swing.SortOrder.ASCENDING : javax.swing.SortOrder.DESCENDING)));
    }

    /** Summe einer Zahlenspalte oder {@code null}. */
    public BigDecimal summe(int spalte) {
        if (!arten[spalte].zahl()) {
            return null;
        }
        BigDecimal s = BigDecimal.ZERO;
        for (int z = 0; z < modell.getRowCount(); z++) {
            BigDecimal b = csv.zahl((String) modell.getValueAt(z, spalte));
            if (b != null) {
                s = s.add(b);
            }
        }
        return s;
    }

    /** Mittel einer Zahlenspalte (über die nicht leeren Felder) oder {@code null}. */
    public BigDecimal mittel(int spalte) {
        if (!arten[spalte].zahl()) {
            return null;
        }
        BigDecimal s = BigDecimal.ZERO;
        int n = 0;
        for (int z = 0; z < modell.getRowCount(); z++) {
            BigDecimal b = csv.zahl((String) modell.getValueAt(z, spalte));
            if (b != null) {
                s = s.add(b);
                n++;
            }
        }
        return n == 0 ? null : s.divide(BigDecimal.valueOf(n), 6, RoundingMode.HALF_UP);
    }

    /** Der Text der Fußzeile einer Spalte, z. B. {@code Σ 1.204 · Ø 50,17}. */
    public String fusstext(int spalte) {
        BigDecimal s = summe(spalte);
        if (s == null) {
            int n = 0;
            for (int z = 0; z < modell.getRowCount(); z++) {
                if (!((String) modell.getValueAt(z, spalte)).isBlank()) {
                    n++;
                }
            }
            return arten[spalte] == CsvDaten.Spaltenart.LEER ? "" : n + " Werte";
        }
        BigDecimal m = mittel(spalte);
        return "Σ " + zahl(s) + (m == null ? "" : " · Ø " + zahl(m));
    }

    private static String zahl(BigDecimal b) {
        DecimalFormat f = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(DE));
        return f.format(b);
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(Suchmuster muster) {
        Rollen.lasse(tabelle);
        treffer.clear();
        gesucht = muster;
        if (!muster.leer()) {
            for (int z = 0; z < modell.getRowCount(); z++) {
                for (int s = 0; s < modell.getColumnCount(); s++) {
                    if (muster.trifft((String) modell.getValueAt(z, s))) {
                        treffer.add(new int[] {z, s});
                    }
                }
            }
        }
        vorn = treffer.isEmpty() ? -1 : 0;
        tabelle.repaint();
        return treffer.size();
    }

    @Override
    public void zeigeTreffer(int i) {
        if (treffer.isEmpty()) {
            return;
        }
        vorn = ((i % treffer.size()) + treffer.size()) % treffer.size();
        int[] t = treffer.get(vorn);
        int v = tabelle.convertRowIndexToView(t[0]);
        if (v >= 0) {
            tabelle.changeSelection(v, t[1], false, false);
            Rollen.halte(tabelle, () -> {
                int z = tabelle.convertRowIndexToView(t[0]);
                if (z >= 0) {
                    Rollen.zeige(tabelle, tabelle.getCellRect(z, t[1], true));
                }
            });
        }
        tabelle.repaint();
    }

    /** Der Text der Tabelle in der Folge der Datei: je Zeile die Zellen, mit Tabulator getrennt. */
    @Override
    public List<Stelle> stellen() {
        StringBuilder b = new StringBuilder();
        for (int s = 0; kopf && s < modell.getColumnCount(); s++) {
            b.append(csv.name(s, true)).append('\t');
        }
        b.append('\n');
        List<int[]> l = new ArrayList<>();
        int i = 0;
        for (int z = 0; z < modell.getRowCount(); z++) {
            for (int s = 0; s < modell.getColumnCount(); s++) {
                String w = (String) modell.getValueAt(z, s);
                if (i < treffer.size() && treffer.get(i)[0] == z && treffer.get(i)[1] == s) {
                    for (int[] f : gesucht.finden(w)) {
                        l.add(new int[] {i, b.length() + f[0], b.length() + f[1]});
                    }
                    i++;
                }
                b.append(w == null ? "" : w).append('\t');
            }
            b.append('\n');
        }
        String t = b.toString();
        return l.stream().map(f -> Durchsuchbar.stelle(f[0], t, f[1], f[2])).toList();
    }

    /** Zeile (ab 0, ohne Kopfzeile, in der Folge der Datei) und Spalte eines Treffers. */
    public int[] treffer(int i) {
        return treffer.get(i).clone();
    }

    private boolean istTreffer(int zeile, int spalte) {
        for (int[] t : treffer) {
            if (t[0] == zeile && t[1] == spalte) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ Teile

    private final class Modell extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return Math.max(0, csv.zeilen().size() - (kopf ? 1 : 0));
        }

        @Override
        public int getColumnCount() {
            return csv.spalten();
        }

        @Override
        public String getColumnName(int s) {
            return csv.name(s, kopf);
        }

        @Override
        public Object getValueAt(int z, int s) {
            return csv.feld(z + (kopf ? 1 : 0), s);
        }
    }

    private final class Tabelle extends FTable {
        private static final long serialVersionUID = 1L;

        @Override
        public TableCellRenderer getCellRenderer(int row, int column) {
            return maler;
        }
    }

    private final class Maler extends JComponent implements TableCellRenderer {
        private static final long serialVersionUID = 1L;
        private String text = "";
        private Color hinten;
        private Color vorne;
        private boolean rechts;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                int row, int column) {
            int m = t.convertColumnIndexToModel(column);
            int z = t.convertRowIndexToModel(row);
            text = value == null ? "" : value.toString();
            Color grund = row % 2 == 0 ? Look.grund() : FColors.blend(Look.grund(), Look.flaeche(), 0.6f);
            boolean tr = !treffer.isEmpty() && istTreffer(z, m);
            boolean akt = tr && vorn >= 0 && treffer.get(vorn)[0] == z && treffer.get(vorn)[1] == m;
            hinten = akt ? FColors.blend(grund, Look.akzent(), 0.55f) : tr ? FColors.blend(grund, Look.primaer(), 0.30f)
                    : selected ? FColors.blend(grund, Look.primaer(), 0.22f) : grund;
            vorne = Look.text();
            rechts = arten[m].zahl();
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(hinten);
                g2.fillRect(0, 0, getWidth(), getHeight());
                Font f = rechts ? Look.mono(12f) : Look.schrift(FFontRole.BODY).deriveFont(12.5f);
                g2.setFont(f);
                FontMetrics fm = g2.getFontMetrics();
                int frei = getWidth() - 16;
                String s = text;
                if (fm.stringWidth(s) > frei && frei > 0) {
                    int n = s.length();
                    while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > frei) {
                        n--;
                    }
                    s = s.substring(0, n) + "…";
                }
                int x = rechts ? getWidth() - 8 - fm.stringWidth(s) : 8;
                g2.setColor(vorne);
                g2.drawString(s, x, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public void revalidate() {
        }

        @Override
        public void repaint(long tm, int x, int y, int w, int h) {
        }

        @Override
        public void repaint() {
        }

        @Override
        public boolean isOpaque() {
            return true;
        }
    }

    /** Summe und Mittel unter den Zahlenspalten, mit der Tabelle waagrecht gerollt. */
    private final class Fusszeile extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(tabelle.getColumnModel().getTotalColumnWidth(), 28);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.flaeche());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setColor(Look.haarlinie());
                g2.fillRect(0, 0, getWidth(), 1);
                g2.setFont(Look.mono(11.5f));
                FontMetrics fm = g2.getFontMetrics();
                int x = 0;
                for (int v = 0; v < tabelle.getColumnCount(); v++) {
                    int w = tabelle.getColumnModel().getColumn(v).getWidth();
                    int m = tabelle.convertColumnIndexToModel(v);
                    String s = fusstext(m);
                    if (fm.stringWidth(s) > w - 12) {
                        BigDecimal summe = summe(m);
                        s = summe == null ? s : "Σ " + zahl(summe);
                    }
                    g2.setColor(arten[m].zahl() ? Look.primaer() : Look.leise());
                    int tx = arten[m].zahl() ? x + w - 8 - fm.stringWidth(s) : x + 8;
                    g2.drawString(s, tx, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                    x += w;
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
