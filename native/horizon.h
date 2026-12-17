/* The loading art uses small, lazily built textures. The TV only composites
   cached layers while an image request is outstanding. */
typedef struct {unsigned top,sky,glow,light,ridge;int sunX,sunY,radius;} Dusk;
static const Dusk skies[]={
 {0x100f29,0x694066,0xff805f,0xffe3ae,0x552942,158,65,17},
 {0x080f24,0x274f7e,0x55dddb,0xd6fff8,0x164762,63,54,12},
 {0x17142d,0x754899,0xec8db8,0xffdfd5,0x4a3267,125,62,20},
 {0x0b1427,0x335d9c,0xf3b880,0xffefc7,0x34426a,170,63,13},
 {0x0b1129,0x3c3889,0x9e98ff,0xffedff,0x302860,80,60,16},
 {0x160e22,0x843853,0xfa6479,0xffedc8,0x552438,111,57,14}
};
static SDL_Texture*scenes[COUNT(skies)],*ribbon;
static Uint32 sceneHash(Uint32 i){
 i^=i>>16;i*=0x7feb352du;i^=i>>15;i*=0x846ca68bu;return i^(i>>16);
}
static unsigned tint(unsigned a,unsigned b,int w){
 unsigned t=clamp(w,256);
 unsigned rb=((a&0xff00ff)*(256-t)+(b&0xff00ff)*t)>>8;
 unsigned g=((a&0xff00)*(256-t)+(b&0xff00)*t)>>8;
 return (rb&0xff00ff)|(g&0xff00);
}
static int jag(int x,int n,int seed){
 int i=x/n;int a=sceneHash(seed+i)&255,b=sceneHash(seed+i+1)&255;
 return a+(b-a)*(x%n)/n-128;
}
static SDL_Texture*artTexture(Uint32*map,int w,int h){
 SDL_Surface*sf=SDL_CreateRGBSurfaceFrom(map,w,h,32,4*w,0xff0000,0xff00,0xff,0xff000000);
 if(!sf)return NULL;
 SDL_Texture*t=SDL_CreateTextureFromSurface(render,sf);SDL_FreeSurface(sf);
 if(t)SDL_SetTextureBlendMode(t,SDL_BLENDMODE_BLEND);
 return t;
}
static SDL_Texture*landscape(int mode){
 if(scenes[mode])return scenes[mode];
 enum {W=224,H=126};
 Uint32*map=malloc(W*H*sizeof *map);if(!map)return NULL;
 const Dusk*p=skies+mode;int sx=p->sunX,sy=p->sunY;
 int lake=mode%2==0||mode==5;
 for(int x=0;x<W;x++){
  int rim=abs(x-sx),ridge[4];
  for(int j=0;j<4;j++){
   int seed=mode*71+j*13;
   int rough=jag(x,39,seed)/10+jag(x,16,seed+940)/22+jag(x,6,seed+10)/38+jag(x,2,seed+302)/68;
   ridge[j]=86+9*j-rim*(j+3)/15+rough;
  }
  for(int y=0;y<H;y++){
   unsigned v=sceneHash(y*W+x+mode*53789);
   int d=(x-sx)*(x-sx)+(y-sy)*(y-sy);
   unsigned c=tint(p->top,p->sky,y*3);
   c=tint(c,p->glow,clamp(y-22,65)*3+180*1100/(d+1100)-42);
   c=tint(c,p->light,70*280/(d+280));
   if(y<54&&(v&255)==1)c=tint(c,0xffffff,54+(v>>25));
   int edge=p->radius*p->radius-d;
   if(edge>=-p->radius)c=tint(c,tint(p->light,p->glow,(y-sy+p->radius)*4),128+edge*9);
   if(lake&&y>=91){
    int delta=y-91,band=abs(x-sx+(int)(sceneHash(y*43)%25)-12);
    c=tint(p->ridge,0x0c1126,delta*8);
    c=tint(c,p->glow,(int)(v%30)+1800/(band+12)-delta*3);
    if(band<4+delta/4&&(v&7)<5)c=tint(c,p->light,164-delta*5);
   }
   for(int j=0;j<4;j++)if(y>=ridge[j]){
    if(lake&&j<3&&y>=91+j*3)continue;
    c=tint(p->ridge,0x070a16,j*73);
    if(j<3)c=tint(c,p->glow,32-j*13+clamp(y-ridge[j],20));
   }
   c=tint(c,0x060916,clamp(y-98,28)*3+(x-112)*(x-112)/260);
   map[y*W+x]=0xff000000u|c;
  }
 }
 scenes[mode]=artTexture(map,W,H);free(map);return scenes[mode];
}
static void sheen(int x,int y,int w,int h,int offset){
 if(!ribbon){
  Uint32 pixels[96*32];
  for(int j=0;j<32;j++)for(int i=0;i<96;i++){
   int t=clamp(33-abs(i-62+j),33);
   pixels[j*96+i]=((Uint32)(t*t/26)<<24)|0xeaf5ff;
  }
  ribbon=artTexture(pixels,96,32);
 }
 if(!ribbon)return;
 int period=2350;int p=(SDL_GetTicks()+offset)%period;
 if(p>1450)return;
 int sx=(p*(w+96))/1450-96,left=sx<0?-sx:0,right=clamp(w-sx,96);
 if(left>=right)return;
 SDL_Rect src={left,0,right-left,32},dst={x+sx+left,y,right-left,h};
 SDL_RenderCopy(render,ribbon,&src,&dst);
}
static unsigned posterStyle(const char*id){
 unsigned h=2166136261u;while(*id){h^=(unsigned char)*id++;h*=16777619u;}return sceneHash(h);
}
static void waitingArt(int x,int y,int w,int h,unsigned seed,const char*label,int focusCard,int failed){
 SDL_Texture*scene=landscape(seed%COUNT(skies));
 if(scene){
  SDL_SetTextureAlphaMod(scene,focusCard?242:194);picture(scene,x,y,w,h);
  SDL_SetTextureAlphaMod(scene,255);
 }else box(x,y,w,h,TILE);
 if(!failed)sheen(x,y,w,h,(int)(seed%620));
 /* Search cards have a separate caption and a platform badge. */
 if(!label)return;
 if(*label){
  shade(x,y+h-63,w,64,2,255);
  text(x+11,y+h-32,-16,w-19,WHITE,label);
 }else if(failed){
  shade(x,y+h-52,w,53,2,240);center(x,y+h-40,w,36,16,WHITE,"View details");
 }else{
  /* Small animated light marks remain distinct from actual poster art. */
  int tm=(SDL_GetTicks()/7+seed%150)%180;
  for(int i=0;i<3;i++){
   int d=abs(tm-50-i*28);
   unsigned c=tint(0x8588a0,0xffffff,250-d*6);
   dot(x+w/2-10+i*10,y+h-17,2+(d<16),c);
  }
 }
}
static SDL_Texture*opening;
static int triedOpening;
static void intro(void){
 Uint32 ms=SDL_GetTicks()-launchedAt;
 if(!triedOpening){
  triedOpening=1;
  SDL_Surface*bg=IMG_Load("dusk.jpg");
  if(bg){opening=SDL_CreateTextureFromSurface(render,bg);SDL_FreeSurface(bg);}
 }
 SDL_Texture*scene=opening?opening:landscape(0);
 if(scene){
  SDL_SetTextureBlendMode(scene,SDL_BLENDMODE_BLEND);SDL_SetTextureAlphaMod(scene,190);picture(scene,0,0,1280,720);SDL_SetTextureAlphaMod(scene,255);
 }
 shade(0,0,1280,350,1,144);shade(0,368,1280,352,2,245);
 int size=54,width=measure(-size,"NetMirror"),x=(1280-width-86)/2;
 for(int i=0;i<2;i++){
  int delta=(int)(2.f*sinf((float)(ms%1600)*.003927f-i*.6f));
  for(int j=0;j<52;j++){
   int inset=j<26?j:51-j;
   box(x+delta+inset+24*i,307+j,i?12:17,1,i?0xff8794:HOT);
  }
 }
 text(x+82,295,-size,440,WHITE,"NetMirror");
 int span=144;rounded(640-span/2,400,span,4,2,0x5b435b);
 int dx=(int)(54.f*(1.f-cosf((ms%1400)*.004488f)));
 rounded(640-span/2+dx,400,36,4,2,HOT);
 if(ms>2100)center(0,607,1280,46,18,DIM,"Red   Enter a TV code manually");
}
