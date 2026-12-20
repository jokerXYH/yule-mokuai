"""Supersampled brass medallions and enamel counters for both clients."""
from math import cos, sin, pi, hypot
from random import Random
from PIL import Image, ImageDraw
from generate_assets import save_img

S = 3
def blank():
    global im, pen
    im = Image.new('RGBA', (256*S, 256*S))
    pen = ImageDraw.Draw(im)

def line(points, color, width=1):
    pen.line([(round(x*S),round(y*S)) for x,y in points],color,round(width*S),joint='curve')

def disc(r, color):
    pen.ellipse(((128-r)*S,(128-r)*S,(128+r)*S,(128+r)*S),color)

def polar(a, r):
    return 128+cos(a)*r,128+sin(a)*r

def star(x,y,r,col):
    pen.polygon([((x+r*cos(i*pi/4)*(1 if i%2==0 else .32))*S,
                  (y+r*sin(i*pi/4)*(1 if i%2==0 else .32))*S) for i in range(8)], col)

def gradient(r, bright, dark, grain):
    rng=Random(481)
    pixels=im.load()
    for x in range((128-r)*S,(128+r)*S):
        for y in range((128-r)*S,(128+r)*S):
            u,v=(x/S-128)/r,(y/S-128)/r
            if u*u+v*v>1:continue
            q=min(1,hypot(u+.36,v+.48)*.72)
            noise=rng.randint(-grain,grain)
            pixels[x,y]=tuple(max(0,min(255,round(l+(h-l)*q)+noise)) for l,h in zip(bright,dark))+(255,)

def render(size=256):
    return im.resize((size,size),Image.Resampling.LANCZOS)

for blue in [True,False]:
    blank()
    disc(122,'#1c1719')
    disc(118,'#926338')
    disc(114,'#ffe7a1')
    disc(109,'#392825')
    gradient(105,(135,231,253) if blue else (255,204,101),(11,64,112) if blue else (161,49,20),6)
    pen.arc((39*S,39*S,217*S,217*S),194,291,'#fffae2',5*S)
    pen.arc((33*S,33*S,223*S,223*S),16,111,'#ffdea4',2*S)
    if blue:
        star(128,128,58,'#153458')
        star(128,128,47,'#ffedbc')
    else:
        pen.ellipse((74*S,74*S,182*S,182*S),'#7d301a')
        pen.ellipse((82*S,82*S,174*S,174*S),'#ffecb1')
        pen.ellipse((110*S,68*S,186*S,144*S),'#db652b')
    if blue: sun=render(118)
    else: moon=render(118)
    save_img(render(144),'ring_blue' if blue else 'ring_orange')

for ring in [True,False]:
    blank()
    disc(121,'#301f19')
    gradient(118,(255,228,162),(141,91,44),14)
    disc(104,'#57361d')
    disc(101,'#ffe3a0')
    disc(98,'#362822')
    gradient(94,(49,88,114),(13,25,43),11)
    for i in range(64):
        a=i*pi/32
        line([polar(a,106),polar(a,116 if i%4==0 else 111)],'#654022',1.6)
    for r in [60,83]:
        pen.ellipse(((128-r)*S,(128-r)*S,(128+r)*S,(128+r)*S),outline='#dab879',width=S*2)
    for x,y,r in [(125,53,10),(56,125,6),(187,81,6),(131,205,10),(200,128,6),(75,177,6)]:
        star(x,y,r,'#ffdd92')
    if ring:
        for i in range(-1,2):
            line([(128+i*26,61),(128+i*26,195)],'#b9905c',2)
            line([(61,128+i*26),(195,128+i*26)],'#b9905c',2)
        im.alpha_composite(sun.resize((94*S,94*S)),(44*S,50*S))
        im.alpha_composite(moon.resize((94*S,94*S)),(117*S,110*S))
    else:
        for r in [31,35]:
            pen.ellipse(((128-r)*S,(128-r)*S,(128+r)*S,(128+r)*S),outline='#f4c078',width=2*S)
        for a in range(4):
            line([polar(a*pi/2,16),polar(a*pi/2,57)],'#ffdb88',7)
        star(128,128,13,'#f37653')
    save_img(render(),'emblem_ring' if ring else 'emblem_gate')
