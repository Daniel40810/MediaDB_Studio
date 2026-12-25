"""E03 „Suchen“ – das Drehbuch."""
from helfer import *
B=Buch('e03'); F=B.F
t0=B.anfang('E03','Suchen','Ein Wort  ·  Treffer  ·  Eingrenzen  ·  Index')
F.platte(0,'start'); F.mz=[(-2,-1,(1050,620))]
RECHTS=(874,520,1.16)                                  # alles rechts der Modulleiste
OBEN=(760,400,1.35)                                    # Suchzeile, Bereiche, Filter
def weg(t,x=1080,y=700,d=.5): F.mz.append((t,t+d,(x,y)))
def eingabe(z,platte,fade=.3): F.taste(z+.1,z+1.05,'Eingabe'); F.platte(z+.4,platte,fade=fade); return z+.4+fade
# ---- 1 Ein Wort
t=t0-.1; F.kapitel(t0,'Ein Wort'); e=F.sprich(t,'s10'); F.kamera(t,1.1,*OBEN); F.klick(t+.85,'suchfeld',.7,.3); z=F.reihe(t+1.0,'karte',8); z=eingabe(max(z,t+1.55),'treffer')
t=max(e,z)+.6; e=F.sprich(t,'s11'); weg(t-.3,1120,560); F.heb(t+.6,e+.1,'bereiche',4,.4)
# ---- 2 Treffer
t=e+.9; F.kapitel(t,'Treffer'); e=F.sprich(t,'s20'); F.kamera(t-.4,1.1,770,560,1.4); F.heb(t+.2,e+.1,'erster',-1,.35)
t=e+.6; F.maus(t-.1,'rollen_hier',.5); z=F.reihe(t-.05,'rollen',danach='gerollt',fade=0); e=F.sprich(t,'s21'); F.heb(t+.95,t+2.1,'stellen',4,.4); B.klicke(t+2.75,'stelle',.7,.25); F.platte(t+3.1,'im_film',fade=.25); z=F.reihe(t+3.35,'film'); F.kamera(t+2.95,1.0,*RECHTS); weg(t+3.2,1250,700)
# ---- 3 Eingrenzen
t=z-.35; F.kapitel(t,'Eingrenzen'); F.kamera(t-.6,.9,*GANZ); e=F.sprich(t,'s30'); B.klicke(t+.4,'suche',.7,.3); F.kamera(t+.9,1.0,*OBEN); B.klicke(t+2.9,'titel',.9,.3); weg(t+3.3,1120,560)
t=e+.8; e=F.sprich(t,'s31'); B.klicke(t+.2,'alles',.6,.3); F.heb(t+.5,t+2.3,'filter',4,.4); B.waehle('dauer',t+2.6,t+3.4,t+3.8); weg(t+4.2,1120,560)
t=e+1.7; B.klicke(t-.15,'ohne_filter',.7,.3); t+=.45; e=F.sprich(t,'s32'); F.klick(t+.35,'suchfeld',.45,.3); z=F.reihe(t+.45,'minus',9); z=eingabe(max(z,t+1.5),'ohne_oracle'); weg(z-.2,1120,560)
t=max(e,z)+.9; e=F.sprich(t,'s33'); F.klick(t+.2,'suchfeld',.45,.3); z=F.reihe(t+.35,'folge',10); z=eingabe(max(z,t+1.7),'wortfolge'); weg(z-.2,1120,600)
t=max(e,z)+.6; e=F.sprich(t,'s34'); F.kamera(t-.4,1.0,945,420,1.3); F.heb(t+.5,e+.1,'ausdruck',5,.4)
# ---- 4 Index
t=e+.9; F.kapitel(t,'Index'); e=F.sprich(t,'s40'); F.kamera(t-.4,1.1,1060,590,1.4); F.heb(t+.2,e+.3,'index',6,.4)
p1=e+.9; F.kamera(p1-.5,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Alt','5'),'öffnet die Suche'),(('−Wort',),'schließt ein Wort aus'),(('"…"',),'sucht genau diese Wortfolge')],'E04  ·  Mediatabelle anlegen')
BESCHREIBUNG=dict(titel='Suchen',staffel='1 - Einstieg',stand='MediaDB_Studio 0.14.3',erstellt='2026-12-25',
 schlagworte=['Suche','Volltext','Oracle Text','Treffer','Bewertung','Fundstelle','Sprungmarken','Gesprochener Text','Bereich','Filter','Wortfolge','Index'],
 kurz=['Das Video sucht ein Wort in allen Medien, springt von einem Treffer an die Stelle im Film','und zeigt, wie sich die Suche mit Bereich, Filter, Minus und Anführungszeichen eingrenzen lässt.'],
 schritte=['„Suche“ öffnen, ein Wort eingeben, Eingabetaste. Mehrere Wörter müssen alle vorkommen. Nach den genauen Treffern folgen, niedriger bewertet, Wortstamm, ähnliche Schreibweisen und Teile von Wörtern.','Die besten Treffer stehen oben, rechts die Bewertung. Das gefundene Wort ist hervorgehoben.','Unter einem Treffer stehen bis zu vier Stellen im Film. Ein Klick öffnet den Betrachter und spielt ab dort.','Über der Liste einen Bereich wählen, etwa „Titel“ oder „Gesprochener Text“; „Alles“ hebt ihn auf.','Darunter nach Art, Dauer, Bildgröße und Format filtern. „Filter aufheben“ setzt alle zurück.','Ein Minus direkt vor einem Wort schließt es aus: Karte -Oracle.','Anführungszeichen halten eine Wortfolge zusammen: "Oracle Text".','Der Schalter „Oracle-Text-Ausdruck“ gibt die Eingabe unverändert an Oracle Text weiter, etwa Hafen NEAR Lübeck.','Rechts steht der Stand des Index. Er wird bei jedem Commit nachgeführt; „Abgleichen“ holt nach, was noch aussteht.'],
 tasten=[('Alt+5','Suche öffnen'),('Eingabe','suchen; in der Trefferliste: ansehen'),('↑ und ↓','in der Trefferliste blättern')],
 siehe=['E01 Rundgang','E02 Filme ansehen','E04 Mediatabelle anlegen'],
 nachweise=schluss('MediaDB_Studio 0.14.3')+[FILM])
if __name__=='__main__': B.zeig(p1)
