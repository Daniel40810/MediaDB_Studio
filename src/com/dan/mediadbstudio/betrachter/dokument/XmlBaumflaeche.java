package com.dan.mediadbstudio.betrachter.dokument;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FTheme;
import com.dan.ftree.FTree;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeCellRenderer;
import javax.swing.tree.TreePath;

/**
 * Ein XML-Dokument als Baum (Entscheidung C1-9 A): {@code <name a="b">} und Text je Zeile,
 * Treffer der Suche hervorgehoben. Ist das Dokument nicht wohlgeformt (F19), endet der Baum
 * mit einer roten Zeile für die Fehlerstelle. Ein Doppelklick springt in den Klartext.
 */
public class XmlBaumflaeche extends JPanel implements Durchsuchbar {

    private static final long serialVersionUID = 1L;

    private final XmlDokument xml;
    private final DefaultMutableTreeNode wurzel = new DefaultMutableTreeNode();
    private final DefaultTreeModel modell = new DefaultTreeModel(wurzel);
    private final FTree baum = new FTree(modell);
    private final Map<XmlDokument.Knoten, DefaultMutableTreeNode> knoten = new IdentityHashMap<>();
    private final List<XmlDokument.Knoten> treffer = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int vorn = -1;
    private Suchmuster gesucht = Suchmuster.text("");
    private Consumer<XmlDokument.Knoten> beiSprung = k -> { };

