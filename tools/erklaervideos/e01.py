"""E01 „Rundgang“ – das Drehbuch."""
from helfer import *
B=Buch('e01'); F=B.F
t0=B.anfang('E01','Rundgang','Verbinden  ·  Medien  ·  Finden  ·  Überblick')
F.platte(0,'start'); F.mz=[(-2,-1,(900,560))]
RECHTS=(874,520,1.16)                                  # alles rechts der Modulleiste
u=F.orte['umgebung']; F.orte['umgebung']=[u[0],u[1],u[2],min(u[3],828-u[1])]   # nur, was davon zu sehen ist
def weg(t,x=1180,y=690,d=.5): F.mz.append((t,t+d,(x,y)))
# ---- 1 Verbinden
t=t0-.1; F.kapitel(t0,'Verbinden'); e=F.sprich(t,'s10'); F.kamera(t-.1,1.0,520,280,1.5); B.klicke(t+1.2,'verbinden',.9,.3); F.platte(t+1.75,'profilwahl',fade=.2); F.kamera(t+1.6,.9,768,470,1.5); B.klicke(t+3.3,'anmelden',.9,.3); F.platte(t+3.9,'verbunden',fade=.4); F.kamera(t+3.6,1.0,*GANZ)
t=max(e,t+4.5)+.5; weg(t-.6); e=F.sprich(t,'s11'); F.heb(t+.3,t+2.3,'kennzahlen',5,.4); F.heb(t+2.6,e+.4,'umgebung',5,.4)
# ---- 2 Medien
t=e+.9; F.kapitel(t,'Medien'); e=F.sprich(t,'s20'); F.heb(t+.2,t+1.7,'leiste',4,.4); B.klicke(t+2.2,'tabellen',.7,.3); weg(t+2.8)
t=e+.7; e=F.sprich(t,'s21'); B.klicke(t+.4,'bibliothek',.6,.3); weg(t+.95,1230,470); F.kamera(t+1.5,1.2,1130,560,1.45)
t=e+.6; e=F.sprich(t,'s22'); B.klicke(t+.2,'fassungen',.55,.25); F.kamera(t+.5,1.1,1180,630,1.75); z=F.reihe(t+.9,'rollen',danach='fassungen_unten'); weg(t+.7,1500,560,.4); F.heb(z+.1,e+.5,'fassungsliste',4,.4)
# ---- 3 Finden
t=e+1.0; F.kapitel(t,'Finden'); F.kamera(t-.4,.8,*GANZ); e=F.sprich(t,'s30'); B.klicke(t+.4,'suche',.7,.25); F.maus(t+1.3,'suchfeld',.6,.35); F.kl.append(t+1.3); z=F.reihe(t+1.45,'suchwort',11); F.taste(z+.05,z+1.0,'Eingabe'); F.platte(z+.35,'treffer',fade=.3); F.kamera(z+.4,1.0,800,620,1.5)
t=max(e,z+1.7)+.4; F.heb(t-.9,t+.5,'stelle',3,.45); B.klicke(t+.35,'stelle',.8,.25); z=F.reihe(t+.7,'film',30); weg(t+.9,1500,820); F.kamera(t+.5,1.0,*RECHTS)
e=F.sprich(t+.8,'s31',oben=True)
# ---- 4 Überblick
t=max(e,z)+.7; F.kapitel(t,'Überblick'); F.kamera(t-.4,.8,*GANZ); e=F.sprich(t,'s40'); B.klicke(t+.4,'abgleich',.7,.3); weg(t+1.0); F.kamera(t+1.4,1.2,*RECHTS)
t=e+.7; F.kamera(t-.4,.8,*GANZ); e=F.sprich(t,'s41'); B.klicke(t+.35,'dashboard',.6,.3)
for d,n in((1.45,'bestand'),(2.15,'speicher'),(2.95,'zustand')): B.klicke(t+d,n,.45,.2)
weg(t+3.4)
t=max(e,t+3.6)+.7; B.klicke(t+.2,'protokoll',.7,.3); e=F.sprich(t+.75,'s50',oben=True); weg(t+.8,1180,560); F.kamera(t+.8,1.0,820,640,1.45); F.heb(t+1.6,e+.6,'mitschrift',4,.4)
p1=e+1.3; F.kamera(p1-.6,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Alt','1'),'bis Alt+7: die sieben Module'),(('Strg','K'),'findet jeden Befehl'),(('Strg','T'),'wechselt das Thema')],'E02  ·  Filme ansehen')
BESCHREIBUNG=dict(titel='Rundgang',staffel='1 - Einstieg',stand='MediaDB_Studio 0.14.3',erstellt='2026-12-25',
 schlagworte=['Rundgang','Verbinden','Profil','Startseite','Umgebungscheck','Mediatabelle','Bibliothek','Fassung','BLOB','BFILE','URL','Suche','Betrachter','Abgleich','Dashboard','Protokoll'],
 kurz=['Das Video verbindet MediaDB_Studio mit der Datenbank und führt einmal durch alle sieben Module.','Ein Treffer der Suche führt dabei direkt an die Stelle im Film.'],
 schritte=['Oben auf „Verbinden“ klicken, das Profil wählen und „Verbinden“ drücken. Ist kein Passwort gemerkt, fragt das Studio danach.','Die Startseite zeigt die Kennzahlen und den Umgebungscheck: Java, VLC, Schema, Quellen, Oracle Text und ORDX.','Links das Modul wählen. „Mediatabellen“: Tabellen mit eigenen Spalten; „Neu …“ öffnet den Assistenten.','„Bibliothek“: links die Medien, rechts Kern, Fassungen, Marken und Text. Unter „Fassungen“ steht, wo jede liegt: in der Datenbank (BLOB), auf der Platte (BFILE) oder im Netz (URL).','„Suche“: ein Wort eingeben, Eingabetaste. Ein Klick auf eine Zeit öffnet den Film im Betrachter und spielt ab dort.','„Abgleich“: vergleicht die Ordner mit der Datenbank. „Dashboard“: Bestand, Speicher, Läufe und Zustand.','„Protokoll“ in der Leiste oben zeigt jede Anweisung an Oracle; „Als SQL-Skript …“ speichert sie.'],
 tasten=[('Strg+Umschalt+C','verbinden'),('Alt+1 bis Alt+7','die sieben Module'),('Alt+0','Protokoll'),('Strg+K','Befehlspalette'),('Strg+T','Thema wechseln')],
 siehe=['E02 Filme ansehen','E03 Suchen','E04 Mediatabelle anlegen'],
 nachweise=schluss('MediaDB_Studio 0.14.3')+[FILM])
if __name__=='__main__': B.zeig(p1)
