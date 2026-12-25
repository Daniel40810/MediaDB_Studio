#!/usr/bin/env python3
"""bilder.py – malt die „Fotos“, die in E05 in die Mediatabelle FOTO kommen: bilder/*.jpg. Gemalt, nicht fotografiert."""
import os,cv2,math,numpy as np,cairocffi as cairo
B,H=1600,1000; ZIEL=os.path.join(os.path.dirname(os.path.abspath(__file__)),'bilder')
def rgb(h): return np.array([int(h[i:i+2],16) for i in (1,3,5)],np.float32)
def verlauf(stufen,h=H):
    """Senkrechter Verlauf aus (Anteil, Farbe)."""
    y=np.linspace(0,1,h); return np.stack([np.interp(y,[s[0] for s in stufen],[rgb(s[1])[k] for s in stufen]) for k in range(3)],1).astype(np.float32)[:,None,:].repeat(B,1)
def wolken(saat,b,h,streck=3.,okt=6):
    """Weiches Rauschen von 0 bis 1, waagerecht gestreckt."""
    r=np.random.default_rng(saat); s=np.zeros((h,b),np.float32); a=1.
    for o in range(okt):
        n=2**(o+1); g=r.random((max(2,int(n*h/b*streck))+2,n+2),np.float32); s+=a*cv2.resize(g,(b,h),interpolation=cv2.INTER_CUBIC); a*=.55
    s-=s.min(); return s/s.max()
def misch(a,b,m): m=m[...,None] if np.ndim(m)==2 else m; return a+(b-a)*m
def zeichne(bild,f,weich=0):
    """Mit Cairo darüber malen, auf Wunsch weichgezeichnet."""
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,B,H); f(cairo.Context(s)); a=np.frombuffer(s.get_data(),np.uint8).reshape(H,B,4).astype(np.float32)
    if weich: a=cv2.GaussianBlur(a,(0,0),weich)
    return bild*(1-a[...,3:]/255)+a[...,2::-1]
def farbe(c,h,a=1.): r=rgb(h)/255; c.set_source_rgba(r[0],r[1],r[2],a)
def meer(y0,oben,unten,saat,glanz=None,kraft=1.):
    """Wasser unter dem Horizont: Wellenzüge, die nach vorn größer werden, dazu ein Lichtstreifen."""
    h=H-y0; w=verlauf([(0,oben),(1,unten)],h); y=np.arange(h,dtype=np.float32)[:,None]; tiefe=1/(y/h+.035); x=np.arange(B,dtype=np.float32)[None]
    v=tiefe*9; u=(x-B/2)*tiefe*.0042; n=wolken(saat,B,h,14,7); q=np.sin(v*7+n*9+np.sin(u*1.7)*1.3)+.6*np.sin(v*15+u*2.1+n*14); q*=np.clip(y/h*2.2+.25,0,1)
    w=w+q[...,None]*np.array([9,11,12],np.float32)*kraft
    if glanz:
        gx,gb,gf=glanz; br=gb*(.35+1.5*y/h); m=np.exp(-((x-gx)/br)**2)*np.clip(q*.55+.42,0,1)*(1-.45*y/h); w=misch(w,rgb(gf),np.clip(m,0,.92))
    return w
def fertig(name,b,vig=.28,korn=2.2,saat=5):
    y,x=np.mgrid[0:H,0:B].astype(np.float32); d=((x/B-.5)**2+(y/H-.5)**2)*2; b=b*(1-vig*d)[...,None]+np.random.default_rng(saat).normal(0,korn,(H,B,1)).astype(np.float32)
    os.makedirs(ZIEL,exist_ok=True); cv2.imwrite(os.path.join(ZIEL,name),np.clip(b,0,255).astype(np.uint8)[...,::-1],[cv2.IMWRITE_JPEG_QUALITY,90])
def halme(c,saat,n,y0,hoch,farben,neig=.5):
    r=np.random.default_rng(saat)
    for _ in range(n):
        x=r.uniform(-30,B+30); y=y0(x)+r.uniform(-4,26); l=hoch*r.uniform(.45,1.1); k=neig*l*r.uniform(.4,1.2); farbe(c,farben[r.integers(len(farben))],.9); c.set_line_width(r.uniform(1.1,2.8)); c.move_to(x,y); c.curve_to(x,y-l*.5,x+k*.35,y-l*.85,x+k,y-l*r.uniform(.8,1)); c.stroke()
