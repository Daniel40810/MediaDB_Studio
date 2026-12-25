"""E10 „Dashboard“ – das Drehbuch."""
from helfer import *
B=Buch('e10'); F=B.F
t0=B.anfang('E10','Dashboard','Übersicht  ·  Bestand  ·  Speicher  ·  Läufe  ·  Zustand')
F.platte(0,'start'); F.mz=[(-2,-1,(700,600))]
BLATT=(874,452,1.14)                                   # der ganze Reiter
KACHELN=(868,392,1.15)                                 # Kopf und Kacheln der Übersicht
RECHTS=(1010,380,1.45)                                 # Ring und Speicherarten im Bestand
def weg(t,x,y,d=.5): F.mz.append((t,t+d,(x,y)))
def reiter(z,n):
    """Reiter NAME anklicken; danach steht sein Bild mit fertigen Zahlen."""
    B.klicke(z,n,.7,.25); F.platte(z+.35,n+'_ganz',fade=.25)
# ---- 1 Übersicht
t=t0-.1; F.kapitel(t0,'Übersicht'); B.klicke(t+.3,'modul',.6,.3); F.platte(t+.75,'uebersicht',fade=.25); F.kamera(t+.4,1.1,*KACHELN); e=F.sprich(t,'s10'); weg(t+.8,980,620)
for i,k in enumerate('BSLZ'): F.heb(t+1.25+i*.62,t+1.25+(i+1)*.62-.04,'kachel_'+k,3,.45)
# ---- 2 Bestand
z=e+.7; reiter(z,'bestand'); F.kapitel(z,'Bestand'); F.kamera(z-.1,1.0,*BLATT); weg(z+.6,980,600); t=z+.55; e=F.sprich(t,'s20',x=1435); F.heb(t+.65,t+1.25,'medien',3,.4); F.heb(t+1.3,t+2.0,'fassungen',3,.4); F.heb(t+2.1,e+.35,[224,700,640,118],3,.4)
t=e+.8; e=F.sprich(t,'s21'); F.kamera(t-.3,.9,*RECHTS); F.heb(t+.1,t+1.5,[1086,337,428,84],3,.35); B.klicke(t+2.1,'eingelagert',.7,.3); F.platte(t+2.5,'umlagern',fade=.25); F.kamera(t+2.2,1.0,*BLATT); weg(t+2.7,1130,600); F.heb(t+2.95,e+.7,'pille',4,.35)
# ---- 3 Speicher
z=e+1.1; F.klick(z,'zurueck',.7); F.platte(z-.15,'vor_zurueck'); F.platte(z+.1,'zurueck',fade=.3); F.platte(z+.35,'zurueck_ganz',fade=.2); reiter(z+1.0,'speicher'); F.kapitel(z+1.0,'Speicher'); weg(z+1.6,1120,610)
t=z+1.4; e=F.sprich(t,'s30'); F.heb(t+1.1,t+2.35,[222,308,640,200],3,.4); F.heb(t+2.45,e+.5,[876,308,640,228],3,.4)
t=e+.8; e=F.sprich(t,'s31'); F.heb(t+.1,e+.5,[222,540,1296,296],3,.4)
# ---- 4 Läufe und Zustand
z=e+1.0; reiter(z,'laeufe'); F.kapitel(z,'Läufe und Zustand'); weg(z+.6,1150,640); t=z+.45; e=F.sprich(t,'s40'); F.heb(t+.4,t+3.0,[222,312,1296,246],3,.4); F.heb(t+3.1,e+.5,[222,596,756,240],3,.4)
z=e+.95; reiter(z,'zustand'); weg(z+.6,1130,700); t=z+.45; e=F.sprich(t,'s50'); F.heb(t+.6,t+2.0,[222,342,1296,298],3,.35); F.heb(t+2.15,e+.4,[226,346,66,290],4,.45)
# ---- 5 Bericht
z=e+1.1; reiter(z,'uebersicht2'); F.kapitel(z,'Bericht'); F.kamera(z-.1,1.0,768,471,1.1); t=z+.35; e=F.sprich(t,'s60'); B.klicke(t+1.15,'bericht',.75,.15); F.platte(t+1.4,'dialog',fade=.25)
q=max(e+.5,t+3.3); B.klicke(q,'sichern',.8,.3); F.platte(q+.4,'gespeichert',fade=.2); F.kamera(q+.3,.9,440,600,1.5); weg(q+.5,800,560); F.heb(q+1.0,q+2.6,[4,840,310,20],3,.4)
p1=q+2.8; F.kamera(p1-.35,.8,*GANZ)
ABSPANN=B.ende(p1,[(('F5',),'liest die Zahlen neu'),(('Klick',),'führt zu dem, was dahinter steht'),(('Bericht',),'hält den Stand als Datei fest')],'E01  ·  Rundgang',kopf='NOCH EINMAL VON VORN')
BESCHREIBUNG=dict(titel='Dashboard',staffel='3 - Vertiefen',stand='MediaDB_Studio 0.14.9',erstellt='2026-12-25',
 schlagworte=['Dashboard','Übersicht','Bestand','Speicher','Läufe','Zustand','Kennzahl','Formate','Speicherart','Quelle','Laden','Abgleich','Umlagern','Bericht','Markdown'],
 kurz=['Das Video geht durch die fünf Bereiche des Dashboards: Übersicht, Bestand, Speicher, Läufe und Zustand.','Ein Klick auf eine Zahl führt zu den Medien dahinter, und der ganze Stand lässt sich als Bericht speichern.'],
 schritte=['Im Modul Dashboard zeigt die Übersicht vier Kacheln. Ein Klick auf eine Kachel öffnet ihren Reiter.','Bestand: Kennzahlen, Medien je Art, Fassungen je Speicherart, Formate und wie der Bestand gewachsen ist.','Ein Klick auf Kennzahlen, Balken und Ringe führt weiter, etwa zur Bibliothek, zur Suche oder zum Umlagern.','Speicher: links der Platz in der Datenbank, rechts der Platz in den Ordnern der Quellen. Darunter stehen die größten Fassungen.','Läufe: jedes Laden, Abgleichen und Umlagern mit Dauer und Ergebnis. Rechts steht der gewählte Lauf im Einzelnen.','Zustand: Schema, Quellen, Volltextsuche, Abgleich, Adressen, Eigenschaften und Prüfsummen. „Was offen ist“ nennt, was nachzuholen wäre.','„Bericht speichern …“ in der Übersicht schreibt alles in eine Markdown-Datei. Im Menü Dashboard lässt er sich auch kopieren.','Das Dashboard liest nur und ändert nichts. Neu gelesen wird beim Öffnen und mit F5.'],
 tasten=[('Alt+7','Dashboard öffnen'),('F5','Neu lesen')],
 siehe=['E01 Rundgang','E08 Abgleich','E09 Umlagern'],
 nachweise=[z.split(' Zu sehen sind')[0] for z in schluss('MediaDB_Studio 0.14.9')]+['Alle Zahlen sind echt, nachgespielt ist nichts. Der Dialog zum Speichern ist unter Linux aufgenommen; unter Windows zeigt er deine','Laufwerke und Ordner.'])
if __name__=='__main__': B.zeig(p1)
