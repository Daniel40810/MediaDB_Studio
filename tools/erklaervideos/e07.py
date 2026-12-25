"""E07 „Bilder und Dokumente“ – das Drehbuch."""
from helfer import *
B=Buch('e07'); F=B.F
t0=B.anfang('E07','Bilder und Dokumente','Bild  ·  PDF  ·  CSV und XML  ·  Speichern')
F.platte(0,'start'); F.mz=[(-2,-1,(700,600))]
BIB=(700,430,1.14)                                     # Bibliothek mit Liste und Blatt
BILD=(875,475,1.14)                                    # Leiste und Bildfläche
PDF=(800,532,1.3)                                      # Leiste und Seite
LINKS=(640,532,1.3)                                    # Tabelle und Baum, linker Teil
def weg(t,x,y,d=.5): F.mz.append((t,t+d,(x,y)))
def doppelt(z,n,d=.6,fade=.3):
    """Doppelklick bei z auf NAME."""
    B.klicke(z,n,d,fade); F.klick(z+.2); F.pl=[p for p in F.pl if not(p[1]==n and p[0]>z)]; F.platte(z+.3,n,fade=fade)
# ---- 1 Bild
t=t0-.1; F.kapitel(t0,'Bild'); F.kamera(t-.2,1.2,*BIB); e=F.sprich(t,'s10'); doppelt(t+1.55,'foto',.8); F.kamera(t+1.9,1.0,*BILD); weg(t+2.3,1230,700)
t=e+.75; e=F.sprich(t,'s11'); z=B.rolle('zoom',t+.35); z=B.zug('schieben',max(z+.75,t+2.3),40/30)
t=max(e,z)+.75; e=F.sprich(t,'s12'); B.klicke(t+.75,'einpassen',.7,.4)
# ---- 2 PDF
z=e+.95; F.kamera(z-.3,.9,*BIB); B.klicke(z,'bib1',.6,.3); B.waehle('kueste',z+.95,z+1.55,z+1.85); doppelt(z+2.85,'pdf',.6); F.kamera(z+3.0,1.0,*PDF)
t=z+2.95; F.kapitel(z+.4,'PDF'); e=F.sprich(t,'s20'); q=t+1.5; B.klicke(q,'blatt2',.7,.25); B.klicke(q+1.3,'blatt3',.2,.25); B.klicke(q+2.6,'blatt4',.2,.25)
t=max(e,q+2.6)+1.0; e=F.sprich(t,'s21'); F.klick(t+.35,'suchfeld',.6,.3); z=F.reihe(t+.6,'wort',10,danach='treffer',fade=.25); F.heb(z+.15,z+1.15,[868,299,330,30],5,.35)
q=max(z+1.5,e+.1); B.klicke(q,'treffer2',.6,.2); B.klicke(q+1.2,'treffer3',.2,.25); B.klicke(q+2.4,'treffer4',.2,.2)
# ---- 3 CSV und XML
z=q+3.7; F.kamera(z-.35,.9,*BIB); B.klicke(z,'bib2',.6,.3); doppelt(z+1.0,'csv',.6); F.kamera(z+1.2,1.0,*LINKS)
t=z+1.15; F.kapitel(z+.2,'CSV und XML'); e=F.sprich(t,'s30'); B.klicke(t+3.1,'sortiert',.8,.3); B.klicke(t+4.35,'absteigend',.2,.3); weg(t+4.8,900,620)
t=max(e,t+4.6)+.5; e=F.sprich(t,'s31',x=1545); F.heb(t+.25,e+.7,[493,780,268,26],4,.4)
z=e+1.1; F.kamera(z-.35,.9,*BIB); B.klicke(z,'bib3',.6,.3); doppelt(z+1.0,'xml',.6); F.kamera(z+1.2,1.0,*LINKS); t=z+1.1; e=F.sprich(t,'s32'); weg(t+.7,900,620)
# ---- 4 Speichern
z=e+1.6; F.kapitel(z,'Speichern'); F.kamera(z-.5,.9,*GANZ); B.klicke(z,'heft',.7,.3); t=z+.45; e=F.sprich(t,'s40'); B.klicke(t+.95,'speichern',.8,.2); F.platte(t+1.2,'dialog',fade=.25); F.kamera(t+1.0,1.0,768,471,1.1)
q=max(e-.45,t+3.2); B.klicke(q,'sichern',.8,.35); F.kamera(q+.2,.9,560,576,1.5); weg(q+.5,900,560); F.heb(q+.95,q+3.0,[222,810,578,22],3,.4)
p1=q+3.2; F.kamera(p1-.35,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Strg','0'),'passt Bild und Seite ein'),(('F3',),'springt zum nächsten Treffer'),(('Strg','S'),'speichert die Fassung als Datei')],'E08  ·  Abgleich')
BESCHREIBUNG=dict(titel='Bilder und Dokumente',staffel='2 - Arbeiten',stand='MediaDB_Studio 0.14.6',erstellt='2026-12-25',
 schlagworte=['Betrachter','Bild','Foto','Zoom','Einpassen','PDF','Blättern','Suche','Treffer','CSV','Summe','Mittelwert','XML','Baum','Speichern unter','SHA-256'],
 kurz=['Das Video öffnet ein Foto, ein PDF, eine CSV-Datei und eine XML-Datei im Betrachter, ohne ein anderes Programm.','Danach holt „Speichern unter …“ das PDF aus der Datenbank wieder heraus und vergleicht die Prüfsumme mit dem Katalog.'],
 schritte=['In der Bibliothek ein Medium doppelt anklicken. Es öffnet sich im Betrachter in einem eigenen Reiter.','Bild: Das Mausrad zoomt um die Stelle unter dem Mauszeiger, Ziehen mit gedrückter Maustaste verschiebt den Ausschnitt.','„Einpassen“ zeigt das ganze Bild, „100 %“ jeden Bildpunkt.','PDF: Die Pfeile links in der Leiste blättern, „Breite“ füllt die Breite der Fläche.','Das Suchfeld zeigt, wie oft der Begriff vorkommt. Die Pfeile daneben springen von Treffer zu Treffer, auch über Seiten.','CSV: Ein Klick auf den Spaltenkopf sortiert, ein zweiter dreht die Folge um. Unten stehen je Zahlenspalte Summe (Σ) und Mittelwert (Ø).','XML: „Baum“ und „Klartext“ schalten die Ansicht um.','„Speichern unter …“ schreibt die Fassung als Datei. Darunter steht, ob die Prüfsumme (SHA-256) mit der im Katalog übereinstimmt.'],
 tasten=[('Alt+4','Betrachter öffnen'),('Strg+0','Einpassen'),('Strg+1','100 %'),('Strg+F','Im Dokument suchen'),('F3','Nächster Treffer'),('Umschalt+F3','Voriger Treffer'),('Bild↓ / Bild↑','Im PDF blättern'),('Strg+S','Speichern unter …'),('Strg+W','Reiter schließen')],
 siehe=['E02 Filme ansehen','E03 Suchen','E05 Medien anlegen','E08 Abgleich'],
 nachweise=[z.split(' Zu sehen sind')[0] for z in schluss('MediaDB_Studio 0.14.6')]+['Fotos, Heft, Liste und Rundweg sind für den Film gemacht. Die Medien dazu sind nachgespielt: In der Datenbank gibt es sie nicht.','Der Dialog zum Speichern ist unter Linux aufgenommen; unter Windows zeigt er deine Laufwerke und Ordner.'])
if __name__=='__main__': B.zeig(p1)
