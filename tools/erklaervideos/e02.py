"""E02 „Filme ansehen“ – das Drehbuch."""
from helfer import *
B=Buch('e02'); F=B.F
t0=B.anfang('E02','Filme ansehen','Öffnen  ·  Springen  ·  Einstellen  ·  Standbild')
F.platte(0,'start'); F.mz=[(-2,-1,(900,560))]
RECHTS=(874,520,1.16)                                  # alles rechts der Modulleiste
LISTE=(967,540,1.35)                                   # Bild und Sprungmarken
def weg(t,x=1180,y=690,d=.5): F.mz.append((t,t+d,(x,y)))
# ---- 1 Öffnen
t=t0-.1; F.kapitel(t0,'Öffnen'); e=F.sprich(t,'s10'); F.kamera(t+.1,1.0,820,520,1.2); B.klicke(t+1.1,'medium',.8,.3); B.klicke(t+2.6,'ansehen',.8,.3); F.platte(t+3.3,'bereit',fade=.3); F.kamera(t+3.0,1.0,*RECHTS); weg(t+3.3,1130,700)
t=e+.5; e=F.sprich(t,'s11',oben=True); F.taste(t+.3,t+1.2,'Leertaste'); z=F.reihe(t+.55,'film_start',danach='pause',fade=.1); F.taste(z-.15,z+.75,'Leertaste')
t=e+.6; e=F.sprich(t,'s12',oben=True); F.heb(t+.3,e+.2,'meldung',3,.4); z=F.reihe(t-.3,'film_weiter')
# ---- 2 Springen
t=e+.8; F.kapitel(t,'Springen'); e=F.sprich(t,'s20',oben=True); F.kamera(t-.3,1.0,*LISTE); F.heb(t+.15,t+1.4,'markenliste',-2,.35); B.klicke(z+.05,'kapitel',.8,.25); z=F.reihe(z+.35,'film_kapitel')
t=e+.6; e=F.sprich(t,'s21',oben=True); B.klicke(z+.05,'gesprochen',.8,.25); z=F.reihe(z+.35,'film_gesprochen'); B.klicke(z+.05,'satz',.8,.25); z=F.reihe(z+.35,'film_satz')
t=e+.6; e=F.sprich(t,'s22',oben=True); weg(z-1.6,1240,600); F.taste(z-.25,z+1.9,'←','→'); F.kamera(z-1.4,1.0,*RECHTS); z=F.reihe(z,'film_vor'); z=F.reihe(z,'film_zurueck')
t=e+.6; e=F.sprich(t,'s23',oben=True); F.kamera(t-.3,1.0,640,600,1.62); F.heb(t+.1,t+1.7,'stelle',4,.4); F.platte(z,'vor_ziehen'); z=B.zug('ziehen',z+.1,.93); z=F.reihe(z,'film_gezogen')
# ---- 3 Einstellen
t=e+.9; F.kapitel(t,'Einstellen'); e=F.sprich(t,'s30'); F.kamera(t-.4,1.0,985,400,1.4)
def liste(n,z,film,danach,fade=.3):
    """Auswahlliste, während der Film weiterläuft: aufklappen bei z, nehmen am Ende von FILM; liefert den Augenblick danach."""
    F.klick(z,n+'_auf',.7); F.platte(z-.15,'vor_'+n+'_auf'); F.platte(z+.08,n+'_auf',fade=.1); y=F.reihe(z+.15,film); F.maus(y,n+'_eintrag',.45); F.platte(y,n+'_zeig',fade=.05); F.klick(y+.12); F.platte(y+.2,danach,fade=fade); return y+.2+fade
