#include "stream.h"
#define GET(x) SDL_AtomicGet(&player.x)
#define SET(x,v) SDL_AtomicSet(&player.x,(v))
static struct {
 SDL_Thread*thread;
 SDL_atomic_t stop,done,pause,seek,position,duration,phase,language,tracks,frames,drops,caption,nsubs,nq,quality,clockMs;
 char subLink[NLANG][URLCAP],subName[NLANG][60],qualities[8][28],nowPlaying[200];
 int panel,option,bar,captionSize,captionOffset;
 char url[URLCAP],ref[URLCAP],error[160],names[NLANG][60];
 Uint32 overlay,pointerAt;
 int pointerX,pointerY,hasPoint,overlayCleared;
 char lastCue[448];
 SDL_atomic_t stalls,holdMs,maxWait,holding,holdDrift;
 SDL_atomic_t refresh,loads,incompatible,loadedW,loadedH,trackError;
 Uint32 noticeUntil;int notice;
 int test;
 SDL_atomic_t moving,requestedAt,seekTime,seekCount,fastCount,hits,hadFrame,autoJumps,slowPath;
} player;
#ifndef DESKTOP_TEST
#include <SDL_webOS.h>
#endif
/* TV cursor visibility is separate from SDL's cached cursor state.
   These calls run on the window thread, never on the decoder callback. */
static int cursorOff,buttonMode;
static void setCursor(int show){
 if(cursorOff==!show)return;
 cursorOff=!show;
#ifndef DESKTOP_TEST
 SDL_webOSCursorVisibility(show?SDL_TRUE:SDL_FALSE);
#else
 SDL_ShowCursor(show?SDL_ENABLE:SDL_DISABLE);
#endif
}
static int lowBuffer(int queuedMs,int startMs,int currentMs,Uint32 elapsed){
 int consumed=currentMs>startMs?currentMs-startMs:0;
 if(elapsed>(Uint32)consumed)consumed=(int)elapsed;
 return queuedMs-startMs-consumed<=650;
}
/* The playlist can change before the first segment of the new track is
   ready. Only a successful decoder load commits the hardware configuration. */