# ------------------------------------------------------------------ die Bilder
def leuchtturm():
    hz=640; b=verlauf([(0,'#1d2f57'),(.26,'#4a5486'),(.44,'#a8718c'),(.56,'#ea9a70'),(.63,'#ffd08a'),(.66,'#ffe3ae'),(1,'#ffe3ae')])
    w=wolken(11,B,H,4.5); y=np.linspace(0,1,H,dtype=np.float32)[:,None]; m=np.clip((w-.5)*3,0,1)*np.clip(1.15-y*1.35,0,1); b=misch(b,misch(np.full_like(b,1)*rgb('#5b4f7c'),np.full_like(b,1)*rgb('#ffb38a'),np.clip(y*1.7-.15,0,1)[...,None].repeat(B,1)),m*.75)
    x=np.arange(B,dtype=np.float32)[None]; yy=np.arange(H,dtype=np.float32)[:,None]; sx=560; r2=((x-sx)**2+((yy-(hz-26))*1.15)**2); b=misch(b,rgb('#fff1c9'),np.clip(np.exp(-r2/190**2)*.75+(r2<33**2)*.9,0,1))
    b[hz:]=meer(hz,'#d89a86','#1c2b4c',3,(sx,70,'#ffdfa6'))
    b=zeichne(b,lambda c:(farbe(c,'#3b3f63',.75),c.move_to(0,hz+1),c.curve_to(120,hz-15,240,hz-10,400,hz+1),c.fill()),1.2)
    duene=lambda x:905-235*math.exp(-((x-1230)/330)**2)-34*math.exp(-((x-620)/220)**2)+10*math.sin(x/90)
    # der Lichtkegel
    lx,ly=1213,262
    b=zeichne(b,lambda c:[(farbe(c,'#ffefc0',a),c.move_to(lx,ly),c.line_to(lx-1300,ly-o),c.line_to(lx-1300,ly+u),c.fill()) for o,u,a in ((190,40,.13),(130,5,.13))],9)
    def turm(c):
        u,o=52,33; y0,y1=706,322; n=7
        for i in range(n):
            a,e=i/n,(i+1)/n; w0,w1=u+(o-u)*a,u+(o-u)*e; g=cairo.LinearGradient(lx-w0,0,lx+w0,0); f=('#f6e3cf','#b9a6ab','#5e5a76') if i%2 else ('#e0584a','#a83138','#4f1f38')
            for p,k in zip((0,.55,1),f): r=rgb(k)/255; g.add_color_stop_rgb(p,*r)
            c.set_source(g); c.move_to(lx-w0,y0+(y1-y0)*a); c.line_to(lx+w0,y0+(y1-y0)*a); c.line_to(lx+w1,y0+(y1-y0)*e-.5); c.line_to(lx-w1,y0+(y1-y0)*e-.5); c.fill()
        farbe(c,'#241f3a'); c.rectangle(lx-46,y1-9,92,10); c.fill(); c.set_line_width(2.4)
        for k in range(-44,45,11): c.move_to(lx+k,y1-9); c.line_to(lx+k,y1-31)
        c.move_to(lx-45,y1-31); c.line_to(lx+45,y1-31); c.stroke()
        farbe(c,'#fff0b8'); c.rectangle(lx-21,ly-28,42,52); c.fill(); farbe(c,'#241f3a'); c.set_line_width(3)
        for k in (-21,-7,7,21): c.move_to(lx+k,ly-28); c.line_to(lx+k,ly+24)
        c.stroke(); farbe(c,'#6b2233'); c.move_to(lx-28,ly-28); c.curve_to(lx-22,ly-56,lx-8,ly-62,lx,ly-72); c.curve_to(lx+8,ly-62,lx+22,ly-56,lx+28,ly-28); c.fill(); farbe(c,'#241f3a'); c.rectangle(lx-1.5,ly-92,3,24); c.fill()
        farbe(c,'#2b2442')
        for a in (.2,.5,.8): c.rectangle(lx-5,y0+(y1-y0)*a-12,10,18); c.fill()
        # das Haus daneben
        farbe(c,'#d9c3b8'); c.rectangle(lx+62,648,128,72); c.fill(); farbe(c,'#7a2c3a'); c.move_to(lx+52,650); c.line_to(lx+84,602); c.line_to(lx+170,602); c.line_to(lx+202,650); c.fill(); farbe(c,'#ffdf94'); [ (c.rectangle(lx+k,668,17,22),c.fill()) for k in (80,112,152)]
    b=zeichne(b,turm); b=zeichne(b,lambda c:(farbe(c,'#ffeaa8',.85),c.arc(lx,ly,30,0,7),c.fill()),17)
    def sand(c):
        g=cairo.LinearGradient(0,680,0,H); [g.add_color_stop_rgb(p,*(rgb(k)/255)) for p,k in ((0,'#a77f6f'),(.4,'#6d5560'),(1,'#2a2742'))]; c.set_source(g); c.move_to(0,H); [c.line_to(x,duene(x)) for x in range(0,B+9,8)]; c.line_to(B,H); c.fill()
    b=zeichne(b,sand); b=zeichne(b,lambda c:halme(c,4,2300,duene,64,['#3c3a4e','#5a4f55','#7f6a5c','#a88a68','#2b2b41']))
    fertig('leuchtturm.jpg',b)
