"""E08 „Abgleich“ – das Drehbuch."""
from helfer import *
B=Buch('e08'); F=B.F
t0=B.anfang('E08','Abgleich','Abgleichen  ·  Befunde  ·  Auffrischen  ·  Gründlich')
F.platte(0,'start'); F.mz=[(-2,-1,(700,600))]
BLATT=(860,452,1.12)                                   # das ganze Blatt
OBEN=(806,404,1.3)                                     # Pillen, Schalter und die ersten Zeilen
LISTE=(872,504,1.2)                                    # Schalter und Liste
def weg(t,x,y,d=.5): F.mz.append((t,t+d,(x,y)))
# ---- 1 Abgleichen
t=t0-.1; F.kapitel(t0,'Abgleichen'); B.klicke(t+.35,'modul',.6,.3); F.kamera(t+.5,1.1,*BLATT); e=F.sprich(t,'s10'); F.heb(t+1.55,t+2.55,'quellen',4,.35); B.klicke(t+3.2,'abgleichen',.8,.35); weg(t+3.7,1180,640)
t=max(e,t+3.3)+.5; e=F.sprich(t,'s11',x=1330); F.heb(t+.2,e+.35,[240,797,340,20],4,.4)
t=e+.8; e=F.sprich(t,'s13'); B.klicke(t+.9,'zuordnen',.8,.2); F.kamera(t+.3,1.0,*OBEN); z=e+.55; F.klick(z,None); F.platte(z+.1,'zuordnen_zu',fade=.2)
# ---- 2 Befunde
z=z+.75; F.kapitel(z,'Befunde'); B.waehle('foto',z,z+.6,z+.9); B.klicke(z+2.05,'abgleichen2',.7,.35); F.kamera(z+2.2,1.0,*OBEN); weg(z+2.5,1240,330)
t=z+2.5; e=F.sprich(t,'s12'); F.heb(t+1.3,t+2.25,'pille_F',4,.4); F.heb(t+2.25,t+3.3,'pille_G',4,.4); F.heb(t+3.3,e+.45,'pille_N',4,.4)
t=e+1.0; e=F.sprich(t,'s20'); F.kamera(t-.35,.9,*LISTE); F.heb(t+.2,t+1.75,'zeile_neu',2,.4); B.klicke(t+3.2,'abgewaehlt',.8,.25)
# ---- 3 laden und auffrischen
z=max(e,t+4.1)+.7; F.kapitel(z,'Auffrischen'); t=z; e=F.sprich(t,'s21'); B.klicke(t+.75,'laden',.7,.4); weg(t+1.2,1100,420); F.heb(t+1.45,e+.6,'zeile_geladen',2,.4)
t=e+1.15; e=F.sprich(t,'s22'); F.heb(t+.1,t+1.0,'zeile_geaendert',2,.35); B.klicke(t+1.5,'auffrischen',.7,.4); weg(t+2.0,1100,420); F.heb(t+2.15,e+.6,'zeile_aufgefrischt',2,.4)
t=e+1.15; e=F.sprich(t,'s23'); B.klicke(t+.9,'moewen',.7,.25); B.klicke(t+2.25,'zeigen',.7,.35); F.platte(t+2.75,'bibliothek',fade=.2); F.kamera(t+2.3,1.0,*BLATT); weg(t+3.0,700,640); F.heb(t+3.6,e+.4,'medium',2,.35)
# ---- 4 gründlich
z=e+1.2; B.klicke(z,'zurueck',.7,.3); F.kapitel(z+.1,'Gründlich'); t=z+.25; e=F.sprich(t,'s30'); F.kamera(z+.2,.9,*BLATT); B.klicke(t+.95,'gruendlich',.6,.2); B.klicke(t+2.2,'abgleichen3',.8,.35); F.kamera(t+2.4,.9,*LISTE); weg(t+2.8,1150,500); F.heb(t+3.1,e+1.3,'zeile_strandkorb',2,.4)
p1=e+1.7; F.kamera(p1-.35,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Fehlt',),'zeigt das Studio nur, es löscht nichts'),(('●',),'ist gewählt, ein Klick wechselt'),(('Gründlich',),'vergleicht auch den Inhalt')],'E09  ·  Umlagern')
BESCHREIBUNG=dict(titel='Abgleich',staffel='3 - Vertiefen',stand='MediaDB_Studio 0.14.7',erstellt='2026-12-25',
 schlagworte=['Abgleich','Abgleichen','Quelle','Ordner','Befund','Fehlt','Geändert','Neu','Hinweis','Unverändert','Neue laden','Auffrischen','Gründlich','SHA-256','Prüfsumme','Adressen prüfen','Quelle zuordnen'],
 kurz=['Das Video vergleicht die Ordner der Quellen mit der Datenbank: zuerst die Erklärvideos, bei denen alles unverändert ist, dann Fotos mit Unterschieden.','Neue Dateien werden geladen, eine geänderte wird aufgefrischt, und „Gründlich“ findet eine Änderung bei gleicher Größe.'],
 schritte=['Im Modul Abgleich oben die Mediatabelle wählen. „Quelle“ grenzt auf einen Ordner ein, sonst gelten alle Quellen der Tabelle.','„Abgleichen“ sichtet die Ordner und prüft jeden Verweis der Datenbank. Unten steht das Ergebnis in einem Satz.','Die Pillen „Fehlt“, „Geändert“, „Neu“, „Hinweise“ und „Unverändert“ zählen die Befunde und filtern die Liste.','In der ersten Spalte ist ● gewählt und ○ nicht gewählt. Ein Klick oder die Leertaste wechselt.','„Neue laden“ lädt gewählte Textdateien und legt zu gewählten Mediendateien je ein Medium mit einem Verweis an.','„Geänderte auffrischen“ liest bei Mediendateien Größe, Prüfsumme (SHA-256) und Eigenschaften neu und lädt geänderte Textdateien neu.','Fehlt eine Datei, bleibt das Medium in der Datenbank. „In der Bibliothek zeigen“ führt dorthin.','„Gründlich“ einschalten und noch einmal abgleichen: Das liest jede Datei ganz und vergleicht den Inhalt, dauert bei großen Filmen also länger.','„Quelle zuordnen“ nimmt einen weiteren Ordner dazu, „Adressen prüfen“ fragt die Adressen im Netz ab.'],
 tasten=[('Leertaste','Zeile wählen oder abwählen')],
 siehe=['E05 Medien anlegen','E06 Die Textdatei','E09 Umlagern'],
 nachweise=[z.split(' Zu sehen sind')[0] for z in schluss('MediaDB_Studio 0.14.7')]+['Der Mitschnitt liest nur, deshalb ist der Abgleich nachgespielt. Bei den Erklärvideos zeigt er die Befunde des echten Laufs vom','25.12.2026. Die Fotos und ihr Ordner sind für den Film gemacht, in der Datenbank gibt es sie nicht.'])
if __name__=='__main__': B.zeig(p1)
