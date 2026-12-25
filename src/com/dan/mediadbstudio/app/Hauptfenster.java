package com.dan.mediadbstudio.app;

import com.dan.fframe.FFrame;
import com.dan.ficons.FIconType;
import com.dan.foptionpane.FOptionPane;
import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.dock.Ansicht;
import com.dan.mediadbstudio.dock.Dock;
import com.dan.mediadbstudio.dock.DockBeobachter;
import com.dan.mediadbstudio.dock.Zone;
import com.dan.mediadbstudio.betrachter.BetrachterModul;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenbankstrom;
import com.dan.mediadbstudio.bibliothek.BibliothekModul;
import com.dan.mediadbstudio.suche.SucheModul;
import com.dan.mediadbstudio.abgleich.AbgleichModul;
import com.dan.mediadbstudio.dashboard.DashboardModul;
import com.dan.mediadbstudio.modul.GeplantesModul;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.modul.Modulleiste;
import com.dan.mediadbstudio.oberflaeche.Ampel;
import com.dan.mediadbstudio.oberflaeche.Befehlsleiste;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Statuszeile;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.protokoll.ProtokollAnsicht;
import com.dan.mediadbstudio.start.StartModul;
import com.dan.mediadbstudio.tabellen.TabellenModul;
import com.dan.mediadbstudio.start.Uebersicht;
import com.dan.mediadbstudio.verbindung.PasswortAbfrage;
import java.util.Arrays;
import com.dan.mediadbstudio.verbindung.Passwortspeicher;
import com.dan.mediadbstudio.oberflaeche.Rueckfrage;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.ProfilWahl;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Tresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.Befehl;
import com.dan.steuerhaus.Befehle;
import com.dan.steuerhaus.thema.Faerber;
import com.dan.steuerhaus.thema.Thema;
import com.dan.steuerhaus.ui.Befehlspalette;
import com.dan.steuerhaus.ui.Menueleiste;
import com.dan.steuerhaus.ui.Tasten;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Das Hauptfenster: Menüleiste und Befehlsleiste oben, die Modulleiste links,
 * das Dock in der Mitte (Module in der Mitte, Protokoll unten; Navigator und
 * Detailblatt kommen ab Stufe B), die Statuszeile unten.
 *
 * <p>Befehle, Tasten, Befehlspalette, Menüleiste und Themen kommen aus dem
 * Steuerhaus-Kern wie in Oracle_Developer; solange ein modaler Dialog offen
 * ist, ruhen die Befehle.</p>
 */
public final class Hauptfenster {

    /** Kennung der Protokollansicht im Dock. */
    public static final String PROTOKOLL = "protokoll";
    /** Abschnitte der Modulleiste. */
    public static final String ABSCHNITT_STUDIO = "Studio";
    public static final String ABSCHNITT_DB = "Später";

    private static final String MODULE_OFFEN = "module.offen";
    private static final String MODUL_VORN = "module.vorn";
    private static final String PROTOKOLL_OFFEN = "ansicht.protokoll.offen";
    private static final String ZULETZT = "verbindung.zuletzt";

    private final FFrame frame = new FFrame("MediaDB_Studio");
    private final Einstellungen einstellungen;
    private final ProfilAblage ablage;
    private final Tresor tresor;
    private final Verbindungen verbindungen;
    private final Befehle befehle = new Befehle();
    private final Befehlsleiste leiste = new Befehlsleiste();
    private final Modulleiste modulleiste = new Modulleiste();
    private final Dock dock = new Dock();
    private final Statuszeile status = new Statuszeile();
    private final ProtokollAnsicht protokoll = new ProtokollAnsicht();
    private final Map<String, Modul> module = new LinkedHashMap<>();
    private final StartModul start;
    private final AtomicBoolean beendet = new AtomicBoolean();
    private final Sitzung.Beobachter fadenBeobachter = (ja, auftrag) -> status.setzeBeschaeftigt(ja, auftrag);

    private Menueleiste menue;
    private Befehlspalette palette;
    private Tasten tasten;
    private Sitzung sitzung;

