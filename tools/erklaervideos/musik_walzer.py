#!/usr/bin/env python3
"""Walzer für Violine und Klavier – eigenes Stück, leise eingespielt. Für MediaDB_Studio.

Noten: walzer.noten, für diese Videos komponiert (Dezember 2026). Klang: FluidSynth mit MuseScore_General (MIT).
Aufruf: musik_walzer.py walzer.noten ziel.wav LÄNGE_IN_S

I Einleitung (Klavier allein), A Thema, a Thema mit Akkordeon und Spieluhr, B Mittelteil in F-Dur, S Schluss.
FORMEN sind Folgen daraus; genommen wird die, deren Tempo dem gewünschten am nächsten kommt."""
import mido,sys,random,subprocess,re,math
roh,ziel,T=sys.argv[1],sys.argv[2],float(sys.argv[3]); random.seed(2026)
STUFE=dict(C=0,D=2,E=4,F=5,G=7,A=9,B=11)
def ton(s): m=re.match(r'([A-G])([#b]?)(\d)$',s); return 12*(int(m[3])+1)+STUFE[m[1]]+{'#':1,'b':-1,'':0}[m[2]]
def klasse(s): return (STUFE[s[0]]+{'#':1,'b':-1}.get(s[1:2],0))%12
def akkord(s):
    a,_,bass=s.partition('/'); m=re.match(r'([A-G][#b]?)(.*)$',a); g=klasse(m[1])
    iv={'':(0,4,7),'m':(0,3,7),'7':(0,4,7,10),'m7b5':(0,3,6,10)}[m[2]]
    return [(g+i)%12 for i in iv],(klasse(bass) if bass else g)
teile={}; nr=None
for z in open(roh,encoding='utf-8'):
    z=z.split('  #')[0].strip()
    if not z or z.startswith('# '): continue
    if z[0]=='[': nr=z[1]; teile[nr]=[]; continue
    a,m=z.split('|'); teile[nr].append((akkord(a.strip()),[(None if t=='r' else ton(t),float(d)) for t,d in(x.split(':') for x in m.split())]))
FORMEN=['IABS','IAaS','IABaS','IABABaS']
NACHHALL,TEMPO=2.6,150
def schlaege(f): return 3*(sum(len(teile[c.upper()]) for c in f)-1)
def tempo(f): return schlaege(f)*60/(T-NACHHALL)
form=min(FORMEN,key=lambda f:abs(math.log(tempo(f)/TEMPO))); bpm=tempo(form)
print('Form',form,'Tempo %.1f'%bpm)
if not 126<=bpm<=184: print('Achtung: Für diese Länge passt keine Form gut.')
VIOL,KLAV,AKK,STR,BASS,UHR=range(6)                      # (Programm, Lautstärke, Lage, Hall)
STIMMEN={VIOL:(40,92,56,82),KLAV:(0,80,70,56),AKK:(21,60,84,60),STR:(49,46,60,90),BASS:(45,74,50,60),UHR:(10,76,40,88)}
l=[]; schwung=[]                                        # (Schlag, Dauer, Kanal, Ton, Anschlag); Bogen der Violine
def dazu(p,d,k,n,v): l.append((max(0,p+random.uniform(-.014,.014)),d,k,n,max(1,min(112,int(v+random.uniform(-3,3))))))
def lage(k,tief): return tief+(k-tief)%12               # der Ton der Klasse k ab tief aufwärts
takte=[(c,i,len(teile[c.upper()]))+teile[c.upper()][i] for c in form for i in range(len(teile[c.upper()]))]
for b,(c,i,n,(tone,bass),mel) in enumerate(takte):
    z=3*b; g=c.upper(); letzter=b==len(takte)-1; leise={'I':-8,'A':0,'a':4,'B':3,'S':-10}[c]
    steig=6*math.sin(math.pi*(i%8)/7.)                  # Bogen über acht Takte
    basston=lage(bass,38)
    if letzter:                                         # Schlussakkord, gebrochen
        for j,x in enumerate((38,45,53,57,62,69,74)): dazu(z+.09*j,3,KLAV,x,44)
        dazu(z,3,BASS,38,52); dazu(z+.1,3,UHR,86,36)
        for x in(50,57,65): dazu(z,3,STR,x,40)
        continue
    # Klavier: fließende Achtel, gebrochener Akkord über zwei Oktaven
    quint=[k for k in tone if k!=bass]; leiter=sorted({lage(k,50) for k in tone}|{lage(k,62) for k in tone})
    leiter=[x for x in leiter if x<=74]
    hoch=leiter[1:5] if len(leiter)>4 else leiter
    muster=[basston,hoch[0],hoch[1],hoch[2],hoch[-1],hoch[1]]
    if i%2: muster=[basston,hoch[1],hoch[2],hoch[-1],hoch[2],hoch[0]]
    for j,x in enumerate(muster): dazu(z+j*.5,1.0 if j else 2.8,KLAV,x,(58 if j==0 else 46 if j in(2,4) else 41)+leise+steig*.6)
    if c!='I':
        dazu(z,.9,BASS,basston,58+leise)
        if g in 'AB':
            for s in(1,2): dazu(z+s,.4,BASS,lage(tone[1 if s==1 else 2],50),40+leise)
        for k in tone[:3]: dazu(z,3.02,STR,lage(k,53),40+leise+steig)
    s=0.
    for x,d in mel:
        if x is not None:
            hoehe=12 if c=='a' and i<8 else 0           # die Wiederholung beginnt eine Oktave höher
            dazu(z+s,d*(1.03 if d>=1 else .98),VIOL,x+hoehe,66+leise+steig); schwung.append((z+s,d))
            if c=='a' or (c=='B' and i>=8):             # zweite Stimme im Akkordeon: Akkordton eine Terz bis Sexte darunter
                u=[y for y in range(x-9,x-2) if y%12 in tone]
                if u: dazu(z+s,d,AKK,u[-1],54+leise)
        s+=d
    if c=='a' or (c=='I' and i>=2):
        for s in(.5,1.5,2.5): dazu(z+s,.6,UHR,lage(tone[int(s)%len(tone)],79),44)