typedef struct {
 int w,h,quality,language,hz,channels,profile,refresh;uint32_t sps;
} LoadedFormat;
static int canReuse(LoadedFormat active,LoadedFormat next){
 return active.w>0&&active.h>0&&active.w==next.w&&active.h==next.h&&
  active.quality==next.quality&&active.language==next.language&&
  active.hz==next.hz&&active.channels==next.channels&&active.profile==next.profile&&
  active.refresh==next.refresh&&active.sps==next.sps;
}
#ifndef DESKTOP_TEST
#include "decoder.h"
static size_t receiveBlock(char*p,size_t a,size_t b,void*ctx){
 Block*r=ctx;
 if(GET(stop)||!a||b>MAXDATA/a||r->len+a*b>MAXDATA)return 0;
 size_t need=r->len+a*b+1;
 if(need>r->cap){
  size_t cap=need+65536;char*data=realloc(r->buf,cap);if(!data)return 0;
  r->buf=data;r->cap=cap;
 }
 memcpy(r->buf+r->len,p,a*b);r->len+=a*b;r->buf[r->len]=0;
 return a*b;
}
static int cancelFetch(void*user,double a,double b,double c,double d){
 (void)user;(void)a;(void)b;(void)c;(void)d;return GET(stop);
}
static void streamOpts(CURL*c){
  curl_easy_setopt(c,CURLOPT_USERAGENT,"NMRemote/" NM_VERSION " (webOS; independent TV client)");
  if(*player.ref)curl_easy_setopt(c,CURLOPT_REFERER,player.ref);
  curl_easy_setopt(c,CURLOPT_CAINFO,"cacert.pem");curl_easy_setopt(c,CURLOPT_NOSIGNAL,1L);
  curl_easy_setopt(c,CURLOPT_FOLLOWLOCATION,1L);curl_easy_setopt(c,CURLOPT_MAXREDIRS,4L);
  curl_easy_setopt(c,CURLOPT_PROTOCOLS,(long)CURLPROTO_HTTPS);curl_easy_setopt(c,CURLOPT_REDIR_PROTOCOLS,(long)CURLPROTO_HTTPS);
  curl_easy_setopt(c,CURLOPT_CONNECTTIMEOUT,6L);curl_easy_setopt(c,CURLOPT_TIMEOUT,16L);
  curl_easy_setopt(c,CURLOPT_ACCEPT_ENCODING,"");curl_easy_setopt(c,CURLOPT_WRITEFUNCTION,receiveBlock);
  curl_easy_setopt(c,CURLOPT_NOPROGRESS,0L);curl_easy_setopt(c,CURLOPT_PROGRESSFUNCTION,cancelFetch);
}
static int fetch(CURL*c,Block*r,const char*url,char*base){
 if(!https(url)||GET(stop))return 0;
 curl_easy_setopt(c,CURLOPT_URL,url);curl_easy_setopt(c,CURLOPT_WRITEDATA,r);
 for(int i=0;i<2&&!GET(stop);i++){
  r->len=0;
  CURLcode code=curl_easy_perform(c);long status=0;char*end=NULL;
  curl_easy_getinfo(c,CURLINFO_RESPONSE_CODE,&status);curl_easy_getinfo(c,CURLINFO_EFFECTIVE_URL,&end);
  if(code==CURLE_OK&&status==200&&r->len&&end&&https(end)){
   if(base)snprintf(base,URLCAP,"%s",end);
   player.error[0]=0;return 1;
  }
  snprintf(player.error,sizeof player.error,"Stream request failed (HTTP %ld, network %d). Press Play to retry.",status,(int)code);
  if(code==CURLE_ABORTED_BY_CALLBACK||(status>=400&&status<500))break;
 }
 return 0;
}
#include "buffer.h"
static int cancelPart(void*ctx,double a,double b,double c,double d){
 return GET(seek)||cancelFetch(ctx,a,b,c,d);
}
static int readPart(CURL*c,Track*t,Chunk*chunk,int idx,int audio){
 if(player.test){
  const char*file=player.test==4?t->base:"bars.ts";
  chunk->bytes.len=0;FILE*f=fopen(file,"rb");if(!f)return 0;
  char buf[8192];size_t n;
  while((n=fread(buf,1,sizeof buf,f)))if(!receiveBlock(buf,1,n,&chunk->bytes))break;
  fclose(f);
 }else{
  char link[URLCAP];
  if(!resolve(link,t->base,t->part[idx].url))return 0;
  for(int i=0;i<35&&!GET(stop)&&!GET(seek)&&fetchingPiece(link);i++)SDL_Delay(10);
  if(GET(seek)||GET(stop))return 0;
  if(reusePiece(link,&chunk->bytes))SDL_AtomicAdd(&player.hits,1);
  else{
   curl_easy_setopt(c,CURLOPT_PROGRESSFUNCTION,cancelPart);
   int ok=fetch(c,&chunk->bytes,link,NULL);
   curl_easy_setopt(c,CURLOPT_PROGRESSFUNCTION,cancelFetch);
   if(!ok)return 0;
   stash(link,&chunk->bytes);
  }
 }
 return unpack(chunk,audio,t->part[idx].at);
}
/* Only an uncached read needs a worker. The playback thread exclusively owns
   the LG transport, and waits for the worker before reusing its curl handle,
   track, or chunk. Freeze the hardware clock before queued media runs out. */