    public XmlBaumflaeche(XmlDokument xml) {
        super(new BorderLayout());
        this.xml = xml;
        if (xml.wurzel() != null) {
            DefaultMutableTreeNode w = bauen(xml.wurzel());
            wurzel.add(w);
        }
        if (!xml.wohlgeformt()) {
            wurzel.add(new DefaultMutableTreeNode("× nicht wohlgeformt – " + xml.fehlerText()));
        }
        baum.setRootVisible(false);
        baum.setShowsRootHandles(true);
        baum.setRowHeight(0);
        baum.setCellRenderer(new Zeile());
        modell.reload();
        // die ersten drei Ebenen offen
        for (int i = 0; i < baum.getRowCount(); i++) {
            TreePath p = baum.getPathForRow(i);
            if (p.getPathCount() <= 3) {
                baum.expandRow(i);
            }
        }
        baum.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    XmlDokument.Knoten k = gewaehlt();
                    if (k != null) {
                        beiSprung.accept(k);
                    }
                }
            }
        });
        FScrollPane r = new FScrollPane(baum);
        r.setBorder(BorderFactory.createEmptyBorder());
        add(r, BorderLayout.CENTER);
        faerben();
    }

    private DefaultMutableTreeNode bauen(XmlDokument.Knoten k) {
        DefaultMutableTreeNode n = new DefaultMutableTreeNode(k);
        knoten.put(k, n);
        for (XmlDokument.Knoten c : k.kinder()) {
            n.add(bauen(c));
        }
        return n;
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
        setBackground(Look.grund());
        baum.setBackgroundColor(Look.grund());
        baum.setBackground(Look.grund());
        baum.setColorScheme(Look.primaer(), Look.akzent());
        repaint();
    }

    /** Doppelklick auf ein Element: Sprung in den Klartext. */
    public void beiSprung(Consumer<XmlDokument.Knoten> c) {
        beiSprung = c;
    }

    public FTree baum() {
        return baum;
    }

    public XmlDokument.Knoten gewaehlt() {
        TreePath p = baum.getSelectionPath();
        Object o = p == null ? null : ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject();
        return o instanceof XmlDokument.Knoten k ? k : null;
    }

    /** Zeilen im Baum, wie gerade aufgeklappt. */
    public int zeilen() {
        return baum.getRowCount();
    }

    /** Hat der Baum eine Fehlerzeile? */
    public boolean mitFehlerzeile() {
        return !xml.wohlgeformt();
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(Suchmuster muster) {
        Rollen.lasse(baum);
        treffer.clear();
        gesucht = muster;
        if (!muster.leer()) {
            for (XmlDokument.Knoten k : xml.alle()) {
                if (muster.trifft(k.suchtext())) {
                    treffer.add(k);
                }
            }
        }
        vorn = treffer.isEmpty() ? -1 : 0;
        baum.repaint();
        return treffer.size();
    }

    @Override
    public void zeigeTreffer(int i) {
        if (treffer.isEmpty()) {
            return;
        }
        vorn = ((i % treffer.size()) + treffer.size()) % treffer.size();
        DefaultMutableTreeNode n = knoten.get(treffer.get(vorn));
        if (n != null) {
            TreePath p = new TreePath(n.getPath());
            baum.expandPath(p.getParentPath());
            baum.setSelectionPath(p);
            Rollen.halte(baum, () -> baum.scrollPathToVisible(p));
        }
        baum.repaint();
    }

    /** Der Text aller Elemente in der Folge des Dokuments: je Attribut und je Text eine Zeile. */
    @Override
    public List<Stelle> stellen() {
        Map<XmlDokument.Knoten, Integer> nr = new IdentityHashMap<>();
        for (int i = 0; i < treffer.size(); i++) {
            nr.put(treffer.get(i), i);
        }
        StringBuilder b = new StringBuilder();
        List<int[]> l = new ArrayList<>();
        for (XmlDokument.Knoten k : xml.alle()) {
            Integer i = nr.get(k);
            List<String> zeilen = new ArrayList<>(k.attribute().values());
            zeilen.add(k.text() == null ? "" : k.text());
            for (String z : zeilen) {
                String t = z.replaceAll("\\s+", " ").trim();
                if (i != null) {
                    gesucht.finden(t).forEach(x -> l.add(new int[] {i, b.length() + x[0], b.length() + x[1]}));
                }
                if (!t.isEmpty()) {
                    b.append(t).append('\n');
                }
            }
        }
        String t = b.toString();
        return l.stream().map(f -> Durchsuchbar.stelle(f[0], t, f[1], f[2])).toList();
    }

    /** Wählt ein Element und zeigt es. */
    public void waehle(XmlDokument.Knoten k) {
        DefaultMutableTreeNode n = knoten.get(k);
        if (n != null) {
            TreePath p = new TreePath(n.getPath());
            baum.expandPath(p.getParentPath());
            baum.setSelectionPath(p);
            baum.scrollPathToVisible(p);
        }
    }

    // ------------------------------------------------------------------ Zeile

    private final class Zeile extends JComponent implements TreeCellRenderer {
        private static final long serialVersionUID = 1L;
        private XmlDokument.Knoten k;
        private String fehler;
        private boolean treffer;
        private boolean aktuell;

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel, boolean expanded,
                boolean leaf, int row, boolean hasFocus) {
            Object u = value instanceof DefaultMutableTreeNode n ? n.getUserObject() : null;
            k = u instanceof XmlDokument.Knoten x ? x : null;
            fehler = u instanceof String s ? s : null;
            treffer = k != null && XmlBaumflaeche.this.treffer.contains(k);
            aktuell = treffer && vorn >= 0 && XmlBaumflaeche.this.treffer.get(vorn) == k;
            return this;
        }

        private String attribute() {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> a : k.attribute().entrySet()) {
                sb.append(' ').append(a.getKey()).append("=\"").append(a.getValue()).append('"');
            }
            return sb.toString();
        }

        private String textKurz() {
            String t = k.text();
            if (t == null) {
                return "";
            }
            t = t.replace('\n', ' ');
            return t.length() > 100 ? t.substring(0, 99) + "…" : t;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = Look.masse(this, Look.mono(12f));
            if (fehler != null) {
                return new Dimension(12 + fm.stringWidth(fehler), 22);
            }
            if (k == null) {
                return new Dimension(40, 22);
            }
            return new Dimension(16 + fm.stringWidth("<" + k.name() + attribute() + ">  " + textKurz()), 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setFont(Look.mono(12f));
                FontMetrics fm = g2.getFontMetrics();
                int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
                if (fehler != null) {
                    g2.setColor(Look.fehler());
                    g2.drawString(fehler, 4, y);
                    return;
                }
                if (k == null) {
                    return;
                }
                if (treffer) {
                    g2.setColor(Look.alpha(aktuell ? Look.akzent() : Look.primaer(), aktuell ? 150 : 70));
                    g2.fillRoundRect(0, 2, getWidth(), getHeight() - 4, 6, 6);
                }
                int x = 4;
                String kopf = "<" + k.name();
                g2.setColor(Look.primaer());
                g2.drawString(kopf, x, y);
                x += fm.stringWidth(kopf);
                String a = attribute();
                Color akz = Look.akzent();
                g2.setColor(akz);
                g2.drawString(a, x, y);
                x += fm.stringWidth(a);
                g2.setColor(Look.primaer());
                g2.drawString(">", x, y);
                x += fm.stringWidth(">  ");
                g2.setColor(Look.text());
                g2.drawString(textKurz(), x, y);
            } finally {
                g2.dispose();
            }
        }
    }
}