    public Hauptfenster(Einstellungen einstellungen, ProfilAblage ablage, Tresor tresor, Verbindungen verbindungen) {
        this.einstellungen = einstellungen;
        this.ablage = ablage;
        this.tresor = tresor;
        this.verbindungen = verbindungen;
        Thema.zu(einstellungen.text("thema", Thema.NAUTIK.schluessel())).anwenden();

        // Erst die übrigen Module, damit die Startübersicht weiß, welche noch geplant sind
        Map<String, Modul> uebrige = new LinkedHashMap<>();
        for (Modulkatalog.Eintrag e : Modulkatalog.ALLE) {
            if (!e.kennung().equals("start")) {
                uebrige.put(e.kennung(), gebaut(e));
            }
        }
        start = new StartModul(this::modulOeffnen, this::verbinden,
                k -> !uebrige.containsKey(k) || uebrige.get(k).geplant());
        module.put(start.kennung(), start);
        module.putAll(uebrige);
        // „Ansehen“ in der Bibliothek öffnet das Medium im Betrachter (seit D1)
        if (module.get("bibliothek") instanceof BibliothekModul bibliothek
                && module.get("betrachter") instanceof BetrachterModul betrachter) {
            bibliothek.beiAnsehen((tabelle, medium, fassung) -> {
                modulOeffnen(betrachter.kennung());
                betrachter.oeffnen(tabelle, medium, fassung);
            });
            // Film und Ton liest der Abspieler über eine zweite Verbindung je Reiter (seit D2)
            betrachter.stromzugangSetzen((tabelle, fassung) -> Datenbankstrom.oeffnen(verbindungen.nebenverbindung(
                    Verbindungen.PROGRAMM_WIEDERGABE, "die Wiedergabe"), tabelle, fassung));
        }
        // Ein Treffer der Suche öffnet das Medium im Betrachter, auf Wunsch an einer Stelle, oder zeigt es in der
        // Bibliothek (seit E2)
        if (module.get("suche") instanceof SucheModul suche) {
            if (module.get("betrachter") instanceof BetrachterModul betrachter) {
                suche.beiOeffnen((tabelle, medium, abMs) -> {
                    modulOeffnen(betrachter.kennung());
                    if (abMs == null) {
                        betrachter.oeffnen(tabelle, medium, null);
                    } else {
                        betrachter.oeffnen(tabelle, medium, null, abMs);
                    }
                });
            }
            if (module.get("bibliothek") instanceof BibliothekModul bibliothek) {
                suche.beiZeigen((tabelle, mediumId) -> {
                    modulOeffnen(bibliothek.kennung());
                    bibliothek.zeige(tabelle, mediumId);
                });
            }
        }
        // Ein Befund des Abgleichs zeigt sein Medium in der Bibliothek (seit F1)
        if (module.get("abgleich") instanceof AbgleichModul abgleich
                && module.get("bibliothek") instanceof BibliothekModul bibliothek) {
            abgleich.beiZeigen((tabelle, mediumId) -> {
                modulOeffnen(bibliothek.kennung());
                bibliothek.zeige(tabelle, mediumId);
            });
        }
        start.beiGeladen(this::uebersichtGeladen);
        befehleAnlegen();
        bauen();
        verdrahten();
    }

    // ------------------------------------------------------------------ Befehle

    /** Solange ein modaler Dialog offen ist, ruhen die Befehle (ihre Tasten gelten fensterweit). */
    static boolean modalOffen() {
        for (Window w : Window.getWindows()) {
            if (w instanceof Dialog && w.isShowing() && ((Dialog) w).isModal()) {
                return true;
            }
        }
        return false;
    }

    private Befehl neu(String kennung, String gruppe, String name, String taste, Runnable aktion) {
        BooleanSupplier frei = () -> !modalOffen();
        return befehle.neu(kennung, gruppe, name, taste, aktion).wenn(frei);
    }

    private Befehl neu(String kennung, String gruppe, String name, String taste, Runnable aktion,
            BooleanSupplier auch) {
        BooleanSupplier frei = () -> !modalOffen() && auch.getAsBoolean();
        return befehle.neu(kennung, gruppe, name, taste, aktion).wenn(frei);
    }

