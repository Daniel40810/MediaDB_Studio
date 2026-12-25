"""E06 „Die Textdatei“ – das Drehbuch."""
from helfer import *
B=Buch('e06'); F=B.F
t0=B.anfang('E06','Die Textdatei','Vorschlag  ·  Anlegen  ·  Filme  ·  Nur lesen')
F.platte(0,'start'); F.mz=[(-2,-1,(620,560))]
EDITOR=(768,456,1.12)                                  # der ganze Editor
OBEN=(768,372,1.42)                                    # Kopfzeilen und Kurzbeschreibung
FORM=(768,440,1.3)                                     # Formular eines Films
BLATT=(1130,576,1.5)                                   # das Blatt rechts in der Bibliothek
def weg(t,x,y,d=.5): F.mz.append((t,t+d,(x,y)))
def feld(z,ort,name,bps=9):
    """Ins Feld klicken und tippen; liefert das Ende."""
    F.klick(z,ort,.4,.3); return F.reihe(z+.12,name,bps)
# ---- 1 der Vorschlag
t=t0-.1; F.kapitel(t0,'Vorschlag'); B.klicke(t+.15,'bibliothek',.5,.3); B.waehle('tabelle',t+1.0,t+1.55,t+1.8)
t=t+2.0; e=F.sprich(t,'s10'); B.klicke(t+1.75,'anlegen_auf',.7,.25); F.platte(t+2.1,'editor',fade=.25); F.kamera(t+1.8,1.0,*EDITOR); weg(t+2.4,1235,560)
t=e+.45; e=F.sprich(t,'s11'); F.kamera(t-.35,1.0,*OBEN); F.heb(t+.5,e+.2,'koepfe',5,.35)
t=e+.55; e=F.sprich(t,'s12'); B.klicke(t+.35,'kopf_dazu',.6,.3); z=feld(t+1.15,'feld_name','name',12); z=feld(z+.25,'feld_wert','wert',20); z=feld(z+.35,'feld_kurz','kurz',18)
# ---- 2 Rohtext und anlegen
z=max(e,z)+.6; B.klicke(z,'rohtext',.7,.35); t=z+.35; F.kapitel(t,'Anlegen'); e=F.sprich(t,'s13'); weg(t+.3,1000,560); F.heb(t+.6,e+.3,[305,188,700,176],4,.35)
t=e+.6; e=F.sprich(t,'s14',x=1060); F.kamera(t-.3,.9,*EDITOR); B.klicke(t+.55,'anlegen',.8,.4); weg(t+1.2,900,700); F.kamera(t+1.0,1.0,886,500,1.18); F.heb(t+1.75,t+3.0,[242,797,360,22],3,.35)
z=max(e,t+3.1)+.1; F.kamera(z-.2,.9,*BLATT); F.maus(z,'rollen_hier',.5); z=F.reihe(z+.55,'rollen',danach='blatt_unten',fade=0)
t=z-.55; e=F.sprich(t,'s15'); F.heb(z+.05,t+2.35,'textdatei',4,.35); F.maus(t+2.7,'aendern',.6); F.heb(t+2.6,e+.25,'aendern',4,.35)
# ---- 3 Filme
z=e+.8; F.kamera(z-.6,.9,760,430,1.1); B.waehle('filme',z,z+.6,z+.9); t=z+1.0; F.kapitel(t,'Filme'); e=F.sprich(t,'s20'); B.klicke(t+.95,'marken',.6,.35); F.kamera(t+.9,.9,*BLATT); weg(t+1.4,900,700); F.heb(t+1.75,e+.35,'markenliste',4,.35)
z=e+.75; B.klicke(z,'film_text',.6,.25); F.platte(z+.35,'film_editor',fade=.25); F.kamera(z+.1,1.0,*FORM); t=z+.55; e=F.sprich(t,'s21'); F.maus(t+.1,'rollen_kapitel_hier',.4); z=F.reihe(t+.5,'rollen_kapitel',danach='kapitel',fade=0); F.heb(z+.02,z+1.0,'kapitel',5,.35); z=F.reihe(z+1.15,'rollen_text',danach='gesprochen',fade=0); F.heb(z+.02,z+1.5,'gesprochen',5,.35)
# ---- 4 nur lesen
z=max(e,z+1.5)+.35; F.kapitel(z,'Nur lesen'); F.kamera(z-.3,.9,768,386,1.12); e=F.sprich(z,'s30',x=900); F.kamera(z+1.9,.7,768,478,1.12); weg(z+.2,1250,560); F.heb(z+.6,z+1.85,[286,93,870,22],3,.35); F.maus(z+2.3,'kopie',.6); F.heb(z+2.1,e+.4,'kopie',4,.35)
z=e+.75; B.klicke(z,'zu',.5,.35); p1=z+.75; F.kamera(p1-.65,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Formular',),'für Kopfzeilen, Kapitel, Abschnitte'),(('Rohtext',),'zeigt die Datei, wie sie ist'),(('MEDIEN',),'hier liegen deine Textdateien')],'E07  ·  Bilder und Dokumente')
BESCHREIBUNG=dict(titel='Die Textdatei',staffel='2 - Arbeiten',stand='MediaDB_Studio 0.14.5',erstellt='2026-12-25',
 schlagworte=['Textdatei','Editor','Formular','Rohtext','Kopfzeile','Schlagworte','Kurzbeschreibung','Kapitel','Gesprochener Text','Sprungmarken','Quelle','MEDIEN','Kopie','UTL_FILE'],
 kurz=['Das Video gibt einem Foto eine Textdatei: aus dem Vorschlag des Studios, mit Schlagworten und einer Kurzbeschreibung.','Danach zeigt ein Film, wie aus der Textdatei Sprungmarken werden, und was bei einer Quelle zum Lesen anders ist.'],
 schritte=['In der Bibliothek das Medium wählen und auf „Textdatei anlegen …“ klicken. Hat es schon eine, heißt der Knopf „Textdatei …“.','Der Vorschlag enthält Titel, Art und die eigenen Spalten. MEDIUM nennt die Kennung und liegt fest.','„Kopfzeile hinzufügen“: links den Namen, rechts den Wert eintragen, etwa SCHLAGWORTE, getrennt durch Komma.','„Kapitel hinzufügen“ trägt für einen Film Zeit (0:42) und Titel ein. Darunter stehen die Abschnitte wie die Kurzbeschreibung.','„Rohtext“ zeigt den Text der Datei und lässt sich ebenso bearbeiten.','„Anlegen“ schreibt die Datei in den Ordner der Quelle MEDIEN und lädt das Medium daraus neu. Später heißt der Knopf „Speichern“.','Danach kommen Kern und eigene Spalten aus der Datei. „Ändern …“ öffnet deshalb den Editor.','Bei Filmen werden aus den Abschnitten KAPITEL und GESPROCHENER TEXT die Sprungmarken. Jede Zeile beginnt mit der Zeit.','Liegt die Textdatei in einer Quelle, die nur gelesen wird, ist der Editor gesperrt. „Kopie nach MEDIEN“ legt eine Kopie an und hängt das Medium an sie.'],
 tasten=[('Alt+3','Bibliothek öffnen')],
 siehe=['E03 Suchen','E05 Medien anlegen','E08 Abgleich'],
 nachweise=schluss('MediaDB_Studio 0.14.5')+['Das Anlegen ist nachgespielt: Der Mitschnitt liest nur. In der Datenbank und im Ordner der Quelle MEDIEN ist beim Dreh nichts','entstanden. Das Foto ist für den Film gemalt.'])
if __name__=='__main__': B.zeig(p1)
