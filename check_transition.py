# Compare the two production playback loops with a deterministic mock server
# and decoder. Only test footage is read. No network connection is made.
from pathlib import Path
from zipfile import ZipFile
import sys
old = len(sys.argv)>1 and sys.argv[1]=='before'
p = (ZipFile(sys.argv[2] if len(sys.argv)>2 else '../outputs/NM-Remote-0.6.1-source.zip').read('native/player.h').decode()
     if old else Path('native/player.h').read_text())
p=p.replace('\r\n','\n')
p=p[:p.index('#endif\n#include "captions.h"')]
p=p.replace('#include "stream.h"','#include "native/stream.h"')
p=p.replace('#include <SDL_webOS.h>','').replace('SDL_webOSCursorVisibility(show?SDL_TRUE:SDL_FALSE);','')
p=p.replace('#include "decoder.h"',r'''
typedef int CURL;
static CURL *curl_easy_init(void){static int c;return &c;}
#define curl_easy_cleanup(...) ((void)0)
#define curl_easy_setopt(...) ((void)0)
#define OLD_BUILD '''+str(int(old))+r'''
static int stage=0,expected=720,actual=0,bad=0,opens=0,flushes=0;
static struct {
 void *obj; int plane,started,requested;
 SDL_atomic_t seen,failed,ended,lastMs,drops;
#if !OLD_BUILD
 LoadedFormat loaded;
#endif
} dec;
static int nop(void*ptr){return 1;}
static struct {int (*pause)(void*),(*play)(void*),(*eos)(void*);} lg={nop,nop,nop};
static void announce(void){}
static void planeState(int s){}
static void closeDecoder(void){memset(&dec,0,sizeof dec);}
static int resetPipeline(void){
 flushes++;SDL_AtomicSet(&dec.seen,0);SDL_AtomicSet(&dec.lastMs,0);
 printf("Reuse decoder %dp for %dp\n",actual,expected);
 return 1;
}
static const char*startDecoder(int w,int h,int fps,Chunk*c){
 actual=h;opens++;dec.obj=&dec;dec.requested=dec.started=1;
 printf("Load %dx%d\n",w,h);return NULL;
}
static int submit(Chunk*c,int audio,int64_t us){
 c->i++;if(audio)return 1;
 if(actual!=expected)bad++;
 SDL_AtomicSet(&dec.lastMs,(int)(us/1000));SDL_AtomicAdd(&dec.seen,1);
 if(us>1700000){
  if(stage==0){stage=1;SET(quality,0);SET(moving,1);SET(seek,1);}
  else if(stage==2){stage=3;SET(moving,1);SET(seek,1);}
  else if(stage==3){stage=4;SET(stop,1);}
 }
 return 1;
}
''')
p=p[:p.index('static void streamOpts(')]+r'''
static void streamOpts(CURL*c){}
static void bufferStart(void){}
static void bufferNext(Track**t,int*i){}
static void bufferEnd(void){}
static void stash(const char*s,Block*b){}
static int reusePiece(const char*s,Block*b){return 0;}
static int fetchingPiece(const char*s){return 0;}
static int fetch(CURL*c,Block*r,const char*url,char*base){
 r->len=0;
 if(base){
  snprintf(base,URLCAP,"%s",url);
  const char*response=strstr(url,"master")?
   "#EXTM3U\n#EXT-X-STREAM-INF:RESOLUTION=1920x1080\n1080.m3u8\n#EXT-X-STREAM-INF:RESOLUTION=1280x720\n720.m3u8\n":
   strstr(url,"1080")?"#EXTM3U\n#EXTINF:6,\nswitch1080.ts\n":"#EXTM3U\n#EXTINF:6,\nswitch720.ts\n";
  return receiveBlock((char*)response,1,strlen(response),r)==strlen(response);
 }
 expected=strstr(url,"1080")?1080:720;
 if(stage==1&&expected==1080){
  puts("Cancel first 1080p segment with a second seek");stage=2;SET(seek,1);return 0;
 }
 FILE*f=fopen(expected==1080?"switch1080.ts":"switch720.ts","rb");if(!f)exit(2);
 char data[8192];size_t n;
 while((n=fread(data,1,sizeof data,f)))if(receiveBlock(data,1,n,r)!=n)exit(3);
 fclose(f);return 1;
}
'''+p[p.index('static int readPart('):]
p=r'''
#define SDL_MAIN_HANDLED
#include <SDL.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <ctype.h>
#include <stddef.h>
#define COUNT(a) ((int)(sizeof(a)/sizeof(*a)))
#define CP(d,s) snprintf(d,sizeof(d),"%s",(s))
static int eq(const char*a,const char*b){return !strcmp(a,b);}
static int printable(const char*s){while(*s)if(*s++<32)return 0;return 1;}
'''+p+r'''
#endif
int main(void){
 SDL_SetMainReady();SDL_Init(SDL_INIT_TIMER);
 CP(player.url,"https://example.invalid/master.m3u8");
 playThread(NULL);
 printf("stage=%d wrong-size video submissions=%d loads=%d reuses=%d %s\n",stage,bad,opens,flushes,player.error);
 return !(stage==4&&(OLD_BUILD?(bad>0&&opens==1):(bad==0&&opens==2&&flushes==1)));
}
'''
Path("transition_compare.c").write_text(p)
