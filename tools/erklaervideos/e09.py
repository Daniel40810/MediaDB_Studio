"""E09 „Umlagern“ – das Drehbuch."""
from helfer import *
B=Buch('e09'); F=B.F
t0=B.anfang('E09','Umlagern','Wo es liegt  ·  Einlagern  ·  Auslagern  ·  Protokoll')
F.platte(0,'start'); F.mz=[(-2,-1,(700,600))]
BLATT=(860,452,1.12)                                   # das ganze Blatt
OBEN=(806,404,1.3)                                     # Pillen, Schalter und Liste
LISTE=(872,504,1.2)                                    # die ganze Breite der Liste
DIALOG=(768,470,1.55)                                  # die Rückfrage
def weg(t,x,y,d=.5): F.mz.append((t,t+d,(x,y)))
def frage(z,n,ja,d=.7):
    """Knopf NAME drücken, Rückfrage zeigen, bei ja bestätigen."""
    B.klicke(z,n,d,.15); F.platte(z+.3,n+'_frage',fade=.25); B.klicke(ja,n+'_ja',.7,.4)
# ---- 1 wo es liegt
t=t0-.1; F.kapitel(t0,'Wo es liegt'); B.klicke(t+.3,'modul',.6,.3); B.klicke(t+1.35,'umlagern',.7,.3); F.kamera(t+.4,1.1,*BLATT); e=F.sprich(t,'s10'); weg(t+1.9,1330,560); F.heb(t+1.95,e+.55,'spalte_ort',2,.4)
t=e+.85; e=F.sprich(t,'s11'); F.kamera(t-.3,1.0,*OBEN); F.heb(t+.1,t+2.0,'art_V',4,.4); F.heb(t+2.1,t+3.9,'art_E',4,.4); F.heb(t+4.0,e+.35,'art_A',4,.4)
# ---- 2 einlagern
z=e+.75; F.kapitel(z,'Einlagern'); B.waehle('foto',z,z+.6,z+.9); t=z+1.3; e=F.sprich(t,'s20'); B.klicke(t+2.55,'verweise',.7,.3); B.klicke(t+3.6,'alle',.5,.3)
z=e+.15; frage(z,'los',z+5.3); F.kamera(z+.3,1.0,*DIALOG); weg(z+.45,960,590,.6); t=z+.75; e=F.sprich(t,'s21'); F.heb(t+.1,e+.1,'los_frage',2,.35); weg(z+5.9,1200,640)
t=max(e+.6,z+5.5); e=F.sprich(t,'s22',x=1330); F.kamera(z+5.2,.9,*LISTE); F.heb(t+.15,t+2.1,[240,797,146,20],4,.4); F.heb(t+2.3,e+.3,'zeile_moewen',2,.35)
F.heb(e+.35,e+2.2,[240,797,762,20],4,.4)
# ---- 3 auslagern
z=e+2.7; F.kapitel(z,'Auslagern'); F.kamera(z-.3,.9,*OBEN); B.klicke(z,'eingelagert',.7,.3); t=z+.35; e=F.sprich(t,'s30'); B.waehle('ziel',t+1.05,t+1.75,t+2.05); B.klicke(t+3.4,'gewaehlt',.7,.25)
z=max(e,t+3.6)+.55; frage(z,'los2',z+5.3); F.kamera(z+.3,1.0,*DIALOG); weg(z+.45,960,590,.6); t=z+.75; e=F.sprich(t,'s31'); F.heb(t+.1,e+.1,'los2_frage',2,.35)
z=max(e,z+5.3)+.75; B.klicke(z,'ganz',.7,.3); F.kamera(z-.2,.9,*LISTE); weg(z+.5,1200,680); F.heb(z+.65,z+2.3,'zeile_turm',2,.4)
# ---- 4 Protokoll
z=z+2.9; F.kapitel(z,'Protokoll'); B.klicke(z,'protokoll',.7,.35); t=z+.3; e=F.sprich(t,'s40'); weg(z+.6,1200,680); F.heb(t+.7,t+1.75,'eintraege',2,.4); F.heb(t+1.85,e+.9,'eintrag_fehler',2,.4)
p1=e+1.3; F.kamera(p1-.35,.8,*GANZ)
ABSPANN=B.ende(p1,[(('Verweis',),'die Datei bleibt im Ordner'),(('Eingelagert',),'die Datei liegt in der Datenbank'),(('Protokoll',),'jeder Schritt mit Zeit und Ergebnis')],'E10  ·  Dashboard')
BESCHREIBUNG=dict(titel='Umlagern',staffel='3 - Vertiefen',stand='MediaDB_Studio 0.14.8',erstellt='2026-12-25',
 schlagworte=['Umlagern','Einlagern','Auslagern','Speicherart','Verweis','BFILE','Eingelagert','BLOB','Adresse','URL','Quelle','MEDIEN','Prüfsumme','SHA-256','Protokoll'],
 kurz=['Das Video holt Fotos aus dem Ordner in die Datenbank und schreibt eines wieder als Datei zurück.','Eine Datei fehlt dabei: Die anderen werden trotzdem umgelagert, und das Protokoll nennt den Grund.'],
 schritte=['Im Modul Abgleich oben das Blatt „Umlagern“ wählen. Es zeigt jede Fassung mit Speicherart und Ort.','Die Pillen „Verweise“, „Eingelagert“ und „Adressen“ filtern die Liste nach der Speicherart.','„Ziel“ legt die Richtung fest: in die Datenbank einlagern oder als Datei in eine Quelle zum Schreiben auslagern.','In der ersten Spalte ist ● gewählt und ○ nicht gewählt. „Alle wählen“ nimmt alle gezeigten Fassungen, die in diese Richtung gehen.','Einlagern: Die Datenbank liest jede Datei und vergleicht sie mit der SHA-256 der Fassung. Die Dateien bleiben im Ordner liegen.','Auslagern: Die Datenbank schreibt die Datei, liest sie wieder und vergleicht. Erst dann leert sie den eingelagerten Inhalt. Überschrieben wird nichts.','Eine Adresse ruft das Studio ab und gibt den Inhalt an die Datenbank weiter.','Jede Fassung wird für sich umgelagert. Scheitert eine, bleibt sie, wie sie war, und die übrigen laufen weiter.','„Protokoll“ zeigt Zeit, Weg, Größe, Ergebnis und bei Fehlern die Meldung. „Fassungen“ führt zurück.','Eine einzelne Fassung lässt sich auch in der Bibliothek umlagern: Blatt „Fassungen“, „Umlagern …“.'],
 tasten=[('Leertaste','Zeile wählen oder abwählen')],
 siehe=['E05 Medien anlegen','E08 Abgleich','E10 Dashboard'],
 nachweise=[z.split(' Zu sehen sind')[0] for z in schluss('MediaDB_Studio 0.14.8')]+['Die Liste der Erklärvideos am Anfang ist echt. Das Umlagern ist nachgespielt, weil der Mitschnitt nur liest. Die Fotos und ihr Ordner','sind für den Film gemacht, in der Datenbank gibt es sie nicht.'])
if __name__=='__main__': B.zeig(p1)
