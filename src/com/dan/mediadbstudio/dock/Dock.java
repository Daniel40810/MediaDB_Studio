package com.dan.mediadbstudio.dock;

import com.dan.fsplitpane.FSplitPane;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftabpane.FTabPane;
import com.dan.mediadbstudio.ablage.Einstellungen;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Dock mit vier festen Zonen (links, Mitte, unten, rechts), übernommen aus
 * Oracle_Developer ({@code DockPane}). Jede Zone ist ein {@link FTabPane};
 * Ansichten lassen sich per Reiter-Ziehen oder per {@link #verschieben} zwischen
 * den Zonen verschieben. Leere Randzonen verschwinden, die Mitte bleibt stehen.
 */
public class Dock extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int DRAG_THRESHOLD = 14;

    private final Map<Zone, FTabPane> panes = new EnumMap<Zone, FTabPane>(Zone.class);
    private final Map<String, Ansicht> views = new LinkedHashMap<String, Ansicht>();
    private final Map<String, Zone> zoneOf = new LinkedHashMap<String, Zone>();
    private final List<DockBeobachter> listeners = new CopyOnWriteArrayList<DockBeobachter>();
    private final FTheme.ThemeListener themeListener = new FTheme.ThemeListener() {
        @Override
        public void themeChanged(FTheme theme) {
            applyTheme();
        }
    };
    private final JPanel emptyCenter = new EmptyCenter();

    private FSplitPane leftSplit;
    private FSplitPane bottomSplit;
    private FSplitPane rightSplit;
    private double leftRatio = 0.20;
    private double bottomRatio = 0.74;
    /** Anteil der Mitte neben der rechten Zone; seit B das Detailblatt des Archivs (Schlüssel {@code dock.rechts}). */
    private double rightRatio = 0.66;

    private boolean internalChange;
    private transient Schliesswaechter waechter;
    private boolean rebuildQueued;

    private String dragViewId;
    private Point dragStart;
    private boolean dragging;
    private Zone dropZone;

    public Dock() {
        super(new BorderLayout());
        setOpaque(true);
        for (Zone zone : Zone.values()) {
            panes.put(zone, createTabPane(zone));
        }
        applyTheme();
        rebuildLayout();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themeListener);
        applyTheme();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themeListener);
        super.removeNotify();
    }

    public void addDockBeobachter(DockBeobachter l) {
        listeners.add(l);
    }

    public void removeDockBeobachter(DockBeobachter l) {
        listeners.remove(l);
    }

    // ------------------------------------------------------------------ Ansichten

    /** Fügt eine Ansicht hinzu; existiert die Id schon, wird sie nur nach vorn geholt. */
    public void hinzufuegen(Ansicht view, Zone zone) {
        if (views.containsKey(view.kennung())) {
            zeigen(view.kennung());
            return;
        }
        FTabPane tp = panes.get(zone);
        boolean wasEmpty = tp.getTabCount() == 0;
        views.put(view.kennung(), view);
        zoneOf.put(view.kennung(), zone);
        addTab(tp, view);
        if (wasEmpty) {
            rebuildLayout();
        }
    }

    private void addTab(FTabPane tp, Ansicht view) {
        ImageIcon icon = view.glyphe() == null ? null : new ImageIcon(view.glyphe().toImage(16));
        internalChange = true;
        try {
            tp.addTab(view.titel(), icon, view.inhalt());
            int idx = tp.indexOfComponent(view.inhalt());
            if (idx >= 0) {
                tp.setCloseableAt(idx, view.schliessbar());
                tp.setSelectedIndex(idx);
            }
        } finally {
            internalChange = false;
        }
    }

    /** Schließt eine Ansicht programmatisch. */
    public boolean entfernen(String id) {
        Ansicht view = views.get(id);
        if (view == null) {
            return false;
        }
        Zone zone = zoneOf.get(id);
        FTabPane tp = panes.get(zone);
        int idx = tp.indexOfComponent(view.inhalt());
        internalChange = true;
        try {
            if (idx >= 0) {
                tp.removeTabAt(idx);
            }
        } finally {
            internalChange = false;
        }
        forget(view, zone);
        return true;
    }

    /** Holt eine Ansicht in ihrer Zone nach vorn. */
    public boolean zeigen(String id) {
        Ansicht view = views.get(id);
        if (view == null) {
            return false;
        }
        FTabPane tp = panes.get(zoneOf.get(id));
        int idx = tp.indexOfComponent(view.inhalt());
        if (idx >= 0) {
            tp.setSelectedIndex(idx);
        }
        return true;
    }

    /** Verschiebt eine Ansicht in eine andere Zone. */
    public boolean verschieben(String id, Zone target) {
        Ansicht view = views.get(id);
        Zone from = zoneOf.get(id);
        if (view == null || target == null || from == target) {
            return false;
        }
        FTabPane src = panes.get(from);
        int idx = src.indexOfComponent(view.inhalt());
        internalChange = true;
        try {
            if (idx >= 0) {
                src.removeTabAt(idx);
            }
        } finally {
            internalChange = false;
        }
        zoneOf.put(id, target);
        addTab(panes.get(target), view);
        rebuildLayout();
        for (DockBeobachter l : listeners) {
            l.verschoben(view, from, target);
        }
        return true;
    }

    /** Ändert den Tab-Titel einer Ansicht (z. B. Dateiname, Änderungsmarke). */
    public void setzeTitel(String id, String title) {
        Ansicht view = views.get(id);
        if (view == null) {
            return;
        }
        FTabPane tp = panes.get(zoneOf.get(id));
        int idx = tp.indexOfComponent(view.inhalt());
        if (idx >= 0 && !title.equals(tp.getTitleAt(idx))) {
            tp.setTitleAt(idx, title);
        }
    }

    public String titel(String id) {
        Ansicht view = views.get(id);
        if (view == null) {
            return null;
        }
        FTabPane tp = panes.get(zoneOf.get(id));
        int idx = tp.indexOfComponent(view.inhalt());
        return idx < 0 ? null : tp.getTitleAt(idx);
    }

    /** Der gesetzte Wächter oder {@code null}; wer einen eigenen setzt, kann den bisherigen weiterfragen. */
    public Schliesswaechter schliesswaechter() {
        return waechter;
    }

    public void setzeSchliesswaechter(Schliesswaechter guard) {
        this.waechter = guard;
    }

    /** Wird gefragt, bevor der Anwender einen Tab schließt. */
    public interface Schliesswaechter {
        boolean darfSchliessen(Ansicht view);
    }

    public boolean istOffen(String id) {
        return views.containsKey(id);
    }

    public Ansicht ansicht(String id) {
        return views.get(id);
    }

    public Zone zoneVon(String id) {
        return zoneOf.get(id);
    }

    public List<Ansicht> ansichten(Zone zone) {
        List<Ansicht> out = new ArrayList<Ansicht>();
        for (Ansicht v : views.values()) {
            if (zoneOf.get(v.kennung()) == zone) {
                out.add(v);
            }
        }
        return out;
    }

    /** Die in der Zone vorn liegende Ansicht oder {@code null}. */
    public Ansicht vorne(Zone zone) {
        Component c = panes.get(zone).getSelectedComponent();
        return c == null ? null : viewOf(c);
    }

    private Ansicht viewOf(Component c) {
        for (Ansicht v : views.values()) {
            if (v.inhalt() == c) {
                return v;
            }
        }
        return null;
    }

    private void forget(Ansicht view, Zone zone) {
        views.remove(view.kennung());
        zoneOf.remove(view.kennung());
        if (panes.get(zone).getTabCount() == 0) {
            rebuildLayout();
        }
        for (DockBeobachter l : listeners) {
            l.geschlossen(view, zone);
        }
    }

    // ------------------------------------------------------------------ Aufbau

    private FTabPane createTabPane(final Zone zone) {
        final FTabPane tp = new FTabPane() {
            private static final long serialVersionUID = 1L;

            @Override
            public void updateUI() {
                super.updateUI();
                setUI(new ReiterUI());
            }

            @Override
            public void removeTabAt(int index) {
                // Der Schließen-Knopf des Tabs landet hier: erst den Wächter fragen.
                if (!internalChange && waechter != null && index >= 0 && index < getTabCount()) {
                    Ansicht view = viewOf(getComponentAt(index));
                    if (view != null && !waechter.darfSchliessen(view)) {
                        return;
                    }
                }
                super.removeTabAt(index);
            }
        };
        tp.setCloseable(true);
        tp.addChangeListener(new javax.swing.event.ChangeListener() {
            @Override
            public void stateChanged(javax.swing.event.ChangeEvent e) {
                Ansicht view = vorne(zone);
                if (view != null) {
                    for (DockBeobachter l : listeners) {
                        l.gewaehlt(view, zone);
                    }
                }
            }
        });
        tp.setScrollableTabs(true);
        tp.addContainerListener(new ContainerAdapter() {
            @Override
            public void componentRemoved(ContainerEvent e) {
                if (internalChange) {
                    return;
                }
                final Ansicht view = viewOf(e.getChild());
                if (view != null) {
                    // Der Anwender hat den Tab am Schließen-Knopf zugemacht.
                    views.remove(view.kennung());
                    zoneOf.remove(view.kennung());
                    queueRebuild();
                    for (DockBeobachter l : listeners) {
                        l.geschlossen(view, zone);
                    }
                }
            }
        });
        MouseAdapter drag = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    beginDrag(tp, e.getPoint());
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                updateDrag(SwingUtilities.convertPoint(tp, e.getPoint(), Dock.this), e.getPoint());
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                finishDrag();
            }
        };
        tp.addMouseListener(drag);
        tp.addMouseMotionListener(drag);
        return tp;
    }

    private void queueRebuild() {
        if (rebuildQueued) {
            return;
        }
        rebuildQueued = true;
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                rebuildQueued = false;
                rebuildLayout();
            }
        });
    }

    private boolean nonEmpty(Zone zone) {
        return panes.get(zone).getTabCount() > 0;
    }

    /** Setzt die Zonen neu zusammen; leere Randzonen fallen weg. */
    private void rebuildLayout() {
        captureRatios();
        removeAll();
        JComponent center = nonEmpty(Zone.MITTE) ? panes.get(Zone.MITTE) : emptyCenter;
        JComponent column = center;
        bottomSplit = null;
        leftSplit = null;
        rightSplit = null;
        if (nonEmpty(Zone.UNTEN)) {
            bottomSplit = FSplitPane.verticalSplit(center, panes.get(Zone.UNTEN));
            bottomSplit.setDividerPosition(bottomRatio);
            column = bottomSplit;
        }
        // Die rechte Zone teilt sich den Platz mit der Mitte; die linke behält so ihre Breite,
        // wenn rechts etwas dazukommt.
        JComponent mid = column;
        if (nonEmpty(Zone.RECHTS)) {
            rightSplit = FSplitPane.horizontalSplit(column, panes.get(Zone.RECHTS));
            rightSplit.setDividerPosition(rightRatio);
            mid = rightSplit;
        }
        JComponent all = mid;
        if (nonEmpty(Zone.LINKS)) {
            leftSplit = FSplitPane.horizontalSplit(panes.get(Zone.LINKS), mid);
            leftSplit.setDividerPosition(leftRatio);
            all = leftSplit;
        }
        add(all, BorderLayout.CENTER);
        teilerFaerben();
        revalidate();
        repaint();
    }

    /** Den angeschnittenen Reiter füllt Swing mit dem Grund des Elternteils auf – ohne Farbe stünde dort Weiß. */
    private void teilerFaerben() {
        for (FSplitPane s : new FSplitPane[] {leftSplit, bottomSplit, rightSplit}) {
            if (s != null) {
                s.setBackground(FTheme.getInstance().getBackground());
            }
        }
    }

    private void captureRatios() {
        if (leftSplit != null) {
            leftRatio = clampRatio(leftSplit.getDividerPosition(), leftRatio);
        }
        if (bottomSplit != null) {
            bottomRatio = clampRatio(bottomSplit.getDividerPosition(), bottomRatio);
        }
        if (rightSplit != null) {
            rightRatio = clampRatio(rightSplit.getDividerPosition(), rightRatio);
        }
    }

    private static double clampRatio(double value, double fallback) {
        if (Double.isNaN(value) || value <= 0.02 || value >= 0.98) {
            return fallback;
        }
        return value;
    }

    private void applyTheme() {
        FTheme t = FTheme.getInstance();
        setBackground(t.getBackground());
        for (FTabPane tp : panes.values()) {
            tp.setLiquidColorTop(t.getPrimary());
            tp.setLiquidColorBottom(t.getAccent());
            tp.setContentColor(t.getBackground());
            tp.setBackground(t.getBackground());
            tp.setTabTextColor(t.getTextMuted());
            tp.setHoverTextColor(t.getText());
            tp.setSelectedTextColor(t.getText());
            tp.setGlassRim(t.getGlassRim());
        }
        teilerFaerben();
        repaint();
    }

    // ------------------------------------------------------------------ Aufteilung merken

    /** Schreibt Teilerpositionen und Zonen der offenen Ansichten in die Einstellungen. */
    public void merken(Einstellungen s) {
        captureRatios();
        s.setzeZahl("dock.left", leftRatio);
        s.setzeZahl("dock.bottom", bottomRatio);
        s.setzeZahl("dock.rechts", rightRatio);
        for (Map.Entry<String, Zone> e : zoneOf.entrySet()) {
            if (e.getKey().indexOf(':') >= 0) {
                continue; // Kennungen mit Doppelpunkt sind flüchtig und werden nicht gemerkt
            }
            s.setze("dock.zone." + e.getKey(), e.getValue().name());
        }
        for (Zone zone : Zone.values()) {
            Ansicht front = vorne(zone);
            s.setze(FRONT + zone.name(), front == null || front.kennung().indexOf(':') >= 0 ? "" : front.kennung());
        }
    }

    /** Schlüssel des vorderen Reiters einer Zone in den Einstellungen, z. B. {@code dock.front.LEFT}. */
    public static final String FRONT = "dock.front.";

    /**
     * Holt in jeder Randzone (links, unten, rechts) wieder den Reiter nach vorn, der beim Beenden vorn lag – sofern die
     * Ansicht offen ist und noch in derselben Zone steht. Die Mitte bleibt, wie der Start sie setzt.
     */
    public void vorneWiederherstellen(Einstellungen s) {
        for (Zone zone : new Zone[] {Zone.LINKS, Zone.UNTEN, Zone.RECHTS}) {
            String id = s.text(FRONT + zone.name(), null);
            if (id != null && !id.isEmpty() && istOffen(id) && zoneOf.get(id) == zone) {
                zeigen(id);
            }
        }
    }

    /** Liest die Teilerpositionen; die Zonen fragt der Aufrufer über {@link #gemerkteZone} ab. */
    public void wiederherstellen(Einstellungen s) {
        leftRatio = clampRatio(s.zahl("dock.left", leftRatio), leftRatio);
        bottomRatio = clampRatio(s.zahl("dock.bottom", bottomRatio), bottomRatio);
        rightRatio = clampRatio(s.zahl("dock.rechts", rightRatio), rightRatio);
        if (leftSplit != null) {
            leftSplit.setDividerPosition(leftRatio);
        }
        if (bottomSplit != null) {
            bottomSplit.setDividerPosition(bottomRatio);
        }
        if (rightSplit != null) {
            rightSplit.setDividerPosition(rightRatio);
        }
    }

    public static Zone gemerkteZone(Einstellungen s, String viewId, Zone def) {
        return Zone.aus(s.text("dock.zone." + viewId, null), def);
    }

    // ------------------------------------------------------------------ Tab-Ziehen

    private void beginDrag(FTabPane tp, Point p) {
        int idx = tp.indexAtLocation(p.x, p.y);
        Ansicht view = idx < 0 ? null : viewOf(tp.getComponentAt(idx));
        dragViewId = view == null ? null : view.kennung();
        dragStart = p;
        dragging = false;
        dropZone = null;
    }

    private void updateDrag(Point inDock, Point inTabs) {
        if (dragViewId == null) {
            return;
        }
        if (!dragging && dragStart.distance(inTabs) < DRAG_THRESHOLD) {
            return;
        }
        dragging = true;
        Zone z = zoneAt(inDock);
        if (z != dropZone) {
            dropZone = z;
            repaint();
        }
        setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
    }

    private void finishDrag() {
        String id = dragViewId;
        Zone target = dragging ? dropZone : null;
        dragViewId = null;
        dragging = false;
        dropZone = null;
        setCursor(Cursor.getDefaultCursor());
        repaint();
        if (id != null && target != null) {
            verschieben(id, target);
        }
    }

    /** Zone unter einem Punkt (Dock-Koordinaten); leere Randzonen haben einen Fangstreifen. */
    Zone zoneAt(Point p) {
        for (Zone z : new Zone[] {Zone.LINKS, Zone.RECHTS, Zone.UNTEN}) {
            if (!nonEmpty(z) && zoneRect(z).contains(p)) {
                return z;
            }
        }
        for (Zone z : Zone.values()) {
            if (nonEmpty(z) && zoneRect(z).contains(p)) {
                return z;
            }
        }
        return Zone.MITTE;
    }

    /** Fläche einer Zone in Dock-Koordinaten. */
    Rectangle zoneRect(Zone zone) {
        int w = getWidth();
        int h = getHeight();
        if (nonEmpty(zone) && panes.get(zone).getParent() != null) {
            FTabPane tp = panes.get(zone);
            return SwingUtilities.convertRectangle(tp.getParent(), tp.getBounds(), this);
        }
        switch (zone) {
            case LINKS:
                return new Rectangle(0, 0, (int) (w * 0.16), h);
            case RECHTS:
                return new Rectangle((int) (w * 0.84), 0, w - (int) (w * 0.84), h);
            case UNTEN:
                return new Rectangle(0, (int) (h * 0.74), w, h - (int) (h * 0.74));
            default:
                return SwingUtilities.convertRectangle(emptyCenter.getParent() == null ? this : emptyCenter.getParent(),
                        emptyCenter.getParent() == null ? new Rectangle(0, 0, w, h) : emptyCenter.getBounds(), this);
        }
    }

    /**
     * Test-Hook: zieht eine Ansicht auf einen Punkt (Dock-Koordinaten) und lässt
     * sie dort fallen. Nutzt dieselben Pfade wie die echte Maus.
     */
    public void ziehenFuerTest(String viewId, Point dropPoint) {
        Ansicht view = views.get(viewId);
        if (view == null) {
            return;
        }
        dragViewId = viewId;
        dragStart = new Point(-1000, -1000);
        dragging = false;
        dropZone = null;
        updateDrag(dropPoint, new Point(0, 0));
        finishDrag();
    }

    @Override
    public void paint(Graphics g) {
        super.paint(g);
        if (!dragging || dropZone == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Rectangle r = zoneRect(dropZone);
            Color c = FTheme.getInstance().getPrimary();
            g2.setColor(FColors.withAlpha(c, 46));
            g2.fillRoundRect(r.x + 4, r.y + 4, r.width - 8, r.height - 8, 14, 14);
            g2.setColor(FColors.withAlpha(c, 200));
            g2.setStroke(new BasicStroke(2f));
            g2.drawRoundRect(r.x + 4, r.y + 4, r.width - 8, r.height - 8, 14, 14);
        } finally {
            g2.dispose();
        }
    }

    /** Platzhalter, solange in der Mitte keine Ansicht offen ist. */
    private static final class EmptyCenter extends JPanel {
        private static final long serialVersionUID = 1L;

        EmptyCenter() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                FTheme t = FTheme.getInstance();
                g2.setColor(t.getBackground());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(t.getFont(FFontRole.BODY));
                g2.setColor(t.getTextMuted());
                String msg = "Kein Modul geöffnet – links eines wählen";
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(msg, (getWidth() - fm.stringWidth(msg)) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
