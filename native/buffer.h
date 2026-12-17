/* Small playback-only cache. Keys are complete resolved segment URLs so that
   two profiles or audio tracks never reuse data just because timestamps match. */
#define STREAM_BUDGET (10u*1024*1024)
typedef struct {char key[URLCAP];char*data;size_t len;unsigned serial;} Piece;
typedef struct {
 SDL_mutex *lock;SDL_Thread *thread;SDL_atomic_t stop;
 Piece ring[24];unsigned serial;size_t total;
 char active[URLCAP],todo[12][URLCAP];int n,head;
} MediaBuffer;
static MediaBuffer mb;
static int locatePiece(const char*link){
 for(int i=0;i<COUNT(mb.ring);i++)if(mb.ring[i].data&&eq(mb.ring[i].key,link))return i;
 return -1;
}
static int oldestPiece(int emptyOK){
 int k=-1;
 for(int i=0;i<COUNT(mb.ring);i++){
  if(!mb.ring[i].data){if(emptyOK)return i;continue;}
  if(k<0||mb.ring[i].serial<mb.ring[k].serial)k=i;
 }
 return k;
}
static void dropPiece(int i){
 Piece*p=mb.ring+i;mb.total-=p->len;free(p->data);p->data=NULL;p->len=0;
}
static void stash(const char*key,Block*b){
 if(!mb.lock||!b->len||b->len>4*1024*1024||strlen(key)>=URLCAP)return;
 SDL_LockMutex(mb.lock);
 if(locatePiece(key)<0){
  while(mb.total+b->len>STREAM_BUDGET)dropPiece(oldestPiece(0));
  int i=oldestPiece(1);dropPiece(i);Piece*p=mb.ring+i;
  p->data=malloc(b->len);
  if(p->data){
   memcpy(p->data,b->buf,b->len);p->len=b->len;mb.total+=p->len;
   CP(p->key,key);p->serial=++mb.serial;
  }
 }
 SDL_UnlockMutex(mb.lock);
}
static int reusePiece(const char*key,Block*out){
 if(!mb.lock)return 0;
 int found=0;
 SDL_LockMutex(mb.lock);
 int i=locatePiece(key);
 if(i>=0){
  Piece*p=mb.ring+i;out->len=0;
  found=receiveBlock(p->data,1,p->len,out)==p->len;
  p->serial=++mb.serial;
 }
 SDL_UnlockMutex(mb.lock);return found;
}
static int fetchingPiece(const char*url){
 if(!mb.thread)return 0;
 SDL_LockMutex(mb.lock);int active=eq(mb.active,url);SDL_UnlockMutex(mb.lock);
 return active;
}
static int stopAhead(void*u,double a,double b,double c,double d){
 (void)u;(void)a;(void)b;(void)c;(void)d;
 return GET(stop)||GET(seek)||SDL_AtomicGet(&mb.stop);
}
static int aheadLoop(void*u){
 (void)u;
 CURL*c=curl_easy_init();if(!c)return 1;
 streamOpts(c);curl_easy_setopt(c,CURLOPT_PROGRESSFUNCTION,stopAhead);
 curl_easy_setopt(c,CURLOPT_TIMEOUT,7L);
 Block b={0};curl_easy_setopt(c,CURLOPT_WRITEDATA,&b);
 while(!SDL_AtomicGet(&mb.stop)&&!GET(stop)){
  char link[URLCAP]={0};
  SDL_LockMutex(mb.lock);
  while(mb.head<mb.n){
   const char*url=mb.todo[mb.head++];
   if(locatePiece(url)<0){CP(link,url);break;}
  }
  CP(mb.active,link);SDL_UnlockMutex(mb.lock);
  if(!*link||GET(seek)){SDL_Delay(40);continue;}
  b.len=0;curl_easy_setopt(c,CURLOPT_URL,link);long status=0;
  if(curl_easy_perform(c)==CURLE_OK){
   curl_easy_getinfo(c,CURLINFO_RESPONSE_CODE,&status);
   if(status==200&&b.len>=376)stash(link,&b);
  }
 }
 free(b.buf);curl_easy_cleanup(c);return 0;
}
static void bufferStart(void){
 mb.lock=SDL_CreateMutex();if(mb.lock)mb.thread=SDL_CreateThread(aheadLoop,"next-media",NULL);
}
static void bufferEnd(void){
 SDL_AtomicSet(&mb.stop,1);
 if(mb.thread)SDL_WaitThread(mb.thread,NULL);
 for(int i=0;i<COUNT(mb.ring);i++)dropPiece(i);
 if(mb.lock)SDL_DestroyMutex(mb.lock);
 memset(&mb,0,sizeof mb);
}
static void bufferNext(Track**tracks,const int*next){
 if(!mb.thread)return;
 SDL_LockMutex(mb.lock);mb.n=mb.head=0;
 for(int i=0;i<6;i++)for(int a=0;a<2;a++){
  Track*t=tracks[a];int j=next[a]+i;
  if(j>=t->n||t->part[j].at-t->part[next[a]].at>=18500000)continue;
  if(resolve(mb.todo[mb.n],t->base,t->part[j].url))mb.n++;
 }
 SDL_UnlockMutex(mb.lock);
}
