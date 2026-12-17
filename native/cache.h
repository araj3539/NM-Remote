/* Compressed image data stays in process memory. Only the UI thread owns
   the LRU. Workers receive private copies, never a pointer into an evictable entry. */
static int allowedDimensions(unsigned w,unsigned h){
 return w&&h&&w<=4096&&h<=4096&&(uint64_t)w*h<=4200000;
}
static unsigned big32(const unsigned char*p){
 return ((unsigned)p[0]<<24)|((unsigned)p[1]<<16)|((unsigned)p[2]<<8)|p[3];
}
static int artHeaderOK(const unsigned char*b,size_t n){
 if(n<8)return 0;
 if(!memcmp(b,"\x89PNG\r\n\x1a\n",8))
  return n>=24&&!memcmp(b+12,"IHDR",4)&&allowedDimensions(big32(b+16),big32(b+20));
 if(b[0]!=255||b[1]!=216)return 1;
 size_t p=2;
 while(p+4<=n){
  if(b[p++]!=255)return 0;
  while(p<n&&b[p]==255)p++;
  if(n-p<3)return 0;
  unsigned tag=b[p++],len=(unsigned)b[p]*256+b[p+1];
  if(len<2||len>n-p||tag==218||tag==217)return 0;
  if(tag>=192&&tag<=207&&tag!=196&&tag!=200&&tag!=204)
   return len>=8&&allowedDimensions(b[p+5]*256+b[p+6],b[p+3]*256+b[p+4]);
  p+=len;
 }
 return 0;
}
#define ART_BUDGET (9u*1024*1024)
typedef struct{char url[360];char*bytes;size_t len;Uint32 used;} StoredImage;
static StoredImage compressed[512];
static size_t stored;
static Uint32 artClock,artReuse,artNetwork;
static int oldestArt(int emptyOK){
 int k=-1;
 for(int i=0;i<COUNT(compressed);i++){
  if(!compressed[i].bytes){if(emptyOK)return i;continue;}
  if(k<0||compressed[i].used<compressed[k].used)k=i;
 }
 return k;
}
static void forgetArt(int i){
 StoredImage*e=compressed+i;stored-=e->len;free(e->bytes);memset(e,0,sizeof *e);
}
static void keepArt(Job*j){
 if(j->cached||!j->data||!j->size||j->size>600*1024||strlen(j->url)>=360)return;
 while(stored+j->size>ART_BUDGET)forgetArt(oldestArt(0));
 int i=oldestArt(1);forgetArt(i);StoredImage*e=compressed+i;
 CP(e->url,j->url);e->len=j->size;e->bytes=j->data;e->used=++artClock;
 stored+=j->size;j->data=NULL;j->size=0;
}
static void recallArt(Job*j){
 for(int i=0;i<COUNT(compressed);i++){
  StoredImage*e=compressed+i;
  if(!e->bytes||!eq(j->url,e->url))continue;
  j->data=malloc(e->len+1);if(!j->data)break;
  memcpy(j->data,e->bytes,e->len);j->size=e->len;j->data[e->len]=0;
  j->cached=1;e->used=++artClock;artReuse++;return;
 }
 artNetwork++;
}
static int wideArt(const char*url){
 return strstr(url,"/poster/h/")||strstr(url,"/pv/c/")||strstr(url,"/hs/h/")||strstr(url,".nflxso.net/");
}
static void resizeArt(Job*j){
 SDL_Surface*in=j->image;if(!in||in->w>2304||in->h>1536)return;
 int big=wideArt(j->url),w=big?896:224,h=big?504:126;
 if(in->w<=w&&in->h<=h)return;
 SDL_Surface*out=SDL_CreateRGBSurface(0,w,h,32,0xff0000,0xff00,0xff,0);
 if(!out)return;
 SDL_Rect src={0,0,in->w,in->h},dst={0,0,w,h};
 if(in->w*9<in->h*12){
  dst.w=h*in->w/in->h;dst.x=(w-dst.w)/2;
  SDL_FillRect(out,NULL,0x171d28);
 }
 if(SDL_BlitScaled(in,&src,out,&dst)==0){j->image=out;SDL_FreeSurface(in);}
 else SDL_FreeSurface(out);
}