    private void befehleAnlegen() {
        neu("datei.skript", "Datei", "Protokoll als SQL-Skript …", "ctrl shift E",
                () -> ProtokollAnsicht.skriptSpeichern(frame))
                .hilfe("Jede protokollierte Anweisung mit Zeit, Dauer, Zeilen und Bindewerten als ausführbares Skript");
        neu("datei.ablage", "Datei", "Ablageordner öffnen", null, this::ablageOeffnen)
                .hilfe("Einstellungen, Profile, Tresor und Tagesprotokolle in " + Ablage.ordner());
        neu("datei.beenden", "Datei", "Beenden", "ctrl Q", () -> {
            beenden();
            frame.dispose();
            System.exit(0);
        });

        neu("verbindung.verbinden", "Verbindung", "Verbinden …", "ctrl shift C", this::verbinden)
                .hilfe("Profil wählen, anlegen oder bearbeiten und verbinden");
        neu("verbindung.erneut", "Verbindung", "Erneut verbinden", "ctrl shift R", this::erneutVerbinden,
                () -> ablage.finde(einstellungen.text(ZULETZT, "")) != null)
                .hilfe("Mit dem zuletzt benutzten Profil verbinden");
        neu("verbindung.trennen", "Verbindung", "Trennen", "ctrl shift D", this::trennen,
                () -> sitzung != null);
        neu("verbindung.abbrechen", "Verbindung", "Laufende Anweisung abbrechen", null, this::abbrechen,
                () -> sitzung != null && sitzung.beschaeftigt());

        neu("ansicht.aktualisieren", "Ansicht", "Aktualisieren", "F5", () -> {
            if (module.get("dashboard") instanceof DashboardModul d && vorn(d)) {
                d.neuLesen();
                return;
            }
            modulOeffnen(start.kennung());
            start.aktualisieren();
        }).hilfe("Ist das Dashboard vorn, liest es neu; sonst öffnet das Studio die Startübersicht und liest sie neu");
        neu("ansicht.protokoll", "Ansicht", "Protokoll", "alt 0", this::protokollZeigen);
        neu("thema.labor", "Ansicht/Thema", "Labor", null, () -> themaSetzen(Thema.LABOR))
                .schalter(() -> Thema.aktuell() == Thema.LABOR);
        neu("thema.nautik", "Ansicht/Thema", "Nautik", null, () -> themaSetzen(Thema.NAUTIK))
                .schalter(() -> Thema.aktuell() == Thema.NAUTIK);
        neu("ansicht.thema", "Ansicht", "Thema wechseln", "ctrl T",
                () -> themaSetzen(Thema.aktuell() == Thema.LABOR ? Thema.NAUTIK : Thema.LABOR));
        neu("ansicht.palette", "Ansicht", "Befehlspalette", "ctrl K", () -> {
            if (palette != null) {
                palette.oeffnen();
            }
        });

        int ziffer = 1;
        for (Modul m : module.values()) {
            String taste = ziffer <= 9 ? "alt " + ziffer : null;
            ziffer++;
            neu("modul." + m.kennung(), "Module", m.titel(), taste, () -> modulOeffnen(m.kennung()))
                    .hilfe("Stufe " + m.stufe() + (m.geplant() ? " · geplant" : ""));
        }

        if (module.get("dashboard") instanceof DashboardModul d) {
            dashboardBefehle(d);
        }

        neu("hilfe.ueber", "Hilfe", "Über MediaDB_Studio", null, () -> new UeberDialog(frame).zeigen());
    }

    /** Die Befehle des Dashboards (seit F3): seine Reiter, neu lesen und der Bericht. */
    private void dashboardBefehle(DashboardModul d) {
        for (String r : DashboardModul.REITER) {
            neu("dashboard." + befehlsname(r), "Dashboard", r, null, () -> {
                modulOeffnen(d.kennung());
                d.reiterWaehlen(r);
            }).hilfe("Das Dashboard mit dem Reiter „" + r + "“ öffnen");
        }
        neu("dashboard.neu", "Dashboard", "Neu lesen", null, () -> {
            modulOeffnen(d.kennung());
            d.neuLesen();
        }, d::kannLesen).hilfe("Bestand, Speicher, Läufe und Zustand neu lesen – wie F5, wenn das Dashboard vorn ist");
        neu("dashboard.bericht", "Dashboard", "Bericht speichern …", null, d::berichtSichernFragen, d::kannBericht)
                .hilfe("„Stand des Bestands“ als Markdown: alles, was das Dashboard zeigt");
        neu("dashboard.bericht.kopieren", "Dashboard", "Bericht kopieren", null, d::berichtKopieren, d::kannBericht)
                .hilfe("Denselben Bericht in die Zwischenablage legen");
    }