def seebruecke():
    hz=560; b=verlauf([(0,'#8fa3b1'),(.35,'#b7c5cc'),(.56,'#dbe3e4'),(1,'#dbe3e4')]); b=misch(b,rgb('#eef2f1'),np.clip((wolken(23,B,H,3.4)-.42)*1.6,0,1)*.55)
    b[hz:]=meer(hz,'#d3dcde','#74909c',8,(800,240,'#eef3f2'),.8)
    # Fluchtpunkt in der Mitte; Pfähle und Bohlen verschwinden im Nebel
    fx,fy=800,hz-6; dunkel,nebel=rgb('#2c3a44'),rgb('#d5dee0')
    def bruecke(c):
        for i in range(46,0,-1):
            z=.55+i*.42; s=1/z; n=min(1,(z-.55)/11.5)**.62; f=dunkel+(nebel-dunkel)*n; y=fy+300*s
            for sgn in (-1,1):
                x=fx+sgn*430*s; w=max(1.,17*s); c.set_source_rgb(*(f/255)); c.rectangle(x-w,y-205*s,2*w,205*s+240*s); c.fill()
                z2=z+.42; s2=1/z2; c.set_line_width(max(1,13*s)); c.move_to(x,y-190*s); c.line_to(fx+sgn*430*s2,fy+300*s2-190*s2); c.stroke(); c.set_line_width(max(1,7*s)); c.move_to(x,y-105*s); c.line_to(fx+sgn*430*s2,fy+300*s2-105*s2); c.stroke()
        for i in range(330,0,-1):
            z=.40+i*.058; s=1/z; s2=1/(z+.050); n=min(1,max(0,z-.55)/11.5)**.62; h=rgb('#6d6a66')+(i*37%11-5)*3.2; f=h+(nebel-h)*n; c.set_source_rgb(*(np.clip(f,0,255)/255)); y,y2=fy+300*s,fy+300*s2
            c.move_to(fx-400*s,y); c.line_to(fx+400*s,y); c.line_to(fx+400*s2,y2); c.line_to(fx-400*s2,y2); c.fill()
    b=zeichne(b,bruecke)
    y=np.arange(H,dtype=np.float32)[:,None]; m=np.exp(-((y-hz)/95)**2)*(.62+.5*wolken(31,B,H,5)); b=misch(b,rgb('#e3eaea'),np.clip(m,0,.96))
    # zwei Laternen und Möwen
    def dazu(c):
        for sgn,z in ((-1,1.75),(1,2.9)):
            s=1/z; x=fx+sgn*430*s; y=fy+300*s; f=dunkel+(nebel-dunkel)*min(1,(z-.55)/11.5)**.62; c.set_source_rgb(*(f/255)); c.rectangle(x-6*s,y-640*s,12*s,500*s); c.fill(); c.rectangle(x-22*s,y-690*s,44*s,56*s); c.fill()
        c.set_source_rgb(.24,.3,.35); c.set_line_width(3.2)
        for x,y,g in ((372,236,24),(440,198,17),(1180,266,20)): c.move_to(x-g,y-g*.35); c.curve_to(x-g*.5,y-g*.6,x-g*.2,y-g*.3,x,y); c.curve_to(x+g*.2,y-g*.3,x+g*.5,y-g*.6,x+g,y-g*.35); c.stroke()
    b=zeichne(b,dazu); b=zeichne(b,lambda c:[(farbe(c,'#ffe7b0',.8),c.arc(fx+sgn*430/z,fy+300/z-662/z,46/z,0,7),c.fill()) for sgn,z in ((-1,1.75),(1,2.9))],13)
    fertig('seebruecke.jpg',b,.22)
def duenen():
    hz=430; b=verlauf([(0,'#4f8fbf'),(.2,'#86b8d6'),(.43,'#dfeaec'),(1,'#dfeaec')]); w=wolken(47,B,H,3.); y=np.linspace(0,1,H,dtype=np.float32)[:,None]; b=misch(b,rgb('#ffffff'),np.clip((w-.52)*3.2,0,1)*np.clip(1.1-y*1.6,0,1)*.95)
    b[hz:]=meer(hz,'#7fb0be','#2f7f95',15,None,1.1)
    kamm=[(lambda x:560-60*math.sin(x/420+.6)-22*math.sin(x/130),'#e7d3a5','#cbb07e'),(lambda x:690-85*math.sin(x/510+2.5)-18*math.sin(x/160+1),'#edd9ab','#c4a672'),(lambda x:850-95*math.sin(x/600+4.6)-16*math.sin(x/190),'#f1dfb4','#b8965f')]
    for i,(k,h,d) in enumerate(kamm):
        def sand(c):
            g=cairo.LinearGradient(0,480+i*120,0,760+i*130); g.add_color_stop_rgb(0,*(rgb(h)/255)); g.add_color_stop_rgb(1,*(rgb(d)/255)); c.set_source(g); c.move_to(0,H); [c.line_to(x,k(x)) for x in range(0,B+9,8)]; c.line_to(B,H); c.fill()
        b=zeichne(b,sand); b=zeichne(b,lambda c:halme(c,60+i,700+i*500,k,44+i*34,['#6f7d4a','#8b9558','#a9a869','#56683f','#c4b87c'],.6))
    fertig('duenen.jpg',b,.2)
if __name__=='__main__':
    for f in (leuchtturm,seebruecke,duenen): f(); print(f.__name__)
