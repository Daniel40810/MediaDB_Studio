#!/usr/bin/env python3
"""dokumente.py – schreibt die Dokumente, die E07 im Betrachter zeigt: dokumente/*.pdf, *.csv, *.xml. Der Inhalt ist für den Film
geschrieben; das Heft benutzt das Bild aus bilder/leuchtturm.jpg und die Schrift Selawik (OFL)."""
import os
from reportlab.pdfgen import canvas
from reportlab.lib.colors import HexColor
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
HIER=os.path.dirname(os.path.abspath(__file__)); ZIEL=os.path.join(HIER,'dokumente'); os.makedirs(ZIEL,exist_ok=True)
S='/usr/share/fonts/truetype/selawik/'
for n,d in (('S','selawk.ttf'),('SB','selawkb.ttf')): pdfmetrics.registerFont(TTFont(n,S+d))
B,H=595.3,372.0                                        # quer, Seitenverhältnis des Bildes
NACHT,GOLD,CREME,TINTE,LEISE,ROT,GRUEN=('#14233f','#c8963c','#fbf6ea','#1d2b44','#6b7688','#c0392b','#2e8b57')
def heft():
    c=canvas.Canvas(os.path.join(ZIEL,'leuchtfeuer.pdf'),pagesize=(B,H),invariant=1); c.setTitle('Kleines Heft der Leuchtfeuer'); c.setAuthor('MediaDB_Studio, Erklärvideos')
    def text(x,y,t,px=13,f='S',farbe=TINTE): c.setFont(f,px); c.setFillColor(HexColor(farbe)); c.drawString(x,y,t)
    def zeilen(x,y,z,px=13,ab=19,**k):
        for t in z: text(x,y,t,px,**k); y-=ab
        return y
    def seite(nr,kopf):
        c.setFillColor(HexColor(CREME)); c.rect(0,0,B,H,0,1); c.setFillColor(HexColor(GOLD)); c.rect(44,H-74,52,3,0,1); text(44,H-62,kopf,25,'SB'); text(44,22,'Kleines Heft der Leuchtfeuer',9,farbe=LEISE); text(B-52,22,str(nr),9,farbe=LEISE)
    # 1 Titel
    c.drawImage(os.path.join(HIER,'bilder/leuchtturm.jpg'),0,0,B,H); c.setFillColor(HexColor(NACHT)); c.setFillAlpha(.72); c.rect(0,44,372,92,0,1); c.setFillAlpha(1); text(32,100,'Kleines Heft der Leuchtfeuer',22,'SB','#ffffff'); text(32,70,'Was ein Leuchtturm sagt, wenn er blinkt',13,farbe='#f3dfb0'); c.showPage()
    # 2 Kennung
    seite(2,'Die Kennung'); zeilen(44,H-102,['Jedes Leuchtfeuer hat seinen eigenen Takt. Daran erkennt man es bei Nacht.'],12.5)
    y=H-140
    for name,kurz,was,muster in (('Festfeuer','F.','leuchtet ohne Pause',[(0,1)]),('Blitzfeuer','Blz.','kurzes Licht, lange Pause',[(i/4,i/4+.045) for i in range(4)]),('Gleichtaktfeuer','Glt.','Licht und Pause sind gleich lang',[(i/4,i/4+.125) for i in range(4)]),('Unterbrochenes Feuer','Ubr.','langes Licht, kurze Pause',[(i/4,i/4+.195) for i in range(4)]),('Funkelfeuer','Fkl.','rasche Blitze ohne lange Pause',[(i/20,i/20+.022) for i in range(20)])):
        text(44,y,name,13,'SB'); text(186,y,kurz,12,farbe=LEISE); text(226,y,was,12); c.setFillColor(HexColor(NACHT)); c.rect(418,y-5,134,16,0,1); c.setFillColor(HexColor('#ffd36b'))
        for a,e in muster: c.rect(420+130*a,y-3,130*(e-a),12,0,1)
        y-=37
    c.showPage()
    # 3 Farben
    seite(3,'Die Farben'); zeilen(44,H-104,['Ein Leitfeuer teilt das Wasser in Sektoren.','Wer von See kommt und Weiß sieht,','fährt im Fahrwasser.','','Rot heißt: zu weit an Backbord.','Grün heißt: zu weit an Steuerbord.','','Dann ändert man den Kurs,','bis das Licht wieder weiß ist.'],13,21)
    x0,y0,r=446,H-92,222
    for a,w,f in ((236,24,ROT),(260,20,'#ffffff'),(280,24,GRUEN)):
        c.setFillColor(HexColor(f)); c.setStrokeColor(HexColor(LEISE)); c.setLineWidth(.8); c.setFillAlpha(.85 if f!='#ffffff' else 1); c.wedge(x0-r,y0-r,x0+r,y0+r,a,w,1,1)
    c.setFillAlpha(1); c.setFillColor(HexColor(NACHT)); c.circle(x0,y0,8,0,1); c.setFillColor(HexColor('#ffd36b')); c.circle(x0,y0,4,0,1); text(x0-29,y0-r-18,'von See',11,farbe=LEISE); c.showPage()
    # 4 beobachten
    seite(4,'Selbst beobachten'); zeilen(44,H-104,['1.  Warte auf einen Blitz und fang an zu zählen.','2.  Zähle die Sekunden, bis sich das Muster wiederholt. Das ist die Wiederkehr.','3.  Blinkt es zweimal kurz hintereinander, ist es eine Gruppe: Blz.(2).','4.  Vergleiche mit der Seekarte. Dort steht die Kennung neben dem Feuer.'],13,26)
    c.setFillColor(HexColor(NACHT)); c.rect(44,92,B-88,64,0,1); c.setFillColor(HexColor('#ffd36b'))
    for i in range(4):
        for k in (0,.055): c.rect(56+(B-112)*(i/4+k),104,11,40,0,1)
    text(44,72,'Blz.(2) 10 s: zwei Blitze, dann Pause, alle zehn Sekunden von vorn.',11.5,farbe=LEISE); c.showPage(); c.save()
