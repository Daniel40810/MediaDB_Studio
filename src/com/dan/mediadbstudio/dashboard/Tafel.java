package com.dan.mediadbstudio.dashboard;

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
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;

/**
 * Eine Tabelle des Dashboards (FTable mit eigenem Zellenmaler): Spalten als Beschreibungen mit Text, Farbpunkt und
 * Vergleich, Auswahl und Doppelklick. Kopie aus ORD_Studio; dort heißt sie ebenso.
 *
 * @param <T> der Zeilentyp
 */
public class Tafel<T> extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Eine Spalte: Titel, Breite, Text, optional Punktfarbe, Textfarbe und Sortierschlüssel. */
    public static final class Spalte<T> {
        final String titel;
        final int breite;
        final Function<T, String> text;
        Function<T, Color> punkt = t -> null;
        Function<T, Color> farbe = t -> null;
        Comparator<T> vergleich;
        boolean rechts;
        boolean mono;

        public Spalte(String titel, int breite, Function<T, String> text) {
            this.titel = titel;
            this.breite = breite;
            this.text = text;
        }

        public Spalte<T> punkt(Function<T, Color> f) {
            punkt = f;
            return this;
        }

        public Spalte<T> farbe(Function<T, Color> f) {
            farbe = f;
            return this;
        }

        public Spalte<T> zahl(Function<T, Long> f) {
            rechts = true;
            vergleich = Comparator.comparing(f, Comparator.nullsFirst(Comparator.naturalOrder()));
            return this;
        }

        /** Sortiert nach einer Zahl, steht aber links wie ein Text – für Zeitpunkte. */
        public Spalte<T> folge(Function<T, Long> f) {
            vergleich = Comparator.comparing(f, Comparator.nullsFirst(Comparator.naturalOrder()));
            return this;
        }

        public Spalte<T> mono() {
            mono = true;
            return this;
        }
    }

    private final List<Spalte<T>> spalten;
    private final Modell modell = new Modell();
    private final Tabelle tabelle = new Tabelle();
    private final TableRowSorter<Modell> sortierer = new TableRowSorter<>(modell);
    private final Maler maler = new Maler();
    private final FScrollPane rollen;
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private Consumer<T> beiWahl = t -> { };
    private Consumer<T> beiDoppelklick = t -> { };
    private boolean still;

    public Tafel(List<Spalte<T>> spalten) {
        super(new BorderLayout());
        this.spalten = List.copyOf(spalten);
        tabelle.setModel(modell);
        tabelle.setRowSorter(sortierer);
        tabelle.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        tabelle.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabelle.setFillsViewportHeight(true);
        tabelle.getTableHeader().setReorderingAllowed(false);
        for (int i = 0; i < this.spalten.size(); i++) {
            Spalte<T> s = this.spalten.get(i);
            TableColumn c = tabelle.getColumnModel().getColumn(i);
            c.setPreferredWidth(s.breite);
            c.setHeaderValue(s.titel);
            Comparator<T> v = s.vergleich != null ? s.vergleich
                    : Comparator.comparing(s.text, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            sortierer.setComparator(i, v);
        }
        sortierer.setSortsOnUpdates(true);
        tabelle.getSelectionModel().addListSelectionListener(e -> {
            if (!still && !e.getValueIsAdjusting()) {
                T t = gewaehlt();
                if (t != null) {
                    beiWahl.accept(t);
                }
            }
        });
        tabelle.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    T t = gewaehlt();
                    if (t != null) {
                        beiDoppelklick.accept(t);
                    }
                }
            }
        });
        rollen = new FScrollPane(tabelle);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        add(rollen, BorderLayout.CENTER);
        faerben();
    }

    // ------------------------------------------------------------------ Daten

    /** Setzt alle Zeilen; die Auswahl bleibt, wenn es die Zeile noch gibt. */
    public void setzen(List<T> zeilen) {
        T vorher = gewaehlt();
        still = true;
        try {
            modell.setzen(zeilen);
            if (vorher != null) {
                int i = modell.zeilen.indexOf(vorher);
                waehleModell(i);
            }
        } finally {
            still = false;
        }
    }

    public List<T> zeilen() {
        return Collections.unmodifiableList(modell.zeilen);
    }

    /** Die Zeilen in der Reihenfolge der Anzeige (sortiert). */
    public List<T> angezeigt() {
        List<T> l = new ArrayList<>();
        for (int v = 0; v < tabelle.getRowCount(); v++) {
            l.add(modell.zeile(tabelle.convertRowIndexToModel(v)));
        }
        return l;
    }

    public void beiWahl(Consumer<T> c) {
        beiWahl = c == null ? t -> { } : c;
    }

    public void beiDoppelklick(Consumer<T> c) {
        beiDoppelklick = c == null ? t -> { } : c;
    }

    public T gewaehlt() {
        int v = tabelle.getSelectedRow();
        return v < 0 ? null : modell.zeile(tabelle.convertRowIndexToModel(v));
    }

    /** Wählt die erste angezeigte Zeile, die {@code p} erfüllt (ohne Meldung); {@code false}, wenn keine. */
    public boolean waehle(Predicate<T> p) {
        for (int v = 0; v < tabelle.getRowCount(); v++) {
            if (p.test(modell.zeile(tabelle.convertRowIndexToModel(v)))) {
                still = true;
                try {
                    tabelle.setRowSelectionInterval(v, v);
                    Rectangle z = tabelle.getCellRect(v, 0, true);
                    z.x = tabelle.getVisibleRect().x;
                    tabelle.scrollRectToVisible(z);
                } finally {
                    still = false;
                }
                return true;
            }
        }
        return false;
    }

    /** Wählt wie ein Klick (mit Meldung an {@link #beiWahl}). */
    public boolean klicke(Predicate<T> p) {
        if (!waehle(p)) {
            return false;
        }
        beiWahl.accept(gewaehlt());
        return true;
    }

    /** Wählt und öffnet wie ein Doppelklick (mit Meldung an {@link #beiDoppelklick}; für Prüfklassen). */
    public boolean doppelklicke(Predicate<T> p) {
        if (!waehle(p)) {
            return false;
        }
        beiDoppelklick.accept(gewaehlt());
        return true;
    }

    private void waehleModell(int i) {
        int v = i < 0 ? -1 : tabelle.convertRowIndexToView(i);
        if (v < 0) {
            tabelle.clearSelection();
        } else {
            tabelle.setRowSelectionInterval(v, v);
        }
    }

    public FTable tabelle() {
        return tabelle;
    }

    /** Der Text einer Zelle (für Prüfklassen). */
    public String text(T zeile, int spalte) {
        return spalten.get(spalte).text.apply(zeile);
    }

    // ------------------------------------------------------------------ Aussehen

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
        tabelle.setRowHeight(24);
        tabelle.setShowGrid(false);
        tabelle.setIntercellSpacing(new Dimension(0, 0));
        tabelle.getTableHeader().setBackground(Look.flaeche());
        rollen.getViewport().setBackground(bg);
        repaint();
    }

    // ------------------------------------------------------------------ Modell und Zellen

    private final class Modell extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final List<T> zeilen = new ArrayList<>();

        void setzen(List<T> neu) {
            zeilen.clear();
            zeilen.addAll(neu);
            fireTableDataChanged();
        }

        T zeile(int i) {
            return zeilen.get(i);
        }

        @Override
        public int getRowCount() {
            return zeilen.size();
        }

        @Override
        public int getColumnCount() {
            return spalten.size();
        }

        @Override
        public String getColumnName(int c) {
            return spalten.get(c).titel;
        }

        @Override
        public Object getValueAt(int r, int c) {
            return zeilen.get(r);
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
        private Color vorne;
        private Color hinten;
        private Color punkt;
        private boolean rechts;
        private boolean mono;

        @Override
        @SuppressWarnings("unchecked")
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                int row, int column) {
            T z = (T) value;
            Spalte<T> s = spalten.get(t.convertColumnIndexToModel(column));
            Color grund = row % 2 == 0 ? Look.grund() : FColors.blend(Look.grund(), Look.flaeche(), 0.6f);
            hinten = selected ? FColors.blend(grund, Look.primaer(), 0.32f) : grund;
            String tx = s.text.apply(z);
            text = tx == null ? "–" : tx;
            Color f = s.farbe.apply(z);
            vorne = tx == null ? Look.leise() : f != null ? f : Look.text();
            punkt = s.punkt.apply(z);
            rechts = s.rechts;
            mono = s.mono;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(hinten);
                g2.fillRect(0, 0, getWidth(), getHeight());
                Font f = mono ? Look.mono(11.5f) : Look.schrift(FFontRole.BODY).deriveFont(12.5f);
                g2.setFont(f);
                FontMetrics fm = g2.getFontMetrics();
                int x = 8;
                if (punkt != null) {
                    g2.setColor(punkt);
                    g2.fillOval(x, getHeight() / 2 - 4, 8, 8);
                    x += 14;
                }
                int frei = getWidth() - x - 8;
                String s = text;
                if (fm.stringWidth(s) > frei && frei > 0) {
                    int n = s.length();
                    while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > frei) {
                        n--;
                    }
                    s = s.substring(0, n) + "…";
                }
                int tx = rechts ? getWidth() - 8 - fm.stringWidth(s) : x;
                g2.setColor(vorne);
                g2.drawString(s, tx, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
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
}