    private static String befehlsname(String titel) {
        return titel.toLowerCase(java.util.Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue");
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        frame.setLogoType(FIconType.HARBOR);
        frame.setIconImages(Programmsymbol.bilder());

        leiste.hinzufuegen(befehle.finde("verbindung.verbinden"), Glyphe.VERBINDEN, "Verbinden");
        leiste.hinzufuegen(befehle.finde("verbindung.trennen"), Glyphe.TRENNEN, "Trennen");
        leiste.trenner();
        leiste.hinzufuegen(befehle.finde("ansicht.aktualisieren"), Glyphe.AKTUALISIEREN, "Aktualisieren");
        leiste.hinzufuegen(befehle.finde("verbindung.abbrechen"), Glyphe.ABBRECHEN, "Abbrechen");
        leiste.trenner();
        leiste.hinzufuegen(befehle.finde("ansicht.protokoll"), Glyphe.PROTOKOLL, "Protokoll");
        leiste.hinzufuegen(befehle.finde("datei.skript"), Glyphe.EXPORT, "Skript");
        leiste.hinzufuegen(befehle.finde("ansicht.thema"), Glyphe.THEMA, "Thema");

        int ziffer = 1;
        boolean zweiter = false;
        modulleiste.abschnitt(ABSCHNITT_STUDIO);
        for (Modul m : module.values()) {
            Modulkatalog.Eintrag e = Modulkatalog.eintrag(m.kennung());
            if (e != null && e.teilZwei() && !zweiter) {
                modulleiste.abschnitt(ABSCHNITT_DB);
                zweiter = true;
            }
            modulleiste.eintrag(m, ziffer <= 9 ? "Alt+" + ziffer : null);
            ziffer++;
        }

        // Module der letzten Sitzung wieder öffnen; Start ist immer da
        dock.hinzufuegen(ansicht(start), Zone.MITTE);
        for (String k : einstellungen.text(MODULE_OFFEN, "").split(",")) {
            if (!k.isBlank() && module.containsKey(k.trim())) {
                modulAnzeigen(k.trim());
            }
        }
        if (einstellungen.wahr(PROTOKOLL_OFFEN, true)) {
            protokollAnsichtEinhaengen();
        }
        dock.wiederherstellen(einstellungen);
        dock.vorneWiederherstellen(einstellungen);
        String vorn = einstellungen.text(MODUL_VORN, start.kennung());
        modulOeffnen(module.containsKey(vorn) && dock.istOffen(vorn) ? vorn : start.kennung());

        menue = new Menueleiste(befehle);
        JPanel oben = new JPanel(new BorderLayout());
        oben.setOpaque(false);
        oben.add(menue, BorderLayout.NORTH);
        oben.add(leiste, BorderLayout.CENTER);

        JPanel wurzel = frame.getComponentPane();
        wurzel.setLayout(new BorderLayout());
        wurzel.add(oben, BorderLayout.NORTH);
        wurzel.add(modulleiste, BorderLayout.WEST);
        wurzel.add(dock, BorderLayout.CENTER);
        wurzel.add(status, BorderLayout.SOUTH);

        if (!GraphicsEnvironment.isHeadless()) {
            palette = new Befehlspalette(frame, befehle);
            tasten = Tasten.anmelden(befehle);
        }
        int b = Math.max(1000, einstellungen.ganz("fenster.breite", 1440));
        int h = Math.max(640, einstellungen.ganz("fenster.hoehe", 900));
        frame.setPreferredFrameSize(new Dimension(b, h));
        Thema.beiWechsel(this::nachThema);
        nachThema();
        status.setzeSchema(schemaText(null), Ampel.INFO);
    }

    private Ansicht ansicht(Modul m) {
        return new Ansicht(m.kennung(), m.titel(), m.ansicht(), m.glyphe(), m != start);
    }

    private void protokollAnsichtEinhaengen() {
        if (!dock.istOffen(PROTOKOLL)) {
            dock.hinzufuegen(new Ansicht(PROTOKOLL, "Protokoll", protokoll, Glyphe.PROTOKOLL, true),
                    Dock.gemerkteZone(einstellungen, PROTOKOLL, Zone.UNTEN));
        }
    }

    private void verdrahten() {
        modulleiste.beobachten(this::modulOeffnen);
        dock.addDockBeobachter(new DockBeobachter() {
            @Override
            public void gewaehlt(Ansicht a, Zone zone) {
                Modul m = module.get(a.kennung());
                if (m != null) {
                    modulleiste.markieren(m.kennung());
                    m.gezeigt();
                }
            }

            @Override
            public void geschlossen(Ansicht a, Zone zone) {
                status.setzeMeldung(a.titel() + " geschlossen");
                Ansicht vorn = dock.vorne(Zone.MITTE);
                if (vorn != null && module.containsKey(vorn.kennung())) {
                    modulleiste.markieren(vorn.kennung());
                }
            }

            @Override
            public void verschoben(Ansicht a, Zone von, Zone nach) {
                status.setzeMeldung(a.titel() + " nach " + nach.name().toLowerCase() + " verschoben");
            }
        });
        verbindungen.beobachten(new Verbindungen.Beobachter() {
            @Override
            public void geoeffnet(Sitzung s) {
                sitzungWechsel(s);
            }

            @Override
            public void geschlossen(Sitzung s) {
                if (s == sitzung) {
                    sitzungWechsel(null);
                }
            }
        });
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                beenden();
            }
        });
    }

    /** Zeigt das Fenster, maximiert auf die Arbeitsfläche (siehe {@link Fensterzustand}). */
    public void zeigen() {
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        Fensterzustand.maximieren(frame);
        Protokoll.info("MediaDB_Studio " + Version.STUDIO + " (Stufe " + Version.STUFE + ") gestartet, "
                + ablage.liste().size() + " Verbindungsprofile, Passwort-Tresor: "
                + (tresor.dauerhaft() ? "Windows-DPAPI" : "nur für diesen Programmlauf"));
    }

    // ------------------------------------------------------------------ Module

    /** Öffnet ein Modul (fügt es dem Dock hinzu, falls nötig) und holt es nach vorn. */
    public void modulOeffnen(String kennung) {
        if (!module.containsKey(kennung)) {
            return;
        }
        modulAnzeigen(kennung);
        dock.zeigen(kennung);
        modulleiste.markieren(kennung);
        Modul m = module.get(kennung);
        status.setzeMeldung(m.titel() + (m.geplant() ? " · Stufe " + m.stufe() + " · geplant" : ""));
    }

    /** Ist ein Modul in seiner Zone vorn, also zu sehen? */
    private boolean vorn(Modul m) {
        Zone z = dock.zoneVon(m.kennung());
        Ansicht a = z == null ? null : dock.vorne(z);
        return a != null && a.kennung().equals(m.kennung());
    }

    private void modulAnzeigen(String kennung) {
        if (!dock.istOffen(kennung)) {
            Modul m = module.get(kennung);
            dock.hinzufuegen(ansicht(m), Zone.MITTE);
            if (sitzung != null && m != start) {
                m.sitzungGeaendert(sitzung);
            }
        }
    }

    /** Das Modul zu einem Eintrag des Katalogs: gebaut oder noch als Platzhalter. */
    private Modul gebaut(Modulkatalog.Eintrag e) {
        switch (e.kennung()) {
            case "tabellen":
                return new TabellenModul();
            case "bibliothek":
                return new BibliothekModul();
            case "betrachter":
                return new BetrachterModul();
            case "suche":
                return new SucheModul();
            case "abgleich":
                return new AbgleichModul();
            case "dashboard":
                return new DashboardModul(dashboardZiele(), status::setzeMeldung);
            default:
                return new GeplantesModul(e);
        }
    }

    /** Wohin das Dashboard führt (seit F3): in die Bibliothek, die Suche oder den Abgleich, mit passender Wahl. */
    private DashboardModul.Ziele dashboardZiele() {
        return new DashboardModul.Ziele() {
            @Override
            public void bibliothek(String tabelle, Long mediumId) {
                modulOeffnen("bibliothek");
                if (tabelle != null && module.get("bibliothek") instanceof BibliothekModul m) {
                    if (mediumId == null) {
                        m.zeigeTabelle(tabelle);
                    } else {
                        m.zeige(tabelle, mediumId);
                    }
                }
            }

            @Override
            public void suche(String tabelle, String art, String format) {
                modulOeffnen("suche");
                if (module.get("suche") instanceof SucheModul m) {
                    m.zeigeGefiltert(tabelle, art, format);
                }
            }

            @Override
            public void abgleich(String tabelle, String quelle) {
                modulOeffnen("abgleich");
                if (module.get("abgleich") instanceof AbgleichModul m) {
                    m.zeigeAbgleich(tabelle, quelle);
                }
            }

            @Override
            public void umlagern(String tabelle, String speicherart) {
                modulOeffnen("abgleich");
                if (module.get("abgleich") instanceof AbgleichModul m) {
                    m.zeigeUmlagern(tabelle, speicherart);
                }
            }

            @Override
            public void umlagerprotokoll(String tabelle) {
                modulOeffnen("abgleich");
                if (module.get("abgleich") instanceof AbgleichModul m) {
                    m.zeigeUmlagerprotokoll(tabelle);
                }
            }

            @Override
            public void modul(String kennung) {
                modulOeffnen(kennung);
            }
        };
    }

    public Modul modul(String kennung) {
        return module.get(kennung);
    }

    public List<Modul> module() {
        return new ArrayList<>(module.values());
    }

    private void protokollZeigen() {
        protokollAnsichtEinhaengen();
        dock.zeigen(PROTOKOLL);
    }

    // ------------------------------------------------------------------ Verbindung

    /** Profilwahl zeigen und mit dem gewählten Profil verbinden. */
    public void verbinden() {
        Profil p = new ProfilWahl(frame, ablage, tresor, verbindungen).zeigen();
        if (p != null) {
            verbindenMit(p);
        }
    }

    private void erneutVerbinden() {
        Profil p = ablage.finde(einstellungen.text(ZULETZT, ""));
        if (p == null) {
            verbinden();
        } else {
            verbindenMit(p);
        }
    }

    /**
     * Verbindet mit einem Profil; das Passwort kommt aus dem Tresor oder wird erfragt. Die Abfrage bietet an, es zu
     * merken; gemerkt wird erst, wenn die Anmeldung geglückt ist.
     */
    public void verbindenMit(Profil p) {
        anmelden(p, null);
    }

    /**
     * @param hinweis ein Satz für die Passwortabfrage – dann wird gefragt, auch wenn ein Passwort gemerkt ist
     */
    private void anmelden(Profil p, String hinweis) {
        char[] pw = null;
        if (hinweis == null && p.passwortMerken()) {
            try {
                pw = tresor.holen(p.kennung());
            } catch (Exception x) {
                Protokoll.warnung("Passwort nicht aus dem Tresor gelesen: " + Protokoll.kurz(x));
            }
        }
        boolean ausTresor = pw != null;
        char[] merken = null;
        if (pw == null) {
            PasswortAbfrage.Antwort a = PasswortAbfrage.fragen(frame, p, new PasswortAbfrage.Frage(true,
                    p.passwortMerken(), tresor.dauerhaft(), hinweis));
            if (a == null || a.passwort() == null) {
                return;
            }
            pw = a.passwort();
            if (a.merken()) {
                // oeffnenImHintergrund überschreibt das Passwort nach dem Versuch – der Tresor braucht eine eigene Kopie
                merken = pw.clone();
            } else if (p.passwortMerken()) {
                nichtMehrMerken(p);
            }
        }
        char[] zumMerken = merken;
        einstellungen.setze(ZULETZT, p.kennung());
        status.setzeMeldung("Verbinde mit " + p.kurz() + " …");
        status.setzeBeschaeftigt(true, "Verbinden");
        verbindungen.oeffnenImHintergrund(p, pw, new Verbindungen.Rueckmeldung() {
            @Override
            public void geoeffnet(Sitzung s) {
                status.setzeBeschaeftigt(s.beschaeftigt(), s.laufenderAuftrag());
                if (zumMerken != null) {
                    passwortMerken(p, zumMerken);
                }
            }

            @Override
            public void gescheitert(Profil q, Exception x) {
                if (zumMerken != null) {
                    Arrays.fill(zumMerken, '\0');
                }
                status.setzeBeschaeftigt(false, null);
                status.setzeMeldung("Verbindung gescheitert: " + Protokoll.kurz(x));
                if (ausTresor && Passwortspeicher.abgelehnt(x)) {
                    // das gemerkte Passwort gilt nicht mehr (geändert, abgelaufen): gleich neu fragen statt nur melden
                    Protokoll.warnung("Das gemerkte Passwort für " + q.kurz() + " wurde abgelehnt");
                    anmelden(p, "Das gemerkte Passwort wurde abgelehnt (ORA-01017) – bitte neu eingeben");
                    return;
                }
                if (!GraphicsEnvironment.isHeadless()) {
                    FOptionPane.showConfirmDialog(frame, Rueckfrage.feld("Verbindung zu " + q.kurz() + " gescheitert:\n"
                            + Protokoll.kurz(x)), "Verbinden", JOptionPane.DEFAULT_OPTION);
                }
            }
        });
    }

    /**
     * Legt das Passwort nach geglückter Anmeldung in den Tresor und setzt am Profil „Passwort merken“. Abseits des
     * EDT, weil die DPAPI über PowerShell läuft; das Passwort wird danach überschrieben.
     */
    private void passwortMerken(Profil p, char[] pw) {
        Thread t = new Thread(() -> {
            try {
                tresor.ablegen(p.kennung(), pw);
                Profil q = ablage.finde(p.kennung());
                if (q != null && !q.passwortMerken()) {
                    ablage.speichern(q.passwortMerken(true));
                }
                Protokoll.ok("Passwort für " + p.kurz() + " gemerkt (" + (tresor.dauerhaft() ? "Windows-DPAPI"
                        : "nur für diesen Programmlauf") + ")");
            } catch (Exception x) {
                Protokoll.warnung("Passwort nicht im Tresor abgelegt: " + Protokoll.kurz(x));
            } finally {
                Arrays.fill(pw, '\0');
            }
        }, "mediadbstudio-tresor");
        t.setDaemon(true);
        t.start();
    }

    /** Das Häkchen in der Passwortabfrage wurde entfernt: Profil und Tresor vergessen das Passwort. */
    private void nichtMehrMerken(Profil p) {
        try {
            Profil q = ablage.finde(p.kennung());
            if (q != null) {
                ablage.speichern(q.passwortMerken(false));
            }
            p.passwortMerken(false);
            tresor.entfernen(p.kennung());
            Protokoll.info("Passwort für " + p.kurz() + " wird nicht mehr gemerkt");
        } catch (Exception x) {
            Protokoll.warnung("Gemerktes Passwort nicht entfernt: " + Protokoll.kurz(x));
        }
    }

    public void trennen() {
        if (sitzung != null) {
            status.setzeMeldung("Trenne " + sitzung.beschreibung() + " …");
            verbindungen.schliessenImHintergrund();
        }
    }

    private void abbrechen() {
        if (sitzung != null && !sitzung.abbrechen()) {
            status.setzeMeldung("Nichts zum Abbrechen");
        }
    }

    private void sitzungWechsel(Sitzung s) {
        if (sitzung != null) {
            sitzung.nichtMehrBeobachten(fadenBeobachter);
        }
        sitzung = s;
        if (s == null) {
            status.setzeSitzung(null, null);
            status.setzeBeschaeftigt(false, null);
            status.setzeSchema(schemaText(null), Ampel.INFO);
            status.setzeMeldung("Getrennt");
        } else {
            s.beobachten(fadenBeobachter);
            status.setzeSitzung(s.beschreibung(), farbe(s.profil().farbe()));
            status.setzeMeldung("Verbunden: " + s.beschreibung());
        }
        for (Modul m : module.values()) {
            if (m == start || dock.istOffen(m.kennung())) {
                m.sitzungGeaendert(s);
            }
        }
    }

    private void uebersichtGeladen(Uebersicht u) {
        if (u == null) {
            status.setzeSchema(schemaText(null), Ampel.INFO);
            return;
        }
        status.setzeSchema(schemaText(u), !u.schemaDa() || !u.schemaPasst() ? Ampel.FEHLER
                : u.standPasst() ? Ampel.OK : Ampel.WARNUNG);
        status.setzeMeldung("Startübersicht gelesen in " + u.dauerMs + " ms");
    }

    /** Der Text des Schema-Felds der Statuszeile. */
    public static String schemaText(Uebersicht u) {
        if (u == null) {
            return "Schema " + Version.SCHEMA_ERWARTET + " erwartet";
        }
        return u.schemaDa() ? "MEDIADB " + u.schemaVersion + " (" + u.schemaStand + ")" : "Schema MEDIADB fehlt";
    }

    private static Color farbe(String hex) {
        try {
            return Color.decode(hex);
        } catch (RuntimeException x) {
            return Color.decode(Profil.FARBEN[0]);
        }
    }

    // ------------------------------------------------------------------ Thema

    public void themaSetzen(Thema t) {
        t.anwenden();
        Protokoll.info("Thema: " + t.name);
    }

    /** Nach jedem Themenwechsel: Fenster, Menüleiste und was dem FTheme nicht von selbst folgt. */
    private void nachThema() {
        if (beendet.get()) {
            return;
        }
        Thema t = Thema.aktuell();
        Faerber.fenster(frame, t);
        Look.menues();
        if (menue != null) {
            menue.bauen();
        }
        Faerber.faerbe(frame.getRootPane());
        status.setzeThema(t.name);
        protokoll.neuAufbauen();
        frame.repaint();
    }

    // ------------------------------------------------------------------ Hilfe

    private void ablageOeffnen() {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(Ablage.ordner());
            } else {
                status.setzeMeldung("Ablage: " + Ablage.ordner());
            }
        } catch (IOException | RuntimeException x) {
            Protokoll.fehler("Ablageordner nicht geöffnet", x);
        }
    }

    // ------------------------------------------------------------------ Ende

    /** Sichert Einstellungen und schließt die Sitzung; mehrfacher Aufruf ist unschädlich. */
    public void beenden() {
        if (!beendet.compareAndSet(false, true)) {
            return;
        }
        try {
            dock.merken(einstellungen);
            List<String> offen = new ArrayList<>();
            for (Modul m : module.values()) {
                if (m != start && dock.istOffen(m.kennung())) {
                    offen.add(m.kennung());
                }
            }
            einstellungen.setze(MODULE_OFFEN, String.join(",", offen));
            Ansicht vorn = dock.vorne(Zone.MITTE);
            einstellungen.setze(MODUL_VORN, vorn == null ? start.kennung() : vorn.kennung());
            einstellungen.setzeWahr(PROTOKOLL_OFFEN, dock.istOffen(PROTOKOLL));
            einstellungen.setze("thema", Thema.aktuell().schluessel());
            if (frame.getWidth() > 0 && !Fensterzustand.maximiert(frame)) {
                // maximiert bleibt die gemerkte Größe die zum Wiederherstellen
                einstellungen.setzeGanz("fenster.breite", frame.getWidth());
                einstellungen.setzeGanz("fenster.hoehe", frame.getHeight());
            }
            einstellungen.speichern();
        } catch (IOException | RuntimeException x) {
            System.err.println("Einstellungen nicht gespeichert: " + x.getMessage());
        }
        for (Modul m : module.values()) {
            try {
                m.beenden();
            } catch (RuntimeException | LinkageError x) {
                System.err.println("Modul " + m.kennung() + " nicht sauber beendet: " + x.getMessage());
            }
        }
        if (sitzung != null) {
            sitzung.nichtMehrBeobachten(fadenBeobachter);
        }
        verbindungen.beenden();
        if (tasten != null) {
            tasten.abmelden();
        }
        if (palette != null && SwingUtilities.isEventDispatchThread()) {
            palette.dispose();
        }
    }

    // ------------------------------------------------------------------ Zugriff (Prüfklassen)

    public FFrame frame() {
        return frame;
    }

    public Dock dock() {
        return dock;
    }

    public Befehle befehle() {
        return befehle;
    }

    public Modulleiste modulleiste() {
        return modulleiste;
    }

    public Befehlsleiste befehlsleiste() {
        return leiste;
    }

    public Statuszeile statuszeile() {
        return status;
    }

    public StartModul start() {
        return start;
    }

    public ProtokollAnsicht protokollAnsicht() {
        return protokoll;
    }

    public Menueleiste menue() {
        return menue;
    }

    public Sitzung sitzung() {
        return sitzung;
    }

    /** Der Tasten-Verteiler ({@code null} ohne Bildschirm). */
    public Tasten tastenVerteiler() {
        return tasten;
    }

    /** Alle Tasten der Befehle, z. B. für die Prüfung auf Doppelte. */
    public List<String> tasten() {
        List<String> l = new ArrayList<>();
        for (Befehl b : befehle.alle()) {
            if (b.taste != null) {
                l.add(b.taste);
            }
        }
        return l;
    }
}