def funde():
    z='''Datum;Fund;Strand;Anzahl;Gewicht (g)
02.08.2026;Herzmuschel;Südstrand;34;102
03.08.2026;Bernstein;Nordspitze;3;7,5
05.08.2026;Miesmuschel;Südstrand;21;168
06.08.2026;Treibholz;Seebrücke;4;2150
09.08.2026;Seestern;Nordspitze;2;36
11.08.2026;Schwertmuschel;Südstrand;17;119
14.08.2026;Flaschenpost;Seebrücke;1;480
15.08.2026;Bernstein;Nordspitze;5;11,2
18.08.2026;Wellhornschnecke;Südstrand;8;96
21.08.2026;Lochstein;Nordspitze;12;640
23.08.2026;Krebspanzer;Seebrücke;6;54
26.08.2026;Herzmuschel;Nordspitze;27;81
29.08.2026;Möwenfeder;Seebrücke;9;4,5
30.08.2026;Bernstein;Südstrand;2;3,8
'''
    open(os.path.join(ZIEL,'strandfunde.csv'),'w',encoding='utf-8',newline='').write(z)
def weg():
    z='''<?xml version="1.0" encoding="UTF-8"?>
<rundweg name="Dünenrunde" laenge="7,5 km" dauer="2:30">
  <station nr="1" km="0,0">
    <name>Seebrücke</name>
    <hinweis>Start am Kiosk, Blick auf den Leuchtturm</hinweis>
  </station>
  <station nr="2" km="1,8">
    <name>Südstrand</name>
    <hinweis>Bei Flut den Weg hinter der Düne nehmen</hinweis>
  </station>
  <station nr="3" km="4,2">
    <name>Leuchtturm</name>
    <hinweis>Am Abend leuchtet er alle zehn Sekunden zweimal</hinweis>
  </station>
  <station nr="4" km="6,1">
    <name>Nordspitze</name>
    <hinweis>Hier liegt nach Sturm der meiste Bernstein</hinweis>
  </station>
</rundweg>
'''
    open(os.path.join(ZIEL,'rundweg.xml'),'w',encoding='utf-8',newline='').write(z)
if __name__=='__main__': heft(); funde(); weg(); print(os.listdir(ZIEL))
