#define DESKTOP_TEST
#include "native/main.c"
void fixture(Job*j){(void)j;}
typedef int CURL;
#define CURLOPT_PROGRESSFUNCTION 1
#define CURLOPT_TIMEOUT 2
#define CURLOPT_WRITEDATA 3
#define CURLOPT_URL 4
#define CURLINFO_RESPONSE_CODE 5
#define CURLE_OK 0
static CURL*curl_easy_init(void){static CURL c;return &c;}
static void curl_easy_cleanup(CURL*c){(void)c;}
static void streamOpts(CURL*c){(void)c;}
static size_t receiveBlock(char*p,size_t a,size_t n,void*ctx){
 Block*b=ctx;free(b->buf);b->buf=malloc(n*a);b->len=n*a;memcpy(b->buf,p,b->len);return b->len;
}
static Block*currentBlock;
static char currentUrl[URLCAP];
static SDL_atomic_t downloaded;
static void setOpt(CURL*c,int key,void*val){
 if(key==3)currentBlock=val;
 if(key==4)CP(currentUrl,(char*)val);
}
#define curl_easy_setopt(c,k,v) setOpt(c,k,(void*)(v))
#define curl_easy_getinfo(c,k,p) (*(p)=200)
static int curl_easy_perform(CURL*c){
 char sample[8192]={0};snprintf(sample,sizeof sample,"%s",currentUrl);
 receiveBlock(sample,1,sizeof sample,currentBlock);SDL_AtomicAdd(&downloaded,1);return 0;
}
#include "native/buffer.h"
int main(void){
 SDL_SetMainReady();SDL_Init(SDL_INIT_TIMER);
 char video[]="#EXTM3U\n#EXTINF:5,\nv0\n#EXTINF:5,\nv1\n#EXTINF:5,\nv2\n#EXTINF:5,\nv3\n#EXTINF:5,\nv4\n#EXTINF:5,\nv5\n";
 char audio[]="#EXTM3U\n#EXTINF:5,\na0\n#EXTINF:5,\na1\n#EXTINF:5,\na2\n#EXTINF:5,\na3\n#EXTINF:5,\na4\n#EXTINF:5,\na5\n";
 Track v={.base="https://host/720p/",.raw.buf=video},a={.base="https://host/audio/",.raw.buf=audio};
 if(!parseTrack(&v)||!parseTrack(&a))return 2;
 Track*t[]={&v,&a};int idx[]={1,1};
 bufferStart();bufferNext(t,idx);
 for(int i=0;i<500&&SDL_AtomicGet(&downloaded)<8;i++)SDL_Delay(2);
 Block out={0};
 if(!reusePiece("https://host/720p/v2",&out)||!eq(out.buf,"https://host/720p/v2"))return 3;
 if(!reusePiece("https://host/audio/a2",&out)||!eq(out.buf,"https://host/audio/a2"))return 4;
 if(reusePiece("https://host/480p/v2",&out)||reusePiece("https://host/audio/a5",&out))return 5;
 bufferNext(t,idx);SDL_Delay(100);
 printf("Prefetch downloads for two passes: %d, expected 8\n",SDL_AtomicGet(&downloaded));
 if(SDL_AtomicGet(&downloaded)!=8)return 6;
 Block b={.buf=calloc(1024*1024,1),.len=1024*1024};
 for(int i=0;i<32;i++){char k[18];snprintf(k,sizeof k,"track-%d",i);stash(k,&b);if(mb.total>STREAM_BUDGET)return 7;}
 printf("memory under pressure: %d MiB\n",(int)(mb.total/1024/1024));
 bufferEnd();free(b.buf);free(out.buf);free(a.part);free(v.part);SDL_Quit();return 0;
}