typedef struct {
 CURL*c;Track*t;Chunk*b;int idx,audio,ok;SDL_atomic_t done;
} PartRead;
static int partWorker(void*opaque){
 PartRead*r=opaque;
 if(player.test==3&&!r->audio&&r->idx==1){
  for(int i=0;i<250&&!GET(stop)&&!GET(seek);i++)SDL_Delay(20);
 }
 if(!GET(stop)&&!GET(seek))r->ok=readPart(r->c,r->t,r->b,r->idx,r->audio);
 SDL_AtomicSet(&r->done,1);return 0;
}
static int nextPart(CURL*c,Track*t,Chunk*b,int idx,int audio,int queued,int64_t base,Uint32*last,int*paused){
 if(!player.test){
  char link[URLCAP];
  if(!resolve(link,t->base,t->part[idx].url))return 0;
  if(reusePiece(link,&b->bytes)){
   SDL_AtomicAdd(&player.hits,1);return unpack(b,audio,t->part[idx].at);
  }
 }else if(player.test!=3||audio)return readPart(c,t,b,idx,audio);
 PartRead r={.c=c,.t=t,.b=b,.idx=idx,.audio=audio};
 Uint32 start=SDL_GetTicks(),heldAt=0;int initial=SDL_AtomicGet(&dec.lastMs),frozen=0,held=0;
 SDL_Thread*worker=SDL_CreateThread(partWorker,"segment",&r);
 if(!worker)return 0;
 while(!SDL_AtomicGet(&r.done)){
  Uint32 now=SDL_GetTicks();
  int pos=SDL_AtomicGet(&dec.lastMs);
  if(!held&&dec.started&&SDL_AtomicGet(&dec.seen)&&!GET(stop)&&!GET(seek)){
   SET(clockMs,(int)(base/1000)+pos);SET(position,GET(clockMs)/1000);
   if((GET(pause)||lowBuffer(queued,initial,pos,now-start))&&lg.pause(dec.obj)){
    held=1;heldAt=now;frozen=pos;planeState(3);SET(holding,1);SET(phase,1);
    SDL_AtomicAdd(&player.stalls,1);
   }
  }
  SDL_Delay(15);
 }
 SDL_WaitThread(worker,NULL);
 Uint32 now=SDL_GetTicks();
 if((int)(now-start)>GET(maxWait))SET(maxWait,(int)(now-start));
 if(held){
  SET(holding,0);SDL_AtomicAdd(&player.holdMs,(int)(now-heldAt));
  int drift=SDL_AtomicGet(&dec.lastMs)-frozen;
  if(drift>GET(holdDrift))SET(holdDrift,drift);
  if(!GET(stop)&&!GET(seek)&&r.ok){
   if(GET(pause))*paused=1;
   else if(!lg.play(dec.obj))return 0;
   else planeState(2);
   SET(phase,3);
  }
 }
 /* Time waiting for the network is not a decoder timeout. */
 *last+=now-start;
 return r.ok;
}
static const char*playFrom(CURL*c,Track*v,Track*a,LoadedFormat fmt,Chunk*chunks,int seconds,int warm){
 int idx[2]={indexAt(v,seconds*1000000LL),0};
 if(seconds>0&&idx[0]+1<v->n){
  int i=idx[0];int64_t want=seconds*1000000LL;
  if(v->part[i+1].at-want<want-v->part[i].at)idx[0]++;
 }
 int64_t base=v->part[idx[0]].at;
 idx[1]=indexAt(a,base);Track*t[2]={v,a};SET(position,(int)(base/1000000));SET(phase,1);
 for(int j=0;j<2;j++){
  chunks[j].bytes.len=0;
  if(!readPart(c,t[j],&chunks[j],idx[j]++,j))return j?"Unsupported audio. Expected AAC in MPEG-TS.":"Unsupported video. Expected H.264 in MPEG-TS.";
 }
 if(GET(stop)||GET(seek))return NULL;
 int64_t interval=(idx[0]<v->n?v->part[idx[0]].at:v->duration)-base;
 int fps=interval?(int)((chunks[0].n*1000000LL+interval/2)/interval):24;
 bufferNext(t,idx);
 fmt.sps=chunks[0].sps;
 fmt.hz=chunks[1].hz;fmt.channels=chunks[1].channels;fmt.profile=chunks[1].profile;
 int compatible=canReuse(dec.loaded,fmt);
 if(warm&&!compatible)SDL_AtomicAdd(&player.incompatible,1);
 int reused=warm&&compatible&&resetPipeline();
 if(!reused){
  if(dec.obj||dec.plane)closeDecoder();
  const char*error=startDecoder(fmt.w,fmt.h,fps>=10&&fps<=60?fps:24,&chunks[1]);
  if(error)return error;
  dec.loaded=fmt;SET(loadedW,fmt.w);SET(loadedH,fmt.h);SDL_AtomicAdd(&player.loads,1);
 }
 SET(phase,2);SET(frames,0);SET(drops,0);
 Uint32 tick=SDL_GetTicks(),last=tick;int paused=0,drain=0,seen=0,position=0,queued[2]={0,0};
 while(!GET(stop)&&!GET(seek)){
  announce();
  if(SDL_AtomicGet(&dec.failed))return "LG reported a decoding error. Try a different title.";
  if(SDL_AtomicGet(&dec.ended))return reused&&!seen?"No video after seek.":NULL;
  Uint32 now=SDL_GetTicks();
  int count=SDL_AtomicGet(&dec.seen);
  if(count!=seen){
   if(!seen){
    SET(hadFrame,1);
    if(GET(moving)){
     SET(seekTime,(int)(now-(Uint32)GET(requestedAt)));SDL_AtomicAdd(&player.seekCount,1);
     if(reused)SDL_AtomicAdd(&player.fastCount,1);
     SET(moving,0);
    }
   }
   seen=count;last=now;position=SDL_AtomicGet(&dec.lastMs);
   SET(clockMs,(int)(base/1000+position));
   if(!GET(seek))SET(position,GET(clockMs)/1000);
   SET(frames,count);SET(drops,SDL_AtomicGet(&dec.drops));SET(phase,3);
  }
  if(player.test==4&&seen){
   int step=GET(autoJumps);
   if((step==0&&position>=2200)||(step==2&&position>=2900)){
    SET(autoJumps,step+1);SET(requestedAt,(int)now);SET(moving,1);
    SET(quality,0);SET(seek,1);break;
   }
   if(step==3&&position>=2350)return NULL;
  }
  if(player.test==2&&seen){
   int step=GET(autoJumps);
   if((step==0&&position>=1750)||(step==1&&position>=1800)){
    SET(autoJumps,step+1);SET(requestedAt,(int)now);SET(moving,1);SET(seek,step?1:13);break;
   }
   if(step==2&&position>=2100)return NULL;
  }
  if(reused&&!seen&&now-tick>1800)return "No frames after seek.";
  if(seen&&GET(pause)!=paused){
   paused=GET(pause);
   if(paused){lg.pause(dec.obj);planeState(3);}else{lg.play(dec.obj);planeState(2);}
  }
  if(paused){last=now;SDL_Delay(35);continue;}
  if(now-last>14000)return seen?"Video stalled. Press Play to retry.":"No frames received from LG's video decoder.";
  if(drain){if(now-last>2800)return seen?NULL:"No video after seek.";SDL_Delay(30);continue;}
  if(seen&&now-last>1000)SET(phase,1);
  for(int j=0;j<2;j++){
   Chunk*b=chunks+j;
   if(b->i==b->n&&idx[j]<t[j]->n){
    if(GET(seek)||GET(stop))return NULL;
    int lead=queued[0]<queued[1]?queued[0]:queued[1];
    int ok=nextPart(c,t[j],b,idx[j]++,j,lead,base,&last,&paused);
    if(GET(stop)||GET(seek))return NULL;
    if(!ok)return j?"Audio segment unavailable.":"Video segment unavailable.";
    bufferNext(t,idx);
    if(paused)break;
   }
   while(b->i<b->n&&b->frames[b->i].us<base)b->i++;
  }
  if(paused)continue;
  int64_t pts[2];for(int j=0;j<2;j++){
   Chunk*b=chunks+j;pts[j]=b->i<b->n?b->frames[b->i].us-base:INT64_MAX;
  }
  int j=pts[1]<pts[0];
  if(pts[j]==INT64_MAX){
   if(idx[0]<v->n||idx[1]<a->n)continue;
   lg.eos(dec.obj);drain=1;continue;
  }
  if(pts[j]/1000>position+3200){SDL_Delay(10);continue;}
  int result=submit(&chunks[j],j,pts[j]);
  if(result<0)return "LG could not accept the media data.";
  if(result>0&&pts[j]/1000>queued[j])queued[j]=(int)(pts[j]/1000);
  if(!result)SDL_Delay(8);
 }
 return NULL;
}
static int playThread(void*unused){
 (void)unused;
 CURL*c=curl_easy_init();Variants*m=calloc(1,sizeof *m);Chunk*chunks=calloc(2,sizeof *chunks);
 Track v={0},a={0};Block data={0};char base[URLCAP]={0};Part testPart[4]={{0},{.at=6000000},{.at=12000000},{.at=18000000}};
 const char*error="Insufficient memory for playback.";
 if(!c||!m||!chunks)goto end;
 if(player.test){
  m->w=854;m->h=480;v.n=player.test==2?4:player.test==3?2:1;v.duration=v.n*6000000LL;v.part=testPart;
  if(player.test==4){
   m->w=1280;m->h=720;m->chosen=1;SET(quality,1);CP(v.base,"switch720.ts");
  }
 }else{
  streamOpts(c);
  error="This title did not return a supported HLS playlist.";
  if(!fetch(c,&data,player.url,base)||!master(m,data.buf,base))goto end;
  free(data.buf);data=(Block){0};
  error="Unsupported video playlist. This player needs unencrypted MPEG-TS.";
  if(!fetch(c,&v.raw,m->video,v.base)||!parseTrack(&v))goto end;
  memcpy(player.subName,m->subName,sizeof m->subName);
  memcpy(player.subLink,m->subLink,sizeof m->subLink);
  for(int i=0;i<m->nq;i++){
   if(m->qh[i])snprintf(player.qualities[i],28,"%dp",m->qh[i]);else CP(player.qualities[i],"Source");
  }
  if(!m->nq)CP(player.qualities[0],"Source");
  SET(quality,m->chosen);SET(nq,m->nq?m->nq:1);SET(nsubs,m->nsubs);
  memcpy(player.names,m->name,sizeof m->name);SET(language,m->preferred);SET(tracks,m->count);
 }
 SET(duration,(int)(v.duration/1000000));
 if(!player.test)bufferStart();
 int lang=-1,at=0,quality=m->chosen;
 while(!GET(stop)){
  int next=GET(language),q=GET(quality);
  int warm=dec.obj&&q==quality&&(!m->count||lang==next)&&!GET(slowPath);
  if(player.test==4&&GET(autoJumps)==1){
   /* Emulate a second seek after changing the playlist, before decoding.
      The first replacement read is cancelled. The next turn must rebuild. */
   quality=q;m->w=1920;m->h=1080;CP(v.base,"switch1080.ts");
   SET(autoJumps,2);SET(seek,1);
  }
  if(q>=0&&q<m->nq&&q!=quality){
   Track alt={0};
   if(!fetch(c,&alt.raw,m->qualityLink[q],alt.base)||!parseTrack(&alt)){
    disposeTrack(&alt);SET(quality,quality);player.error[0]=0;SET(trackError,2);
   }else{
    disposeTrack(&v);v=alt;quality=q;
    m->w=m->qw[q]?m->qw[q]:1280;m->h=m->qh[q]?m->qh[q]:720;
    SET(duration,(int)(v.duration/1000000));
   }
  }
  if(m->count&&lang!=next){
   Track replacement={0};error="Unable to load this audio playlist.";
   if(!fetch(c,&replacement.raw,m->audio[next],replacement.base)||!parseTrack(&replacement)){
    disposeTrack(&replacement);
    if(lang<0)break;
    SET(language,lang);player.error[0]=0;SET(trackError,1);
   }else{disposeTrack(&a);a=replacement;lang=next;}
  }
  LoadedFormat fmt={.w=m->w,.h=m->h,.quality=quality,.language=lang,.refresh=GET(refresh)};
  error=playFrom(c,&v,m->count?&a:&v,fmt,chunks,at,warm);
  if(error&&warm&&!GET(seek)&&!GET(stop)&&GET(moving)){
   closeDecoder();SET(slowPath,1);player.error[0]=0;
   error=playFrom(c,&v,m->count?&a:&v,fmt,chunks,at,0);
  }
  if(!GET(seek)||GET(stop))break;
  if(dec.obj&&dec.requested&&dec.started)lg.pause(dec.obj);
  /* Coalesce taps without waiting for the previous 320 ms timeout. */
  do{
   int seek=SDL_AtomicSet(&player.seek,0);
   if(seek){at=seek-1;SET(position,at);}
   SDL_Delay(38);
  }while(GET(seek)&&!GET(stop));
  error=NULL;player.error[0]=0;
 }
end:
 closeDecoder();bufferEnd();
 if(player.test)v.part=NULL;
 if(!*player.error&&error)CP(player.error,error);
 if(player.test==4&&!*player.error&&!GET(stop)){
  int pass=GET(autoJumps)==3&&GET(incompatible)==1&&GET(loads)==2&&GET(fastCount)==1&&GET(loadedH)==1080;
  CP(player.error,pass?"Resolution test passed.":"Resolution test incomplete.");
 }
 else if(player.test==2&&!*player.error&&!GET(stop))snprintf(player.error,sizeof player.error,"Seek test finished. %d jumps, last response %d ms.",GET(seekCount),GET(seekTime));
 else if(player.test&&!*player.error&&!GET(stop))snprintf(player.error,sizeof player.error,"Decoder test finished. LG reported %d frames.",GET(frames));
 disposeTrack(&v);disposeTrack(&a);free(data.buf);
 if(chunks){free(chunks[0].bytes.buf);free(chunks[1].bytes.buf);}free(chunks);free(m);
 if(c)curl_easy_cleanup(c);
 SET(done,1);return 0;
}
#endif
#include "captions.h"
static int beginVideo(const char*url,const char*ref,int test){
 if(player.thread||(!test&&!https(url))||(*ref&&!https(ref)))return 0;
 memset(&player,0,sizeof player);CP(player.url,url);CP(player.ref,ref);player.test=test;
 player.pointerAt=SDL_GetTicks();player.overlay=player.pointerAt+3000;player.captionSize=1;
#ifndef DESKTOP_TEST
 player.thread=SDL_CreateThread(playThread,"playback",NULL);
 if(!player.thread)return 0;
#else
 player.thread=(SDL_Thread*)1;
#endif
 return 1;
}
static void endVideo(void){
 if(!player.thread)return;
 SET(stop,1);
#ifndef DESKTOP_TEST
 SDL_WaitThread(player.thread,NULL);
#endif
 if(!buttonMode)setCursor(1);clearCC();wipe(&player,sizeof player);
}
