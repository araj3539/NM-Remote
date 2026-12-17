/* Build in place of test.c, using the same desktop libraries. A generated
   BMP stands in for a CDN response. No connection or identity is needed. */
#define DESKTOP_TEST
#include "main.c"
static unsigned char bmp[8192];
static int bytes;
void fixture(Job*j){
 if(j->op!=POSTER)return;
 j->data=malloc(bytes+1);memcpy(j->data,bmp,bytes);j->size=bytes;
}
static int card(int k){
 char id[48];snprintf(id,sizeof id,"%d",k);
 for(int i=0;i<1000;i++){
  if(imageFor("https://imgcdn.kim/poster/341/------------------.jpg",id))return 1;
  SDL_Delay(1);pump();
 }
 return 0;
}
int main(void){
 SDL_SetMainReady();SDL_SetHint("SDL_VIDEODRIVER","dummy");
 if(SDL_Init(SDL_INIT_VIDEO|SDL_INIT_TIMER))return 1;
 win=SDL_CreateWindow("cache test",0,0,1280,720,SDL_WINDOW_HIDDEN);
 render=SDL_CreateRenderer(win,-1,SDL_RENDERER_SOFTWARE);
 SDL_Surface*sf=SDL_CreateRGBSurfaceWithFormat(0,42,25,32,SDL_PIXELFORMAT_ARGB8888);
 SDL_RWops*out=SDL_RWFromMem(bmp,sizeof bmp);
 if(!render||!sf||!out||SDL_SaveBMP_RW(sf,out,0))return 2;
 bytes=(int)SDL_RWtell(out);SDL_RWclose(out);SDL_FreeSurface(sf);
 for(int i=0;i<130;i++)if(!card(i))return 3;
 unsigned initial=artNetwork;
 for(int i=129;i>=0;i--)if(!card(i))return 4;
 printf("130 unique cards, %u initial requests, %u repeated requests, %u from compressed bytes, %u still rendered\n",
  initial,artNetwork-initial,artReuse,130-artReuse);
 return !(initial==130&&artNetwork==initial&&artReuse==58);
}