z=liste('fassung',z+.05,'film_fassung_auf','fassung'); weg(z+.1,1180,640); z=F.reihe(z,'film_ohne_stimme')
t=e+.6; e=F.sprich(t,'s31'); F.kamera(t-.7,.7,*GANZ); F.taste(z-.3,z+.9,'F11'); v=z; F.platte(z,'vollbild',fade=.25); z=F.reihe(z+.25,'film_vollbild'); F.taste(z-.35,z+.7,'Esc'); F.platte(z,'fenster',fade=.25); F.zeigersicht=[(F.zeigersicht[0][0],v),(z+.1,999)]; z=F.reihe(z+.25,'film_fenster')
t=max(e,v+3.1)+.6; e=F.sprich(t,'s32',oben=True); F.kamera(t-.35,.8,900,624,1.8); z=liste('tempo',max(z,t+.5)+.05,'film_tempo_auf','tempo'); weg(z+.1,1010,600); z=F.reihe(z,'film_doppelt')
# ---- 4 Standbild
t=e+1.0; F.kapitel(t,'Standbild'); e=F.sprich(t,'s40',oben=True); F.kamera(t-.2,.9,930,590,1.5); B.klicke(max(z,t+.6)+.05,'standbild',.8,.2); F.heb(t+1.7,t+2.55,'als_png',2,.3); F.heb(t+2.6,e+.4,'als_fassung',2,.3); F.maus(t+2.0,'als_png',.5,.8); F.maus(t+2.9,'als_fassung',.4,.8)
p1=e+.9; F.kamera(p1-.5,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Leertaste',),'spielt und hält an'),(('←','→'),'fünf Sekunden zurück oder vor'),(('F11',),'Vollbild, Esc beendet es')],'E03  ·  Suchen')
BESCHREIBUNG=dict(titel='Filme ansehen',staffel='1 - Einstieg',stand='MediaDB_Studio 0.14.3',erstellt='2026-12-25',
 schlagworte=['Betrachter','Film','Wiedergabe','VLC','BFILE','Kapitel','Sprungmarken','Gesprochener Text','Fassung','Vollbild','Tempo','Standbild','Tastenkürzel'],
 kurz=['Das Video öffnet einen Film aus der Bibliothek und zeigt, wie sich der Betrachter bedienen lässt:','starten, zu Kapiteln und Sätzen springen, die Fassung wechseln, Vollbild, Tempo und Standbild.'],
 schritte=['In der „Bibliothek“ den Film wählen und auf „Ansehen“ klicken; Doppelklick oder Eingabetaste gehen auch.','Leertaste: spielen und anhalten. Der Film wird stückweise über die Datenbank gelesen, eine Zwischendatei entsteht nicht.','Rechts unter „Kapitel“ oder „Gesprochener Text“ eine Zeile anklicken: Der Film springt dorthin.','Mit den Pfeiltasten 5 Sekunden zurück oder vor, mit Bild auf und Bild ab zum Kapitel davor oder danach. Auf der Leiste lässt sich die Stelle auch ziehen; die Striche sind die Kapitel.','Oben unter „Fassung“ eine andere wählen, etwa „Ohne Stimme“. Stelle und Tempo bleiben.','F11 oder Doppelklick auf das Bild: Vollbild. Ruht die Maus, verschwindet die Leiste. Esc beendet es.','Unter „Tempo“ zwischen 0,5× und 2× wählen.','Das Kamerasymbol nimmt das Bild auf, das gerade zu sehen ist: „Als PNG speichern …“ oder „Als neue Fassung einlagern“.'],
 tasten=[('Leertaste oder K','spielen, anhalten'),('← und →','5 Sekunden zurück, vor'),('Bild ↑ und Bild ↓','Kapitel davor, danach'),('Pos1','an den Anfang'),('↑ und ↓','lauter, leiser'),('M','Ton aus, an'),('U','gesprochenen Text als Untertitel zeigen'),('L','Sprungmarken zeigen, verbergen'),('Umschalt+S','Standbild'),('F11 oder F','Vollbild'),('Esc','Vollbild beenden')],
 siehe=['E01 Rundgang','E03 Suchen','E05 Medien anlegen'],
 nachweise=schluss('MediaDB_Studio 0.14.3')+[FILM])
if __name__=='__main__': B.zeig(p1)
