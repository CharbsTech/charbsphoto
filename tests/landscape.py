"""Draw an original landscape for the isolated screenshot fixture."""
from PIL import Image, ImageDraw
from math import sin
from random import Random

def draw_scene(path):
    rng=Random(17)
    img=Image.new('RGB',(400,600))
    pen=ImageDraw.Draw(img)
    def mix(a,b,t):
        return tuple(round(x+(y-x)*t) for x,y in zip(a,b))
    for y in range(600):
        sky=mix((46,52,109),(245,127,109), min(y/240,1))
        pen.line((0,y,400,y),fill=mix(sky,(255,208,132),max(0,(y-240)/360)))
    for i in range(80):
        x,y=rng.randrange(400),rng.randrange(150)
        pen.point((x,y),fill='#f6dcc7')
    pen.ellipse((151,179,249,277),fill='#ffedb8')
    for layer,color in enumerate(['#b95472','#7c4064','#492e54','#231f40']):
        line=[(0,370)]
        for x in range(401):
            y=260+layer*29+sin(x*.027+layer)*12+sin(x*.105)*3
            y-=abs(200-x)*(.38+layer*.04)
            line.append((x,y+rng.randrange(4)))
        pen.polygon(line+[(400,370)],fill=color)
    for y in range(370,600):
        pen.line((0,y,400,y),fill=mix((231,118,113),(37,40,83),(y-370)/230))
        for i in range(3):
            x=rng.gauss(200,(y-360)*.2)
            pen.line((x,y,x+rng.randrange(1,13),y),fill=mix((255,223,145),(73,52,99),(y-370)/230))
    for x in range(0,400,4):
        if abs(x-200)<85: continue
        y=550-abs(200-x)*.53+rng.randrange(20)
        h=rng.randrange(25,140)
        for i in range(6):
            top=y-h+i*h*.12
            r=h*(.05+i*.018)
            pen.polygon([(x,top),(x-r,top+h*.4),(x+r,top+h*.4)],fill='#12182c')
        pen.rectangle((x-4,y,x+4,600),fill='#12182c')
    img.save(path)
