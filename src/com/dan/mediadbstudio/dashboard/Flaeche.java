package com.dan.mediadbstudio.dashboard;

import com.dan.fstyle.FTheme;
import java.awt.LayoutManager;
import javax.swing.JPanel;

/** Grundlage der Ansichten des Dashboards: hört auf das Thema und färbt neu. */
abstract class Flaeche extends JPanel {

    private static final long serialVersionUID = 1L;
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();

    Flaeche(LayoutManager l) {
        super(l);
        setOpaque(false);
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

    abstract void faerben();
}
