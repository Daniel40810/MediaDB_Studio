package com.dan.mediadbstudio.modul;

import com.dan.ficons.FIcon;
import com.dan.mediadbstudio.dock.Zone;
import javax.swing.JComponent;

/**
 * Eine weitere Ansicht eines Moduls in einer Randzone des Docks, z. B. der Baum des
 * Archivs links und das Detailblatt rechts (Entscheidung B-1 A). Sie öffnet und schließt
 * mit ihrem Modul; die Zone kann der Anwender wechseln, das Dock merkt sie sich.
 */
public record Nebenansicht(String kennung, String titel, JComponent inhalt, FIcon glyphe, Zone zone) {
}
