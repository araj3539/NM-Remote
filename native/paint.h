#include <time.h>
#define BG 0x090b11
#define TILE 0x20242e
#define FAINT 0x303642
#define WHITE 0xf9faff
#define DIM 0xb6bdcb
#define HOT 0xff4057
#define INK 0x0b0d13
static void color(unsigned c){SDL_SetRenderDrawColor(render,c>>16,c>>8,c,255);}
static void box(int x,int y,int w,int h,unsigned c){
 if(w<=0||h<=0)return;
 SDL_Rect r={x,y,w,h};color(c);SDL_RenderFillRect(render,&r);
}
static void rounded(int x,int y,int w,int h,int r,unsigned c){
 r=clamp(r,(w<h?w:h)/2);if(r>32)r=32;if(!r){box(x,y,w,h,c);return;}
 SDL_Rect q[65];int n=0;
 if(h>2*r)q[n++]=(SDL_Rect){x,y+r,w,h-2*r};
 for(int j=0;j<r;j++){
  int d=r-(int)(sqrtf(r*r-(r-j-.5f)*(r-j-.5f))+.5f);
  q[n++]=(SDL_Rect){x+d,y+j,w-2*d,1};q[n++]=(SDL_Rect){x+d,y+h-1-j,w-2*d,1};
 }
 color(c);SDL_RenderFillRects(render,q,n);
}
static void dot(int x,int y,int r,unsigned c){rounded(x-r,y-r,2*r,2*r,r,c);}
static void arrow(int x,int y,int dir,unsigned c){
 color(c);for(int i=-1;i<=1;i++){
  SDL_RenderDrawLine(render,x-dir*4+i,y-8,x+dir*4+i,y);
  SDL_RenderDrawLine(render,x+dir*4+i,y,x-dir*4+i,y+8);
 }
}
static void triangle(int x,int y,unsigned c){
 color(c);for(int i=0;i<17;i++)SDL_RenderDrawLine(render,x+i,y-10+i*10/17,x+i,y+10-i*10/17);
}
static void magnify(int x,int y,unsigned c){
 static SDL_Rect ring[64];static int cx=-999,cy;
 if(x!=cx||y!=cy){
  cx=x;cy=y;
  for(int k=0;k<64;k++){
   float a=k*6.283185f/64;ring[k]=(SDL_Rect){x+(int)(9*cosf(a)),y+(int)(9*sinf(a)),3,3};
  }
 }
 color(c);SDL_RenderFillRects(render,ring,64);
 for(int i=-1;i<=1;i++)SDL_RenderDrawLine(render,x+8+i,y+8,x+16+i,y+16);
}
static SDL_Texture*shades[3];
static void shade(int x,int y,int w,int h,int kind,int alpha){
 if(!shades[kind]){
  Uint32 pixels[256];
  for(int i=0;i<256;i++){float t=i/255.f;if(kind!=2)t=1-t;
   pixels[i]=((Uint32)(255*t*t*(3-2*t))<<24)|BG;}
  SDL_Surface*s=SDL_CreateRGBSurfaceFrom(pixels,kind?1:256,kind?256:1,32,kind?4:1024,0xff0000,0xff00,0xff,0xff000000);
  if(!s)return;
  shades[kind]=SDL_CreateTextureFromSurface(render,s);SDL_FreeSurface(s);
  if(!shades[kind])return;
  SDL_SetTextureBlendMode(shades[kind],SDL_BLENDMODE_BLEND);
 }
 SDL_Rect dst={x,y,w,h};SDL_SetTextureAlphaMod(shades[kind],alpha);SDL_RenderCopy(render,shades[kind],NULL,&dst);
}
typedef struct{char s[512];int px,w,h;SDL_Texture*t;} Label;
static Label labels[128];
static TTF_Font*fonts[160];
static unsigned ptr;
static TTF_Font*face(int px){
 int ix=abs(px)+(px<0?80:0);
 if(!fonts[ix])fonts[ix]=TTF_OpenFont(px<0?"Display.ttf":"Body.ttf",abs(px));
 if(!fonts[ix])fonts[ix]=TTF_OpenFont("font.ttf",abs(px));
 return fonts[ix];
}
static int measure(int px,const char*s){
 static struct{int px,w;char s[256];} cache[256];
 unsigned hash=(unsigned)px;for(const unsigned char*p=(const unsigned char*)s;*p;p++)hash=hash*33+*p;
 int i=hash%256;
 if(cache[i].px==px&&eq(cache[i].s,s))return cache[i].w;
 int w=0;if(*s&&face(px))TTF_SizeUTF8(face(px),s,&w,NULL);
 if(strlen(s)<sizeof cache[i].s){cache[i].px=px;CP(cache[i].s,s);cache[i].w=w;}
 return w;
}
static int backChar(const char*s,int n){if(n)n--;while(n>0&&(s[n]&192)==128)n--;return n;}
static void text(int x,int y,int px,int max,unsigned c,const char*s){
 if(!s||!*s||max<=0||!face(px))return;
 Label*l=NULL;
 for(int k=0;k<COUNT(labels);k++)if(labels[k].px==px&&eq(s,labels[k].s)){l=labels+k;break;}
 if(!l){
  l=&labels[ptr++%COUNT(labels)];if(l->t)SDL_DestroyTexture(l->t);memset(l,0,sizeof *l);
  l->px=px;CP(l->s,s);
  SDL_Surface*sf=TTF_RenderUTF8_Blended(face(px),l->s,(SDL_Color){255,255,255,255});if(!sf)return;
  l->t=SDL_CreateTextureFromSurface(render,sf);l->w=sf->w;l->h=sf->h;SDL_FreeSurface(sf);
 }
 if(!l->t)return;
 int width=clamp(l->w,max);
 if(l->w>max&&max>32&&!eq(s,"...")){
  char shortened[520];CP(shortened,l->s);int n=(int)strlen(shortened);
  do{n=backChar(shortened,n);strcpy(shortened+n,"...");}while(n&&measure(px,shortened)>max);
  text(x,y,px,max,c,shortened);return;
 }
 SDL_Rect a={0,0,width,l->h},b={x,y,width,l->h};
 SDL_SetTextureColorMod(l->t,c>>16,c>>8,c);SDL_RenderCopy(render,l->t,&a,&b);
}
static void center(int x,int y,int w,int h,int px,unsigned c,const char*s){
 TTF_Font*font=face(px);if(!font)return;
 int tw=measure(px,s);text(x+(tw>w-12?6:(w-tw)/2),y+(h-TTF_FontHeight(font))/2,px,w-12,c,s);
}
static int linesOf(const char*s,int px,int pixels,int limit,char line[][512]){
 int i=0;
 while(*s&&i<limit){
  while(*s==' '||*s=='\n'||*s=='\r')s++;if(!*s)break;
  int len=clamp((int)strcspn(s,"\r\n"),500);
  while(len>0&&(s[len]&192)==128)len--;
  if(!len)break;
  memcpy(line[i],s,len);line[i][len]=0;
  if(measure(px,line[i])>pixels){
   int lo=0,hi=len;
   while(lo+1<hi){
    int n=(lo+hi)/2,k=n;while(k>0&&(s[k]&192)==128)k--;
    char ch=line[i][k];line[i][k]=0;int width=measure(px,line[i]);line[i][k]=ch;
    if(width<=pixels)lo=n;else hi=n;
   }
   while(lo>0&&(s[lo]&192)==128)lo--;
   if(!lo)break;len=lo;
   while(len&&s[len]!=' ')len--;if(len<lo/2)len=lo;
   line[i][len]=0;
  }
  s+=len;if(*s&&i==limit-1){
   while(len>0&&measure(px,line[i])+measure(px,"...")>pixels){
    int k=len;while(k>0&&line[i][k-1]!=' ')k--;
    len=k>0?k-1:backChar(line[i],len);line[i][len]=0;
   }
   strcat(line[i],"...");
  }i++;
 }
 return i;
}
static int paragraph(int x,int y,int px,int w,int step,int limit,unsigned c,const char*s){
 char lines[6][512];int n=linesOf(s,px,w,limit,lines);
 for(int j=0;j<n;j++)text(x,y+step*j,px,w,c,lines[j]);return y+n*step;
}
static void brand(int x,int y){
 SDL_Rect q[56];
 for(int j=0;j<28;j++){
  int z=(j>13?27-j:j);q[j]=(SDL_Rect){x+z,y+j,9,1};q[j+28]=(SDL_Rect){x+z+13,y+j,6,1};
 }
 color(HOT);SDL_RenderFillRects(render,q,28);color(0xff8290);SDL_RenderFillRects(render,q+28,28);
 text(x+41,y-5,-27,190,WHITE,"NetMirror");
}
typedef struct{char url[360];SDL_Texture*t;unsigned used;int busy;Uint32 created;} Art;
static Art art[76];static unsigned tick;
static int slideAllowed(const char*url){
 if(!https(url)||strlen(url)>=359)return 0;
 const char*path=strchr(url+8,'/');
 if(!path||path-url<20||strncmp(path,"/dnm/api/",9))return 0;
 return !memcmp(path-11,".nflxso.net",11);
}
static Art*requested;
static SDL_Texture*imageFor(const char*pat,const char*id){
 requested=NULL;
 int slide=slideAllowed(pat);if((!slide&&strncmp(pat,"https://imgcdn.kim/",19))||!valid(id))return NULL;
 char url[360];const char*slot=strstr(pat,"------------------");
 if(slot)snprintf(url,sizeof url,"%.*s%s%s",(int)(slot-pat),pat,id,slot+18);else CP(url,pat);
 int big=wideArt(url),k=-1;
 for(int i=big?0:4;i<(big?4:COUNT(art));i++){
  if(eq(art[i].url,url)){
   if(art[i].busy||art[i].t||SDL_GetTicks()-art[i].created<15000){
    art[i].used=++tick;requested=&art[i];return art[i].t;
   }
   k=i;break;
  }
  if(!art[i].busy&&(k<0||art[i].used<art[k].used))k=i;
 }
 if(k<0)return NULL;
 for(int i=0;i<COUNT(pic);i++)if(!pic[i].thread){
  Art*a=art+k;if(a->t)SDL_DestroyTexture(a->t);memset(a,0,sizeof *a);CP(a->url,url);
  a->used=++tick;a->created=SDL_GetTicks();start(pic+i,POSTER,url,k);a->busy=pic[i].thread!=NULL;requested=a;break;
 }
 return NULL;
}
static void picture(SDL_Texture*t,int x,int y,int w,int h){
 if(!t)return;SDL_Rect dest={x,y,w,h};SDL_RenderCopy(render,t,NULL,&dest);
}
static int focusRow(void);
static int focusCol(void);
static const char*displayID(void){
 if(!total)return "";
 if(zone!=2&&featureN)return featured[feature].id;
 return rows[focusRow()].items[focusCol()].id;
}
static float smooth(float a,float b){
 static Uint32 stampMs;static float rate;
 Uint32 now=SDL_GetTicks();if(stampMs!=now){float dt=clamp((int)(now-stampMs),60);rate=1-expf(-dt/71.f);stampMs=now;}
 return fabsf(a-b)<.006f?b:a+(b-a)*rate;
}
