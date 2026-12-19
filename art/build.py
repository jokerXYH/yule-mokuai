# Original pixel sprites. Run from the repository root with Pillow.
from PIL import Image,ImageDraw
import random as r
r.seed(14)
K='302446'; W='fffdf3'
def new(w=40,h=40,bg=None):
 global im,d
 im=Image.new('RGBA',(w,h),'#'+bg if bg else None);d=ImageDraw.Draw(im)
def box(x,y,w,h,c):
 d.rectangle((x,y,x+w-1,y+h-1),'#'+c)
def poly(a,c):d.polygon(a,'#'+c)
def oval(x,y,w,h,c):d.ellipse((x,y,x+w-1,y+h-1),'#'+c)
def save(name):im.save('web/'+name+'.png',optimize=True)
def tile(x,y,s,c,b):
 box(x+2,y,s-4,s,K);box(x,y+2,s,s-4,K);box(x+1,y+1,s-2,s-2,K)
 box(x+2,y+2,s-4,s-4,b);box(x+2,y+2,s-4,s-7,c);box(x+3,y+3,4,2,W);box(x+3,y+5,2,2,W)
colors=[('ff6877','d03667'),('ffcf42','ee8229'),('59e5a0','26ab86'),('7dcfff','4676db'),('c393ff','8852dd')]
new()
for i in range(4):tile(3+i%2*17,3+i//2*17,17,*colors[i])
save('colors')
def gem(x,y,c,b):
 poly([(x,y+5),(x+4,y),(x+13,y),(x+17,y+5),(x+17,y+8),(x+9,y+17),(x+8,y+17),(x,y+8)],K)
 poly([(x+2,y+6),(x+5,y+2),(x+12,y+2),(x+15,y+6),(x+9,y+14)],b)
 poly([(x+2,y+6),(x+5,y+2),(x+12,y+2),(x+15,y+6)],c)
 poly([(x+6,y+6),(x+11,y+6),(x+9,y+13)],c);box(x+6,y+3,4,2,W)
new();gem(1,18,*colors[4]);gem(20,18,*colors[3]);gem(11,3,*colors[0]);save('gems')
new()
for x,y,c in [(3,6,3),(16,14,4)]:
 tile(x,y,21,*colors[c]);box(x+2,y+5,17,12,colors[c][0])
poly([(26,17),(28,22),(33,24),(28,26),(26,31),(24,26),(19,24),(24,22)],W);save('memo')
new()
for x,y,i in [(2,24,1),(14,24,1),(26,24,1),(14,12,1),(26,7,2),(2,3,0)]:tile(x,y,12,*colors[i])
save('blocks')
new()
for x,y in [(4,17),(14,17),(24,17),(24,7)]:
 box(x,y,12,12,K);box(x+2,y+2,8,8,'5ddd82');box(x+2,y+8,8,2,'2aaa77')
tile(2,15,17,'92ed57','37bb74')
for x in [6,13]:box(x,20,2,4,K)
box(9,32,3,4,'f04d68');save('snake')
new()
for x,y,w,h in [(5,10,30,19),(2,15,36,17),(6,8,10,24),(24,8,10,24),(4,23,10,12),(26,23,10,12)]:box(x,y,w,h,K)
for x,y,w,h in [(6,13,28,14),(4,17,32,13),(8,10,6,22),(26,10,6,22),(6,24,6,9),(28,24,6,9)]:box(x,y,w,h,'9362ff')
box(7,13,26,11,'bc9bff');box(10,15,4,11,K);box(7,18,10,4,K)
for x,y,c in [(23,20,'ff627e'),(29,15,'ffe562')]:oval(x-1,y-1,7,7,K);oval(x,y,5,5,c)
save('logo')
newicon=Image.new('RGBA',(50,50),'#fff4ca');newicon.alpha_composite(im,(5,5))
for size in (192,512):newicon.resize((size,size),0).save('web/app%d.png'%size)
def tower(x,y):
 def a(i,j,w,h,c):box(x+i,y+j,w,h,c)
 a(14,0,2,11,K);a(16,1,10,6,K);a(16,2,8,4,'ff485d')
 a(5,18,20,22,K);a(3,35,24,5,K);a(7,20,16,15,'af94be');a(7,21,11,14,'fff0c8')
 for j in [23,28,33]:
  a(8+(j%3)*3,j,4,2,'e2bdaa');a(20,j-2,3,2,'876f9d')
 a(12,25,6,8,K);a(13,24,4,2,K);a(13,26,2,5,'624469')
 a(5,36,20,2,'c8b1c4');a(5,36,12,2,'fff2d6')
 for j in range(6):
  a(12-j*2,8+j*2,6+j*4,4,K);a(14-j*2,9+j*2,2+j*4,2,'ac3156');a(14-j*2,9+j*2,2+j*2,2,'fa4e50');a(14-j*2,9+j*2,2,2,'ff9b51')
 a(1,20,28,2,K)
new();tower(5,0);save('tower')
def slime(c,b,name):
 new(24,20)
 oval(1,1,22,19,K);box(0,10,24,7,K);box(3,16,18,4,K)
 oval(2,3,20,15,b);box(2,12,20,4,b);box(4,14,16,4,b);oval(3,3,17,13,c)
 for x in [6,13]:box(x,9,2,4,K)
 box(4,13,3,1,'ff94a2');box(15,13,3,1,'ff94a2');box(7,5,4,2,W)
 save(name);return im
green=slime('aff65a','51bc70','green');purple=slime('ce96ff','9551e5','purple')
new(360,94,'86d6ff')
for y,c in enumerate(['96deff','a9e6ff','bfeeff','d6f6ff']):box(0,15+y*13,360,60,c)
for x,y,s in [(1,47,7),(110,11,5),(161,30,11),(232,13,6),(303,24,10),(340,6,4),(20,9,4),(71,37,6)]:
 for i in range(5):oval(x+i*s,y-([0,1,2,1,0][i]*s//2),s*2,s*2,W)
 box(x,y+s,6*s,s,W);box(x-4,y+s*2,6*s+10,2,'e5f6ff')
for x in range(-20,380,20):
 h=r.randint(9,27);poly([(x-22,68),(x,68-h),(x+27,68)],'83c5ec');poly([(x,68-h),(x+27,68),(x+7,68)],'67abda')
 if h>18:poly([(x,68-h),(x-6,75-h),(x,73-h),(x+8,75-h)],'e5faff')
for x in range(-4,370,6):
 y=r.randint(50,61);oval(x-8,y,23,24,'3b9f9c');oval(x-7,y+1,17,12,'6bc680')
box(0,65,360,29,'94dd57')
for i in range(400):box(r.randrange(360),r.randrange(66,94),r.randint(1,5),1,r.choice(['64bd49','c4f86b']))
poly([(215,67),(360,67),(360,82),(285,79),(249,94),(186,94),(251,75)],'ffce77')
for i in range(90):box(r.randrange(236,360),r.randrange(69,78),3,1,'eda455')
for x,y in [(176,43),(327,39),(345,49),(147,51)]:
 box(x+9,y+12,5,18,'754161')
 for i in range(3):
  oval(x-i*2,y+6*i,22+4*i,13,'24616c');oval(x+1-i*2,y+6*i,20+4*i,10,'29a568');oval(x+2-i*2,y+6*i,14+3*i,6,'92dc46')
for x,y in [(214,68),(280,72),(310,69),(343,83)]:oval(x-5,y-3,33,7,'759448')
im.alpha_composite(Image.open('web/tower.png').resize((64,64),0),(194,6))
for x,y,p,s in [(307,56,purple,20),(270,56,green,29),(317,66,green,33),(244,73,purple,24)]:im.alpha_composite(p.resize((s,round(s*.83)),0),(x,y))
for x in list(range(0,183,4))+list(range(286,360,4)):
 y=r.randint(85,93);oval(x-6,y,14,15,'28605c');oval(x-5,y+2,12,10,'36ac61')
 if r.random()<.26:box(x,y-2,3,3,'ff7384');box(x+1,y-1,1,1,'ffea53')
save('world')