ges=3*(len(takte)-1); weg=lambda s:s+max(0,s-(ges-9))*.16+.10*math.sin(2*math.pi*s/24.)    # Atem und breiter Schluss
f=(T-NACHHALL)/weg(ges); sek=lambda s:max(0,weg(s)*f)
er=[]
for a,d,k,n,v in l: er+=[(sek(a),2,k,n,v),(sek(a+d)-.01,0,k,n,0)]
for a,d in schwung:                                     # Bogenstrich: jeder lange Ton schwillt an und ab
    x,y=sek(a),sek(a+d)
    for j in range(9):
        p=j/8.; w=88+34*math.sin(math.pi*min(1,p*1.15)**.8) if d>=1 else 106
        er.append((x+(y-x)*p*.96,1,VIOL,-1,int(w)))
er.sort(key=lambda e:(e[0],e[1])); mid=mido.MidiFile(ticks_per_beat=480); trk=mido.MidiTrack(); mid.tracks.append(trk); trk.append(mido.MetaMessage('set_tempo',tempo=500000))
for k,(p,laut,seite,hall) in STIMMEN.items():
    trk.append(mido.Message('program_change',channel=k,program=p))
    for c,w in((7,laut),(10,seite),(91,hall),(11,127)): trk.append(mido.Message('control_change',channel=k,control=c,value=w))
offen={}; t=0
for s,an,k,n,v in er:
    if an==1: m=mido.Message('control_change',channel=k,control=11,value=max(0,min(127,v)))
    else:
        if an: offen[k,n]=offen.get((k,n),0)+1
        else:
            offen[k,n]-=1
            if offen[k,n]>0: continue
        m=mido.Message('note_on' if an else 'note_off',channel=k,note=n,velocity=v)
    d=max(0,int(round(s*960))-t); t+=d; m.time=d; trk.append(m)
mid.save(ziel+'.mid')
sf='/usr/share/sounds/sf3/MuseScore_General_Full.sf3'
subprocess.run(['fluidsynth','-ni','-q','-g','0.7','-r','48000','-R','1','-C','0','-o','synth.reverb.room-size=0.75','-o','synth.reverb.level=0.6','-o','synth.reverb.width=0.9','-F',ziel+'.roh.wav',sf,ziel+'.mid'],check=True)
# Höhen zurück, damit die Stimme Platz hat; auf Länge schneiden und ausblenden
subprocess.run(['ffmpeg','-v','error','-y','-i',ziel+'.roh.wav','-af',f'highpass=f=45,equalizer=f=2600:t=q:w=1.1:g=-3,treble=g=-2:f=7000,apad,atrim=0:{T},afade=t=out:st={T-1.6}:d=1.6,loudnorm=I=-20:TP=-3:LRA=7','-ar','48000',ziel],check=True)
