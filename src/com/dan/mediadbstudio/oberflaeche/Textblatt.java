package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FTheme;
import javax.swing.BorderFactory;
import javax.swing.JTextArea;

/**
 * Ein Blatt mit Fließtext zum Lesen: dunkles Papier in den Farben des Themas,
 * Festbreitenschrift, Umbruch am Wort. Gehört in eine {@code FScrollPane}.
 * Markieren und Kopieren gehen, Ändern nicht.
 */
public class Textblatt extends JTextArea {

    private static final long serialVersionUID = 1L;

    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();

    public Textblatt() {
        setEditable(false);
        setLineWrap(true);
        setWrapStyleWord(true);
        setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        faerben();
    }

    /** Setzt den Text und zeigt seinen Anfang. */
    public void setze(String text) {
        setText(text == null ? "" : text);
        setCaretPosition(0);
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
        setOpaque(true);
        setBackground(Look.flaeche());
        setForeground(Look.text());
        setCaretColor(Look.text());
        setSelectionColor(Look.alpha(Look.primaer(), 110));
        setSelectedTextColor(Look.text());
        setFont(Look.mono(13f));
    }
}
