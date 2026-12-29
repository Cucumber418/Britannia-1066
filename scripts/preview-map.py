"""Render the schematic geometry used by the Java world generator; no external assets."""
from pathlib import Path
import re, math
from PIL import Image, ImageDraw, ImageFont
import numpy as np
root=Path(__file__).resolve().parents[1]
src=(root/'src/main/java/io/britannia1066/core/Geography.java').read_text()
lands={k:list(zip(vals[::2],vals[1::2])) for k,raw in re.findall(r'land.put\("([^"]+)", points\(([^)]+)\)\)',src) for vals in [[int(v) for v in raw.split(',')]]}
duchies={k:p for k,p in re.findall(r'duchy\("([^"]+)","[^"]+","([^"]+)"\)',src)}
county=[(id,duchies[duchy],land,int(x),int(z)) for id,duchy,land,x,z in re.findall(r'county\("([^"]+)","[^"]+","([^"]+)","([^"]+)",(-?\d+),(-?\d+)\)',src)]
W,H=980,1040
sc=1.07
def pos(x,z):return (int((x+470)*sc+48),int((z+570)*sc+90))
ocean=(29,55,71); ink=(233,238,238)
colors={'k_england':(164,97,86),'k_scotland':(97,130,169),'k_wales':(117,150,98),'k_ireland':(192,159,91)}
img=Image.new('RGB',(W,H),ocean)
for land,poly in lands.items():
    mask=Image.new('1',(W,H));ImageDraw.Draw(mask).polygon([pos(*p) for p in poly],fill=1)
    ys,xs=np.nonzero(np.asarray(mask))
    options=[c for c in county if c[2]==land]
    distances=np.array([((xs-pos(c[3],c[4])[0])**2+(ys-pos(c[3],c[4])[1])**2) for c in options])
    ix=distances.argmin(axis=0)
    arr=np.asarray(img).copy()
    owners=np.full((H,W),-1)
    owners[ys,xs]=ix
    for i,c in enumerate(options):
        selected=ix==i
        color=np.array(colors[c[1]])+(i%3-1)*9
        arr[ys[selected],xs[selected]]=np.clip(color,0,255)
    boundary=np.zeros((H,W),bool)
    boundary[1:,:]|=(owners[1:,:]!=owners[:-1,:])&(owners[1:,:]>=0)
    boundary[:,1:]|=(owners[:,1:]!=owners[:,:-1])&(owners[:,1:]>=0)
    arr[boundary]=(61,68,62)
    img=Image.fromarray(arr)
d=ImageDraw.Draw(img)
font='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
f=lambda s:ImageFont.truetype(font,s)
d.text((48,22),'BRITANNIA 1066',font=f(29),fill=ink)
d.text((49,57),'Original schematic world • 46 counties • prototype',font=f(16),fill=(165,195,207))
for id,king,land,x,z in county:
    px,pz=pos(x,z);d.ellipse((px-3,pz-3,px+3,pz+3),fill=(255,242,188))
for label,x,z in [('SCOTLAND',-208,-485),('ENGLAND',203,-85),('WALES',-175,55),('IRELAND',-450,-260),('ORKNEY',35,-550)]:
    d.text(pos(x,z),label,font=f(13),fill=ink)
for i,(k,v) in enumerate(colors.items()):
    y=140+i*40
    d.rounded_rectangle((813,y,840,y+24),radius=4,fill=v)
    d.text((850,y+3),k.removeprefix('k_').title(),font=f(15),fill=ink)
d.text((815,330),'• Court seat',font=f(13),fill=(255,242,188))
d.text((815,354),'— County edge',font=f(13),fill=ink)
d.text((48,990),'Approximate political geography, not a historical survey or reproduction of any game.',font=f(14),fill=(165,195,207))
img.save(root/'docs/map-preview.png')
