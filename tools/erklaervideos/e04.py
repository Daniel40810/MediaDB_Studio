"""E04 „Mediatabelle anlegen“ – das Drehbuch."""
from helfer import *
B=Buch('e04'); F=B.F
t0=B.anfang('E04','Mediatabelle anlegen','Name und Titel  ·  Eigene Spalten  ·  Vorschau  ·  Anlegen')
F.platte(0,'start'); F.mz=[(-2,-1,(620,560))]
DIALOG=(768,489,1.15)                                  # der ganze Assistent
OBEN=(640,330,1.55)                                    # seine Felder im ersten Schritt
MASKE=(768,531,1.3)                                    # Liste und Maske der Spalten
def weg(t,x,y,d=.5): F.mz.append((t,t+d,(x,y)))
def feld(z,ort,name,bps=9):
    """Ins Feld klicken und tippen; liefert das Ende."""
    F.klick(z,ort,.4,.3); return F.reihe(z+.12,name,bps)
# ---- 1 Name und Titel
t=t0-.1; F.kapitel(t0,'Name und Titel'); e=F.sprich(t,'s10'); B.klicke(t+.75,'tabellen',.7,.3); B.klicke(t+2.45,'neu',.8,.25); F.platte(t+2.8,'assistent',fade=.25); F.kamera(t+2.6,1.0,*DIALOG); weg(t+3.1,1130,470)
t=e+.5; e=F.sprich(t,'s11'); F.kamera(t-.3,1.0,*OBEN); z=feld(t+.35,'feld_name','name'); z=feld(z+.3,'feld_titel','titel'); z=feld(z+.35,'feld_beschreibung','beschreibung',16)
z=max(z,e)+.35; F.kamera(z-.5,.9,*DIALOG); B.klicke(z,'weiter_1',.6,.3)
# ---- 2 eigene Spalten
t=z+.7; F.kapitel(t,'Eigene Spalten'); e=F.sprich(t,'s20'); weg(t+.2,1060,420)
t=e+.5; e=F.sprich(t,'s21'); F.kamera(t-.4,1.0,*MASKE); z=feld(t+.6,'maske_name','ort_name'); z=feld(z+.3,'maske_titel','ort_titel'); z=feld(z+.3,'maske_laenge','ort_laenge'); z=max(z+.35,e-.1); B.klicke(z,'ort',.5,.3)
z=feld(z+.95,'maske_name','stimmung_name',13); z=feld(z+.25,'maske_titel','stimmung_titel',13)
t=z-.1; e=F.sprich(t,'s22'); B.waehle('art',t+.75,t+1.35,t+1.65); z=feld(t+2.35,'maske_auswahl','werte',15); z=max(z,e)+.35; B.klicke(z,'stimmung',.5,.3); weg(z+.4,1000,440); F.heb(z+.5,z+1.7,'spalten',-2,.3)
# ---- 3 Vorschau
z=z+2.1; F.kamera(z-.7,.9,*DIALOG); B.klicke(z,'weiter_2',.6,.3); t=z+.55; F.kapitel(t,'Vorschau'); e=F.sprich(t,'s30'); F.maus(t+.1,'rollen_hier',.5); z=F.reihe(t+.8,'rollen',danach='vorschau_unten',fade=0); F.heb(z+.1,z+1.7,'eigene_zeilen',3,.35)
# ---- 4 Anlegen
z=max(e,z+1.8)+.3; B.klicke(z,'weiter_3',.7,.3); t=z+.55; F.kapitel(t,'Anlegen'); e=F.sprich(t,'s40'); F.kamera(t-.5,.9,676,489,1.15); weg(t+.2,1000,520); F.heb(t+.3,t+1.7,'zusammenfassung',5,.35); F.heb(t+1.85,e+.1,'schliessen',4,.35)
t=e+.6; e=F.sprich(t,'s41'); B.klicke(t+.35,'anlegen',.7,.3); weg(t+.8,1000,560); F.heb(t+1.2,e+.1,'ergebnis',5,.35)
z=e+.45; B.klicke(z,'fertig',.6,.3); F.kamera(z+.1,1.0,790,440,1.08)
t=z+.8; e=F.sprich(t,'s42'); B.klicke(t+.5,'foto',.6,.3); weg(t+1.0,1130,590); F.heb(t+2.5,e+.3,'spalte_dazu',4,.35)
p1=e+1.0; F.kamera(p1-.5,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Alt','2'),'öffnet die Mediatabellen'),(('Entwurf',),'bleibt in der Liste, bis er angelegt ist'),(('Spalten',),'kommen auch später noch dazu')],'E05  ·  Medien anlegen')
BESCHREIBUNG=dict(titel='Mediatabelle anlegen',staffel='2 - Arbeiten',stand='MediaDB_Studio 0.14.3',erstellt='2026-12-25',
 schlagworte=['Mediatabelle','Assistent','Entwurf','Eigene Spalten','Auswahl','DDL','Vorschau','Anlegen','MDB_TABELLEN','Tabellen','Sichten','Trigger'],
 kurz=['Das Video legt mit dem Assistenten die Mediatabelle FOTO an: Name und Titel, zwei eigene Spalten,','die Vorschau der Anweisungen und das Anlegen.'],
 schritte=['„Mediatabellen“ öffnen und auf „Neu …“ klicken.','Name (höchstens 20 Zeichen aus A–Z, 0–9 und _), Titel und auf Wunsch eine Beschreibung eintragen, dann „Weiter“. Damit steht der Entwurf im Katalog, und der Name liegt fest.','Eigene Spalten eintragen: Name, Titel, Art (Text, Zahl, Datum, Ja/Nein, Auswahl), dazu die Länge oder die Werte der Auswahl, getrennt durch |. „Übernehmen“ nimmt die Spalte in die Liste, „Nach oben“ und „Nach unten“ ordnen sie.','„Weiter“ zeigt die Vorschau: jede Anweisung, die ausgeführt wird.','„Weiter“ und „Anlegen“. Es entstehen drei Tabellen, zwei Sichten, drei Sequenzen und die Trigger, dazu die Indizes für die Suche.','Wer vorher schließt, findet den Entwurf in der Liste und setzt ihn mit „Fortsetzen …“ fort.','Später kommen mit „Spalte hinzufügen …“ weitere Spalten dazu. Pflicht können sie nur sein, solange die Mediatabelle leer ist.'],
 tasten=[('Alt+2','Mediatabellen öffnen')],
 siehe=['E01 Rundgang','E05 Medien anlegen'],
 nachweise=schluss('MediaDB_Studio 0.14.3')+['Das Anlegen ist nachgespielt: Der Mitschnitt liest nur. Die Anweisungen in der Vorschau sind die der Mediatabelle ERKLAERVIDEO,','mit Namen, Titel und eigenen Spalten von FOTO. In der Datenbank ist beim Dreh nichts entstanden.'])
if __name__=='__main__': B.zeig(p1)
