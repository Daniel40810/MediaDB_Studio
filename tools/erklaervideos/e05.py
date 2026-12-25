"""E05 „Medien anlegen“ – das Drehbuch."""
from helfer import *
B=Buch('e05'); F=B.F
t0=B.anfang('E05','Medien anlegen','Einlagern  ·  Verweisen  ·  Adresse  ·  Pflegen')
F.platte(0,'start'); F.mz=[(-2,-1,(620,560))]
MASKE=(768,440,1.12)                                   # die ganze Maske
OBEN=(700,290,1.5)                                     # Weg, Inhalt, Kennung und Titel
UNTEN=(700,560,1.5)                                    # eigene Spalten und „Anlegen“
WAHL=(768,500,1.25)                                    # die Dateiauswahl
def weg(t,x,y,d=.5): F.mz.append((t,t+d,(x,y)))
def feld(z,ort,name,bps=9):
    """Ins Feld klicken und tippen; liefert das Ende."""
    F.klick(z,ort,.4,.3); return F.reihe(z+.12,name,bps)
# ---- 1 Einlagern
t=t0-.1; F.kapitel(t0,'Einlagern'); e=F.sprich(t,'s10'); B.klicke(t+.35,'bibliothek',.6,.3); B.waehle('tabelle',t+1.35,t+2.0,t+2.3); B.klicke(t+3.4,'neu',.7,.25); F.platte(t+3.75,'neu_maske',fade=.25); F.kamera(t+3.4,1.0,*MASKE); weg(t+3.9,1120,300)
t=max(e,t+3.9)+.5; e=F.sprich(t,'s11'); F.heb(t+.2,t+1.5,[457,146,488,36],5,.35); B.klicke(t+2.1,'waehlen',.6,.25); F.platte(t+2.4,'dateiwahl',fade=.25); F.kamera(t+2.2,.9,*WAHL)
z=t+3.5; B.klicke(z,'leuchtturm',.6,.3); z+=1.5; B.klicke(z,'oeffnen',.6,.3); F.kamera(z+.05,.9,*OBEN)
t=max(e,z+.5)+.3; e=F.sprich(t,'s12'); F.heb(t+.1,t+1.7,[450,326,710,64],3,.35); z=feld(t+2.1,'feld_titel','titel',13)
t=max(e,z)+.5; e=F.sprich(t,'s13'); F.kamera(t-.4,1.0,*UNTEN); z=feld(t+.55,'feld_ort','ort',13); B.waehle('stimmung',z+.55,z+1.15,z+1.45); z=max(e-.3,z+2.15); B.klicke(z,'anlegen',.6,.4); F.kamera(z+.15,1.0,886,480,1.18)
t=max(e,z+.5)+.3; e=F.sprich(t,'s14'); weg(t,900,640); F.heb(t+.3,t+1.5,'zeile_1',3,.35); F.heb(t+1.6,e+.35,'vorschau',4,.35)
# ---- 2 Verweisen
z=e+.7; B.klicke(z,'neu2',.6,.25); F.platte(z+.35,'neu2_maske',fade=.25); F.kamera(z+.05,1.0,*OBEN); t=z+.5; F.kapitel(t,'Verweisen'); e=F.sprich(t,'s20'); B.klicke(t+1.05,'verweisen',.6,.3); F.heb(t+2.1,e+.1,[455,234,480,23],3,.35)
t=e+.4; e=F.sprich(t,'s21'); F.heb(t+.2,t+1.25,'quelle',4,.35); z=feld(t+1.55,'feld_name','dateiname',14); F.taste(z+.1,z+.9,'Eingabe'); F.platte(z+.3,'vorschlag',fade=.2); z=feld(z+1.15,'feld_titel','titel2',14)
z=max(e,z)+.35; F.kamera(z-.75,.85,*UNTEN); B.klicke(z,'anlegen2',.6,.4); F.kamera(z+.15,1.0,886,480,1.18); weg(z+.7,900,640); F.heb(z+.9,z+2.0,'zeile_2',3,.35)
# ---- 3 Adresse
t=z+2.3; F.kapitel(t,'Adresse'); e=F.sprich(t,'s30'); B.klicke(t+.5,'medium',.6,.3); B.klicke(t+1.5,'fassungen',.6,.3); F.kamera(t+1.3,.9,1120,520,1.45); B.klicke(t+2.75,'dazu',.6,.25); F.platte(t+3.1,'dazu_maske',fade=.25); F.kamera(t+2.65,.8,768,400,1.4)
z=max(e-.2,t+3.9); B.klicke(z,'adresse',.5,.3); z=feld(z+.8,'feld_url','url',22); z=feld(z+.3,'feld_bezeichnung','bezeichnung',10); z+=.6; B.klicke(z,'hinzufuegen',.5,.4); F.kamera(z+.15,.9,1120,560,1.55)
t=z+.75; e=F.sprich(t,'s31'); weg(t,900,700); F.heb(t+.3,e+.2,'fassungsliste',4,.4)
# ---- 4 Pflegen
z=e+.75; F.kapitel(z-.1,'Pflegen'); F.kamera(z-.5,.9,900,440,1.15); e=F.sprich(z,'s40'); B.klicke(z+.6,'aendern',.6,.25); F.platte(z+.95,'aendern_maske',fade=.25); weg(z+1.1,1130,560); z=max(e+.45,z+2.5); B.klicke(z,'zu',.55,.3)
t=z+.45; e=F.sprich(t,'s41'); B.klicke(t+.55,'loeschen',.55,.25); F.platte(t+.85,'frage',fade=.25); F.kamera(t+.75,.9,760,560,1.7); weg(t+1.1,1020,760); F.heb(t+1.4,e+.15,'frage_text',7,.35); z=e+.5; B.klicke(z,'nein',.55,.3)
p1=z+.9; F.kamera(p1-.6,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Alt','3'),'öffnet die Bibliothek'),(('Einlagern',),'kopiert den Inhalt in die Datenbank'),(('Verweis',),'lässt die Datei in ihrem Ordner')],'E06  ·  Die Textdatei')
BESCHREIBUNG=dict(titel='Medien anlegen',staffel='2 - Arbeiten',stand='MediaDB_Studio 0.14.4',erstellt='2026-12-25',
 schlagworte=['Medium','Bibliothek','Einlagern','BLOB','Verweis','BFILE','Quelle','Adresse','URL','Fassung','Hauptfassung','Eigene Spalten','Vorschaubild','Ändern','Löschen','MDB_MEDIEN'],
 kurz=['Das Video legt zwei Medien in der Mediatabelle FOTO an: eines eingelagert, eines als Verweis auf eine Datei.','Das erste bekommt eine Adresse im Netz als zweite Fassung. Zum Schluss geht es ums Ändern und Löschen.'],
 schritte=['„Bibliothek“ öffnen, oben die Mediatabelle wählen und auf „Neu …“ klicken.','Den Weg wählen. „Datei einlagern“: mit „Wählen …“ eine Datei von diesem Rechner nehmen. Ihr Inhalt kommt in die Datenbank. Ab 100 MB fragt das Studio vorher nach.','Kennung und Titel stehen als Vorschlag da und lassen sich ändern. Die Kennung gibt es in jeder Mediatabelle nur einmal. „Art: nach der Datei“ richtet sich nach der Endung.','Auf Wunsch Dauer, Sprache, Schlagworte und die eigenen Spalten ausfüllen, dann „Anlegen“.','„Datei verweisen“: Quelle und Dateiname nennen. Die Datei bleibt in ihrem Ordner; die Datenbank liest sie dort. „Wählen …“ öffnet den Ordner der Quelle.','„Adresse“: ein Verweis auf eine Datei im Netz, mit http:// oder https://.','„Ohne Inhalt“ legt nur den Eintrag an. Fassungen kommen dann später dazu.','Weitere Fassungen: das Medium wählen, Blatt „Fassungen“, „Fassung hinzufügen …“. „Zur Hauptfassung“ macht eine andere zur Hauptfassung.','„Ändern …“ öffnet Kern und eigene Spalten. Hat das Medium eine Textdatei, öffnet sich der Editor dafür.','„Löschen …“ fragt nach. Mit dem Medium gehen seine Fassungen und Marken, auch eingelagerte Inhalte. Dateien in den Ordnern bleiben.'],
 tasten=[('Alt+3','Bibliothek öffnen'),('Eingabe','im Feld für den Dateinamen: Kennung und Titel vorschlagen')],
 siehe=['E04 Mediatabelle anlegen','E06 Die Textdatei','E09 Umlagern'],
 nachweise=[z for z in schluss('MediaDB_Studio 0.14.4') if z]+['Das Anlegen ist nachgespielt: Der Mitschnitt liest nur, in der Datenbank ist beim Dreh nichts entstanden. Größe, Prüfsumme und','Eigenschaften der Bilder sind echt. Die drei Bilder sind für den Film gemalt, die Adresse im Netz ist ein Beispiel.','Die Dateiauswahl ist unter Linux aufgenommen; unter Windows stehen dort die eigenen Laufwerke.'])
if __name__=='__main__': B.zeig(p1)
