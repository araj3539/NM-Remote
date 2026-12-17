/* Independent webOS client, no embedded browser or Android runtime. */
#define SDL_MAIN_HANDLED
#include <SDL.h>
#include <SDL_image.h>
#include <SDL_ttf.h>
#include <stdio.h>
#include <stdlib.h>
#include <ctype.h>
#include <string.h>
#include <math.h>
#include "cJSON.h"
#ifndef DESKTOP_TEST
#include <curl/curl.h>
#include <unistd.h>
#include <fcntl.h>
#include <sys/wait.h>
#include <signal.h>
#endif
#ifndef NM_VERSION
#define NM_VERSION "dev"
#endif
#define APPID "local.tv.nmremote"
#define ORIGIN "https://tv.imgcdn.kim"
#define API ORIGIN "/newtv/"
#define COUNT(a) ((int)(sizeof(a)/sizeof(*a)))
/* One submission of the shared TV code published by the service.
   Remove this default if the service switches to individual codes. */
#ifndef PUBLIC_TV_CODE
#define PUBLIC_TV_CODE "111111"
#endif
#define LIMIT (2048*1024)
#define CP(d,s) snprintf(d,sizeof(d),"%s",(s))
static void wipe(void *p,size_t n){volatile unsigned char *v=p;while(n--)*v++=0;}
static int clamp(int i,int hi){return i<0?0:(i>hi?hi:i);}
static int eq(const char*a,const char*b){return !strcmp(a,b);}
static int valid(const char*s){return *s&&strlen(s)<48&&strspn(s,"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-")==strlen(s);}
static int printable(const char*s){for(;*s;s++)if((unsigned char)*s<32||*s>126)return 0;return 1;}
static cJSON *prop(cJSON *j,const char*k){return cJSON_GetObjectItemCaseSensitive(j,k);}
static const char *str(cJSON*j,const char*k){const char *v=cJSON_GetStringValue(prop(j,k));return v?v:"";}
static void ident(char*dst,cJSON*j){
 if(cJSON_IsObject(j))j=prop(j,"id");
 if(cJSON_IsNumber(j)&&j->valuedouble>0&&j->valuedouble<1e16)snprintf(dst,48,"%.0f",j->valuedouble);
 else if(cJSON_IsString(j)&&valid(j->valuestring))snprintf(dst,48,"%s",j->valuestring);
 else dst[0]=0;
}
#define NP 5
static const char *providerName[NP]={"Netflix","Prime Video","Disney+","Lionsgate Play","HiAnime"};
static const char *providerCode[NP]={"nf","pv","hs","lg","hianime"};
static int enabled[NP]={1,1,1},selectedProvider;
enum Request {PROVIDERS,HOME,AUTH,DETAIL,SEARCH,PLAY,POSTER,EPISODES,GUIDE,BANNER,PREVIEW};
typedef struct {int op,tag,provider,cached;long status;char arg[160],token[1024],url[3072],err[160];char *data;size_t size;SDL_Surface*image;SDL_Thread*thread;SDL_atomic_t done,stop;} Job;
static Job net,pic[3],guide,preview,lookup[NP],directory;
static SDL_Texture*loginArt;
static char loginHelp[245];
static int helpEpoch;
static char session[1024],message[200],query[80],pin[7],selected[48];
static int screen,running=1,focus,stats,previous,hidden;
static int section,nav,zone,heroBtn,feature,featureN,season,infoFocus,seasonN,autoSelect;
static Uint32 changedAt,lookupDue;
static char runtime[60],rating[48],qualityTag[30],seasonNames[32][60],seasonIds[32][48];
static float scroll[64],shelfY;
static int offset[64],searchTop;
static const char *pages[]={"all","movie","show"};
enum Screen {START,LOGIN,LIBRARY,KEYS,RESULTS,INFO,FAIL};
static SDL_Window *win;
static SDL_Renderer *render;
static int fps;
static Uint32 launchedAt,homeMs,firstArtMs;
static void refreshHelp(void);
static void showLogin(const char*note);
static int quickAttempt;

static void say(const char*s){CP(message,s);}
static void reset(Job *j){if(j->data){wipe(j->data,j->size);free(j->data);}if(j->image)SDL_FreeSurface(j->image);wipe(j,sizeof *j);}
#ifndef DESKTOP_TEST
static size_t collect(char *p,size_t a,size_t b,void *ctx){
 Job*j=ctx; if(SDL_AtomicGet(&j->stop)||a==0||b>LIMIT/a)return 0;
 size_t n=a*b;if(j->size+n>LIMIT)return 0;
 char*buf=realloc(j->data,j->size+n+1);if(!buf)return 0;
 j->data=buf;memcpy(buf+j->size,p,n);j->size+=n;buf[j->size]=0;return n;
}
/* Each job slot has a single worker. The main thread joins the previous
   worker before reusing its slot. Keep DNS/TLS connections, reset all options. */
static CURL*clients[1+3+1+1+NP+1];
static int clientSlot(Job*j){
 if(j==&net)return 0;
 for(int i=0;i<COUNT(pic);i++)if(j==&pic[i])return 1+i;
 if(j==&guide)return 4;
 if(j==&preview)return 5;
 for(int i=0;i<NP;i++)if(j==lookup+i)return 6+i;
 return 6+NP;
}
static int abortRequest(void*context,double total,double current,double sent,double uploaded){
 (void)total;(void)current;(void)sent;(void)uploaded;
 return SDL_AtomicGet(&((Job*)context)->stop);
}
static void http(Job*j){
 int slot=clientSlot(j);
 CURL*c=clients[slot];if(!c)clients[slot]=c=curl_easy_init();if(!c){CP(j->err,"Could not start HTTPS.");return;}
 struct curl_slist*h=NULL;
 char line[1100]={0};
 if(j->op!=POSTER&&j->op!=BANNER){
  h=curl_slist_append(h,"Accept: application/json");
  if(j->op==AUTH){
   snprintf(line,sizeof line,"Otp: %s",j->arg);h=curl_slist_append(h,line);
  }else if(j->op!=GUIDE){
   char ott[32];snprintf(ott,sizeof ott,"Ott: %s",providerCode[j->provider]);h=curl_slist_append(h,ott);
   if(j->op==HOME){char page[32];snprintf(page,sizeof page,"Page: %s",pages[clamp(j->tag,2)]);h=curl_slist_append(h,page);}
   if(*j->token){snprintf(line,sizeof line,"Usertoken: %s",j->token);h=curl_slist_append(h,line);}
  }
 }
 curl_easy_setopt(c,CURLOPT_URL,j->url);
 curl_easy_setopt(c,CURLOPT_HTTPHEADER,h);
 curl_easy_setopt(c,CURLOPT_USERAGENT,"NMRemote/" NM_VERSION " (webOS; independent TV client)");
 curl_easy_setopt(c,CURLOPT_CAINFO,"cacert.pem");
 curl_easy_setopt(c,CURLOPT_SSL_VERIFYPEER,1L);
 curl_easy_setopt(c,CURLOPT_SSL_VERIFYHOST,2L);
 curl_easy_setopt(c,CURLOPT_FOLLOWLOCATION,0L);
 curl_easy_setopt(c,CURLOPT_NOSIGNAL,1L);
 curl_easy_setopt(c,CURLOPT_ACCEPT_ENCODING,"");
 curl_easy_setopt(c,CURLOPT_CONNECTTIMEOUT,6L);
 curl_easy_setopt(c,CURLOPT_TIMEOUT,j->op==SEARCH?5L:j->op==POSTER||j->op==AUTH?7L:15L);
 curl_easy_setopt(c,CURLOPT_NOPROGRESS,0L);
 curl_easy_setopt(c,CURLOPT_PROGRESSFUNCTION,abortRequest);
 curl_easy_setopt(c,CURLOPT_PROGRESSDATA,j);
 curl_easy_setopt(c,CURLOPT_WRITEFUNCTION,collect);
 curl_easy_setopt(c,CURLOPT_WRITEDATA,j);
 CURLcode e=curl_easy_perform(c);
 long status=0;curl_easy_getinfo(c,CURLINFO_RESPONSE_CODE,&status);
 if(e!=CURLE_OK)snprintf(j->err,sizeof j->err,"Connection failed (%d). Check network and TV clock.",(int)e);
 else if(status!=200)snprintf(j->err,sizeof j->err,"Service returned HTTP %ld. Please try later.",status);
 j->status=status;curl_easy_reset(c);
 for(struct curl_slist*l=h;l;l=l->next)wipe(l->data,strlen(l->data));
 curl_slist_free_all(h);wipe(line,sizeof line);
}
#endif
#include "cache.h"
static int worker(void*ctx){
 Job*j=ctx;
#ifdef DESKTOP_TEST
 extern void fixture(Job*);if(!j->cached)fixture(j);
#else
 if(!j->cached)http(j);
#endif
 if((j->op==POSTER||j->op==BANNER) && !*j->err && j->data && j->size>8 && artHeaderOK((const unsigned char*)j->data,j->size)){
  SDL_RWops*rw=SDL_RWFromConstMem(j->data,(int)j->size);
  if(rw)j->image=IMG_Load_RW(rw,1);
 }
 if(j->op==POSTER)resizeArt(j);
 SDL_AtomicSet(&j->done,1);return 0;
}
static void start(Job*j,int op,const char*arg,int tag){
 if(j->thread)return;
 j->provider=op==SEARCH?clamp(tag,NP-1):(op==PLAY||op==EPISODES||op==DETAIL)?selectedProvider:0;
 j->op=op;j->tag=tag;CP(j->arg,arg);
 if(op!=AUTH&&op!=POSTER&&op!=GUIDE&&op!=BANNER)CP(j->token,session);
 switch(op){
 case PROVIDERS:CP(j->url,API "ott.php");break;
 case HOME:CP(j->url,API "main.php");break;
 case GUIDE:case AUTH:CP(j->url,API "otp.php");break;
 case PREVIEW:case DETAIL:snprintf(j->url,sizeof j->url,API "post.php?id=%s",arg);break;
 case PLAY:snprintf(j->url,sizeof j->url,API "player.php?id=%s",arg);break;
 case EPISODES:snprintf(j->url,sizeof j->url,API "episodes.php?id=%s",arg);break;
 case SEARCH:{
  char escaped[245]={0};int k=0;
  for(int i=0;arg[i]&&k<239;i++)if(isalnum((unsigned char)arg[i]))escaped[k++]=arg[i];else{k+=snprintf(escaped+k,4,"%%%02X",(unsigned char)arg[i]);}
  snprintf(j->url,sizeof j->url,API "search.php?s=%s",escaped);break;}
 case BANNER:case POSTER:CP(j->url,arg);break;
 }
 if(op==POSTER)recallArt(j);
 if(j==&net)say("");
 j->thread=SDL_CreateThread(worker,"load",j);
 if(!j->thread){reset(j);if(j==&net&&screen==START)screen=FAIL;say("Could not start background loading.");}
}
typedef struct{char id[48],name[120];} Item;
typedef struct{char name[140],pattern[300];Item items[80];int n;} Row;
static Row rows[64],episodes,feeds[NP];
typedef struct{int source,index;} Match;
static struct{Match hit[80*NP];int n;}results;
static int filter=-1,searchFailure,searchMask;
static Item*resultItem(int i){Match m=results.hit[i];return &feeds[m.source].items[m.index];}
static int searching(void){for(int i=0;i<NP;i++)if(lookup[i].thread)return 1;return 0;}
static int sameText(const char*a,const char*b){
 while(*a&&*b&&toupper((unsigned char)*a)==toupper((unsigned char)*b)){a++;b++;}
 return !*a&&!*b;
}
static void combine(void);

typedef struct{char id[48],name[180],desc[640],metadata[150];} Feature;
static Feature featured[12],peek;
static char slides[12][360];
static char backdrop[300];
static void fillFeature(Feature*f,cJSON*d){
 const char*t=str(d,"title");while(*t==' ')t++;CP(f->name,t);CP(f->desc,str(d,"desc"));
 snprintf(f->metadata,sizeof f->metadata,"%s    %s    %s    %s",str(d,"year"),str(d,"runtime"),str(d,"ua"),str(d,"hdsd"));
}
static const char*displayID(void);
static int total,row,col,scol,ep;
static char title[180],description[1000],year[40],poster[300];
static int add(Row*r,cJSON*x){
 if(r->n>=COUNT(r->items))return 0;
 Item*i=&r->items[r->n];ident(i->id,x);
 if(!*i->id)return 0;
 const char *name=str(x,"title");if(!*name)name=str(x,"name");if(!*name)name=str(x,"t");if(!*name)name=str(x,"ep");
 CP(i->name,name);r->n++;return 1;
}
static void parseItems(Row*r,cJSON*x){
 if(cJSON_IsString(x)){
  char *s=SDL_strdup(x->valuestring),*p=s;
  while(p&&*p&&r->n<COUNT(r->items)){char *end=strchr(p,',');if(end)*end=0;
   if(valid(p)){Item*i=&r->items[r->n++];CP(i->id,p);i->name[0]=0;}
   p=end?end+1:NULL;}SDL_free(s);
 }else if(cJSON_IsArray(x)){cJSON *it;cJSON_ArrayForEach(it,x)add(r,it);}
}
static void combine(void){
 results.n=scol=searchTop=0;
 /* A filter may empty an existing result grid. Keep typing available. */
 screen=KEYS;
 for(int exact=1;exact>=0;exact--)for(int j=0;j<80;j++)for(int p=0;p<NP;p++){
  if((filter>=0&&filter!=p)||j>=feeds[p].n)continue;
  if(sameText(feeds[p].items[j].name,query)!=exact)continue;
  results.hit[results.n++]=(Match){p,j};
 }
 if(results.n){screen=autoSelect?RESULTS:KEYS;say("");}
 else if(searchFailure)say("Some services did not respond. Select Find to retry.");
 else say("No matches. Try another title.");
 autoSelect=0;
}
static void clearSearch(void){
 for(int i=0;i<NP;i++)if(lookup[i].thread)SDL_AtomicSet(&lookup[i].stop,1);
 memset(feeds,0,sizeof feeds);searchMask=0;searchFailure=0;
 results.n=searchTop=autoSelect=scol=0;lookupDue=0;
}
static void searchTick(void){
 for(int i=0;i<NP;i++){
  Job*j=lookup+i;
  if(!j->thread||!SDL_AtomicGet(&j->done))continue;
  SDL_WaitThread(j->thread,NULL);
  if(screen==KEYS&&!SDL_AtomicGet(&j->stop)&&eq(query,j->arg)){
   cJSON*d=(!*j->err&&j->data)?cJSON_Parse(j->data):NULL;
   const char*status=str(d,"status"),*service=str(d,"ott");
   if(d&&(!*service||eq(service,providerCode[i]))&&(eq(status,"y")||eq(status,"ok")||eq(status,"n")||!*status)){
    Row*r=feeds+i;CP(r->pattern,str(d,"imgcdn"));parseItems(r,prop(d,"searchResult"));if(!r->n)parseItems(r,prop(d,"results"));
   }else if(eq(status,"otp")||j->status==401||j->status==403){
    showLogin("Sign in again to search.");
   }else searchFailure|=1<<i;
   cJSON_Delete(d);searchMask&=~(1<<i);
   if(!searchMask&&screen==KEYS)combine();
  }
  reset(j);
 }
 if(screen==KEYS&&*query&&!searching()&&!net.thread&&lookupDue&&(Sint32)(SDL_GetTicks()-lookupDue)>=0){
  lookupDue=0;searchFailure=searchMask=0;
  for(int i=0;i<NP;i++)if(enabled[i]){
   feeds[i].n=0;start(lookup+i,SEARCH,query,i);
   if(lookup[i].thread)searchMask|=1<<i;else searchFailure|=1<<i;
  }
  if(!searchMask)combine();
 }
}
static void library(cJSON*d){
 total=row=col=zone=heroBtn=feature=featureN=0;
 nav=section;memset(offset,0,sizeof offset);memset(scroll,0,sizeof scroll);shelfY=0;
 memset(featured,0,sizeof featured);memset(&peek,0,sizeof peek);CP(backdrop,str(d,"detailsimgcdn"));
 cJSON *x;
 cJSON_ArrayForEach(x,prop(d,"slider")){
  if(featureN==COUNT(featured))break;
  Feature*f=&featured[featureN];CP(slides[featureN],str(x,"img"));ident(f->id,x);fillFeature(f,x);if(*f->id)featureN++;
 }
 zone=featureN?1:2;changedAt=SDL_GetTicks();
  cJSON_ArrayForEach(x,prop(d,"post")){
  if(total>=COUNT(rows))break;
  Row*r=&rows[total];memset(r,0,sizeof *r);
  CP(r->name,str(x,"cate"));const char *pat=str(d,"imgcdn_h");
  CP(r->pattern,*pat?pat:str(d,"imgcdn"));parseItems(r,prop(x,"ids"));
  if(r->n)total++;
 }
 if(total){
  screen=LIBRARY;
  if(!homeMs)homeMs=SDL_GetTicks()-launchedAt+1;
  if(featureN&&!*featured[0].name&&!preview.thread){
   start(&preview,PREVIEW,featured[0].id,0);changedAt=0;
  }
 }else{screen=FAIL;say("No catalogue rows were returned.");}
}
static void loadEpisodes(cJSON*d){
 cJSON*arr=prop(d,"episodes");parseItems(&episodes,arr);

}
#include "player.h"
/* The public TV instruction response is separate from code submission.
   It never carries the session or PIN and can never sign the user in. */
static void clearHelp(void){
 if(loginArt)SDL_DestroyTexture(loginArt);
 loginArt=NULL;loginHelp[0]=0;helpEpoch++;
}
static void refreshHelp(void){
 clearHelp();
 if(guide.thread){SDL_AtomicSet(&guide.stop,1);return;}
 start(&guide,GUIDE,"",helpEpoch);
}
static int bannerAllowed(const char*u){
 const char*prefix=ORIGIN "/";
 if(strncmp(u,prefix,strlen(prefix))||strlen(u)>1024||!printable(u))return 0;
 return strpbrk(u,"\\ \"#")==NULL && strstr(u,"..")==NULL;
}
static void helpTick(void){
 if(!guide.thread||!SDL_AtomicGet(&guide.done))return;
 SDL_WaitThread(guide.thread,NULL);
 char image[1025]={0};
 if(guide.tag==helpEpoch&&screen==LOGIN&&!*guide.err){
  if(guide.op==GUIDE&&guide.data){
   cJSON*d=cJSON_Parse(guide.data);
   const char*u=str(prop(d,"pub_msg_img"),"img");
   if(bannerAllowed(u))CP(image,u);
   const char*t=str(d,"pub_msg");
   if(*t&&!strchr(t,'<'))CP(loginHelp,t);
   cJSON_Delete(d);
  }else if(guide.op==BANNER&&guide.image&&guide.image->w<=2048&&guide.image->h<=1200){
   loginArt=SDL_CreateTextureFromSurface(render,guide.image);
  }
 }
 int old=guide.tag!=helpEpoch;
 reset(&guide);
 if(screen==LOGIN&&old)refreshHelp();
 else if(*image)start(&guide,BANNER,image,helpEpoch);
}
static void showLogin(const char*note){
 clearSearch();
 if(preview.thread)SDL_AtomicSet(&preview.stop,1);
 if(directory.thread)SDL_AtomicSet(&directory.stop,1);
 wipe(session,sizeof session);wipe(pin,sizeof pin);wipe(query,sizeof query);
 focus=0;screen=LOGIN;quickAttempt=0;refreshHelp();say(note);
}
static void boot(int manual){
 launchedAt=SDL_GetTicks();homeMs=firstArtMs=0;
 if(manual||strlen(PUBLIC_TV_CODE)!=6||strspn(PUBLIC_TV_CODE,"0123456789")!=6){showLogin("");return;}
 screen=START;quickAttempt=1;start(&net,AUTH,PUBLIC_TV_CODE,0);
}
static void acceptReply(Job*j){
 if(j->op!=AUTH&&(j->status==401||j->status==403)&&*j->token){
  showLogin("Please follow the current TV sign-in instructions.");return;
 }
 if(j->op==AUTH&&quickAttempt&&(*j->err||!j->data)){
  showLogin("Could not connect. Check your network or enter the TV code.");return;
 }
 if(*j->err){if(screen==START)screen=FAIL;say(j->err);return;}
 cJSON*d=j->data?cJSON_Parse(j->data):NULL;
 if(!cJSON_IsObject(d)){
  cJSON_Delete(d);
  if(j->op==AUTH&&quickAttempt)showLogin("Check the current TV sign-in instructions.");
  else {if(screen==START)screen=FAIL;say("Could not read the response from the TV service.");}
  return;
 }
 const char*s=str(d,"status");
 if(eq(s,"otp")||j->op==AUTH){
  wipe(session,sizeof session);wipe(pin,sizeof pin);screen=LOGIN;focus=0;
  const char*t=str(d,"usertoken");
  if(j->op==AUTH){
   int automatic=quickAttempt;quickAttempt=0;
   if(eq(s,"ok")&&*t&&strlen(t)<sizeof session&&printable(t)){CP(session,t);clearHelp();screen=START;}
   else if(automatic)showLogin("Enter the current TV code to continue.");
   else if(eq(s,"error"))say("NetMirror rejected the code. Press Yellow to refresh instructions.");
   else if(eq(s,"ok"))say("No usable session returned. Check the TV service and try later.");
   else say("Unexpected sign-in response. Press Yellow for the latest instructions.");
  }else{
   int expired=*j->token!=0;
   showLogin(expired?"The service requested sign-in again. Check the current instructions.":"");
  }
 }else if(*s&&!eq(s,"ok")){if(screen==START)screen=FAIL;say("The service declined this request.");}
 else if(j->op==HOME){if(eq(s,"ok")){section=j->tag;library(d);}else{screen=FAIL;say("Unexpected catalogue format.");}}
 else if(j->op==DETAIL){
  seasonN=season=infoFocus=0;
  cJSON*sn;cJSON_ArrayForEach(sn,prop(d,"season")){
   if(seasonN>=COUNT(seasonIds))break;
   ident(seasonIds[seasonN],sn);if(!*seasonIds[seasonN])continue;
   CP(seasonNames[seasonN],str(sn,"s"));if(cJSON_IsTrue(prop(sn,"selected")))season=seasonN;
   seasonN++;
  }
  CP(runtime,str(d,"runtime"));CP(rating,str(d,"ua"));CP(qualityTag,str(d,"hdsd"));
  const char*name=str(d,"title");while(*name==' ')name++;CP(title,name);CP(description,str(d,"description"));if(!*description)CP(description,str(d,"desc"));
  CP(year,str(d,"year"));CP(poster,str(d,"main_poster"));ep=0;memset(&episodes,0,sizeof episodes);loadEpisodes(d);screen=INFO;
 }else if(j->op==EPISODES){
  if(cJSON_IsArray(prop(d,"episodes"))&&cJSON_GetArraySize(prop(d,"episodes"))){
   memset(&episodes,0,sizeof episodes);loadEpisodes(d);ep=infoFocus=0;season=j->tag;
  }else say("No episodes available for this season.");
 }else if(j->op==PLAY){
  if(beginVideo(str(d,"video_link"),str(d,"referer"),0)){
   const char*name=str(d,"title");while(*name==' ')name++;
   CP(player.nowPlaying,*name?name:(screen==INFO?title:"Now playing"));say("");
  }
  else say("No compatible HTTPS video was returned.");
 }
 cJSON_Delete(d);
}


#include "paint.h"
#ifndef DESKTOP_TEST
/* A temporary, local counter file for hardware testing. Never include requests,
   session data, identifiers, titles, track labels or URLs. */
static char reportPath[100];static int reportFd=-1;
static void reportPlayer(void){
 static int previousPhase=-1;static Uint32 last;
 static int sent=0;
 if(!player.thread&&(!firstArtMs||sent<0||(sent&&SDL_GetTicks()-last<2500)))return;
 if(reportFd<0){
  snprintf(reportPath,sizeof reportPath,"/tmp/nmremote-%d.stats",(int)getpid());
  reportFd=open(reportPath,O_CREAT|O_EXCL|O_WRONLY|O_CLOEXEC,0600);
  if(reportFd<0)return;
 }
 if(!player.thread){
  if(sent&&sent==fps)return;
  char line[120];int len=snprintf(line,sizeof line,"homeMs=%u firstTextureMs=%u uiFps=%d\n",homeMs,firstArtMs,fps);
  if(lseek(reportFd,0,SEEK_SET)==0&&write(reportFd,line,len)==len){ftruncate(reportFd,len);sent=fps?fps:1;last=SDL_GetTicks();}
  return;
 }
 if(!GET(done)&&previousPhase==GET(phase)&&SDL_GetTicks()-last<1000)return;
 sent=-1;previousPhase=GET(phase);last=SDL_GetTicks();
 char b[560];int n=snprintf(b,sizeof b,"test=%d phase=%d pause=%d seconds=%d frames=%d drops=%d done=%d audio=%d cc=%d cues=%d q=%d seeks=%d warm=%d lastMs=%d hits=%d fallback=%d holds=%d holdMs=%d driftMs=%d waitMs=%d cursorOff=%d uiFps=%d loaded=%dx%d loads=%d blocked=%d refresh=%d %s\n",player.test,GET(phase),GET(pause),GET(position),GET(frames),GET(drops),GET(done),GET(language),GET(caption),cc.thread?-1:cc.n,GET(quality),GET(seekCount),GET(fastCount),GET(seekTime),GET(hits),GET(slowPath),GET(stalls),GET(holdMs),GET(holdDrift),GET(maxWait),cursorOff,fps,GET(loadedW),GET(loadedH),GET(loads),GET(incompatible),GET(refresh),GET(done)?player.error:"");
 if(lseek(reportFd,0,SEEK_SET)==0&&write(reportFd,b,n)==n)ftruncate(reportFd,n);
}
#endif
static void pump(void){
#ifndef DESKTOP_TEST
 reportPlayer();
#endif
 if(player.thread&&GET(done)){
  if(GET(stop))say("");else say(player.error);
  endVideo();
 }
 helpTick();
 if(player.thread)captionTick();
 if(net.thread&&SDL_AtomicGet(&net.done)){
  SDL_WaitThread(net.thread,NULL);net.thread=NULL;
  int auth=net.op==AUTH&&!SDL_AtomicGet(&net.stop);
  if(!SDL_AtomicGet(&net.stop))acceptReply(&net);
  reset(&net);
  if(auth&&screen==START){start(&net,HOME,"",0);start(&directory,PROVIDERS,"",0);}
 }
 for(int i=0;i<COUNT(pic);i++){
  Job*j=pic+i;
  if(j->thread&&SDL_AtomicGet(&j->done)){
   SDL_WaitThread(j->thread,NULL);Art*a=&art[j->tag];
   if(j->image&&j->image->w<=2304&&j->image->h<=1536){
    a->t=SDL_CreateTextureFromSurface(render,j->image);a->created=SDL_GetTicks();
    if(a->t){
     SDL_SetTextureBlendMode(a->t,SDL_BLENDMODE_BLEND);
     keepArt(j);if(!firstArtMs&&homeMs)firstArtMs=SDL_GetTicks()-launchedAt+1;
    }
   }
   a->busy=0;reset(j);
  }
 }
 if(preview.thread&&SDL_AtomicGet(&preview.done)){
  SDL_WaitThread(preview.thread,NULL);
  if(screen==LIBRARY&&!SDL_AtomicGet(&preview.stop)&&!*preview.err&&preview.data&&eq(displayID(),preview.arg)){
   cJSON*d=cJSON_Parse(preview.data);if(eq(str(d,"status"),"ok")){
    fillFeature(&peek,d);CP(peek.id,preview.arg);
    if(zone<2&&featureN)featured[feature]=peek;
   }cJSON_Delete(d);
  }
  reset(&preview);
 }
 if(directory.thread&&SDL_AtomicGet(&directory.done)){
  SDL_WaitThread(directory.thread,NULL);
  cJSON*d=!SDL_AtomicGet(&directory.stop)&&!*directory.err&&directory.data?cJSON_Parse(directory.data):NULL,*item;
  cJSON_ArrayForEach(item,prop(d,"ott")){
   for(int i=0;i<NP;i++)if(eq(str(item,"value"),providerCode[i]))enabled[i]=1;
  }
  cJSON_Delete(d);reset(&directory);
 }
 searchTick();
 if(!player.thread&&screen==LIBRARY&&total&&!net.thread&&!preview.thread&&changedAt&&SDL_GetTicks()-changedAt>=220){
  changedAt=0;const char*id=displayID();
  if(*id&&!eq(peek.id,id)&&(zone==2||!featureN||!*featured[feature].name))start(&preview,PREVIEW,id,0);
 }
}
enum {UP=1000,DOWN,LEFT,RIGHT,OK,BACK,DEL,RED,GREEN,YELLOW,BLUE,EXIT,MEDIA};
#include "controls.h"
static void handle(SDL_Event*e){
 if(e->type==SDL_QUIT){running=0;return;}
 if(e->type==SDL_WINDOWEVENT){
  int v=e->window.event;
  if(v==SDL_WINDOWEVENT_HIDDEN||v==SDL_WINDOWEVENT_MINIMIZED){hidden=1;if(player.thread)SET(stop,1);}
  if(v==SDL_WINDOWEVENT_FOCUS_LOST||hidden)resetInput();
  if(player.thread&&(v==SDL_WINDOWEVENT_EXPOSED||v==SDL_WINDOWEVENT_RESTORED||v==SDL_WINDOWEVENT_SHOWN))player.overlayCleared=0;
  if(v==SDL_WINDOWEVENT_SHOWN||v==SDL_WINDOWEVENT_RESTORED||v==SDL_WINDOWEVENT_FOCUS_GAINED)hidden=0;
  return;
 }
 if(hidden)return;
 if(e->type==SDL_MOUSEBUTTONDOWN){
  if(e->button.button==SDL_BUTTON_RIGHT){buttonInput(SDL_GetTicks());action(BACK);}
  else if(buttonMode&&cursorOff){
   /* Some remotes send a mouse click for OK, with old screen coordinates. */
   buttonInput(SDL_GetTicks());action(OK);
  }else pointer(e->button.x,e->button.y,1);
  return;
 }
 if(e->type==SDL_MOUSEMOTION){pointer(e->motion.x,e->motion.y,0);return;}
 if(e->type==SDL_MOUSEWHEEL){
  static Uint32 wheelTime;Uint32 now=SDL_GetTicks();
  if(e->wheel.y)buttonInput(now);
  if(e->wheel.y&&(!wheelTime||now-wheelTime>=210)){wheelTime=now;action(e->wheel.y>0?UP:DOWN);}return;
 }
 if(e->type!=SDL_KEYDOWN)return;
 int s=e->key.keysym.scancode,k=e->key.keysym.sym,a=0;
 if(s==484||s==485){cursorNotice(s==484,SDL_GetTicks());return;}
 if(s==482||k==SDLK_ESCAPE||k==SDLK_AC_BACK)a=BACK;
 else if(s==505)a=EXIT;
 else if(s>=486&&s<=489)a=RED+s-486;
 else if(k==SDLK_LEFT)a=LEFT;else if(k==SDLK_RIGHT)a=RIGHT;
 else if(k==SDLK_UP||s==480)a=UP;else if(k==SDLK_DOWN||s==481)a=DOWN;
 else if(k==SDLK_SPACE&&screen==KEYS)a=' ';
 else if(k==SDLK_RETURN&&screen==KEYS&&*query&&(e->key.keysym.mod&KMOD_CTRL))a=MEDIA;
 else if(k==SDLK_RETURN||k==SDLK_KP_ENTER||k==SDLK_SELECT||k==SDLK_SPACE)a=OK;
 else if(k==SDLK_BACKSPACE)a=DEL;
 else if(k==SDLK_AUDIOSTOP&&player.thread)a=BACK;
 else if(k==SDLK_AUDIOPLAY||k==SDLK_PAUSE)a=MEDIA;
 else if(s==285&&player.thread)a=LEFT;
 else if(s==286&&player.thread)a=RIGHT;
 else if(k>=SDLK_0&&k<=SDLK_9)a=k;
 else if(k>=SDLK_a&&k<=SDLK_z)a=k-32;
 else if(k>=SDLK_KP_1&&k<=SDLK_KP_9)a=49+k-SDLK_KP_1;
 else if(k==SDLK_KP_0)a='0';
 if(a){
  static Uint32 last;Uint32 now=SDL_GetTicks();
  buttonInput(now);
  if(e->key.repeat&&((a!=DEL&&(a<UP||a>RIGHT))||now-last<(player.thread?190u:125u)))return;
  if(e->key.repeat&&s>=480&&s<=481&&now-last<225)return;
  last=now;action(a);
 }
}


#include "screens.h"
#ifndef DESKTOP_TEST
int main(int argc,char**argv){
 int runTest=0,manual=0;for(int i=1;i<argc;i++){
  cJSON*params=cJSON_Parse(argv[i]);if(cJSON_IsTrue(prop(params,"manualLogin")))manual=1;if(cJSON_IsTrue(prop(params,"testVideo")))runTest=1;if(cJSON_IsTrue(prop(params,"testSeek")))runTest=2;if(cJSON_IsTrue(prop(params,"testStall")))runTest=3;if(cJSON_IsTrue(prop(params,"testSwitch")))runTest=4;cJSON_Delete(params);
 }
 setenv("EGL_PLATFORM","wayland",0);setenv("XDG_RUNTIME_DIR","/tmp/xdg",0);

 if(chdir("/media/developer/apps/usr/palm/applications/" APPID)!=0){
  char*self=SDL_GetBasePath();if(self){chdir(self);SDL_free(self);}
 }
 if(curl_global_init(CURL_GLOBAL_DEFAULT)||SDL_Init(0))return 1;
 if(!runTest&&!manual)boot(0);
 SDL_SetHint("SDL_WEBOS_ACCESS_POLICY_KEYS_BACK","true");SDL_SetHint("SDL_WEBOS_ACCESS_POLICY_KEYS_EXIT","true");
 SDL_SetHint(SDL_HINT_RENDER_SCALE_QUALITY,"1");
 if(SDL_InitSubSystem(SDL_INIT_VIDEO|SDL_INIT_TIMER)||TTF_Init())return 2;
 IMG_Init(IMG_INIT_JPG|IMG_INIT_PNG);
 SDL_DisplayMode mode={0};SDL_GetCurrentDisplayMode(0,&mode);
 win=SDL_CreateWindow(APPID,0,0,mode.w?mode.w:1280,mode.h?mode.h:720,SDL_WINDOW_FULLSCREEN);
 if(!win)return 3;
 render=SDL_CreateRenderer(win,-1,SDL_RENDERER_ACCELERATED|SDL_RENDERER_PRESENTVSYNC);
 if(!render)render=SDL_CreateRenderer(win,-1,SDL_RENDERER_ACCELERATED);
 if(!render)return 4;
 SDL_RenderSetLogicalSize(render,1280,720);
 if(runTest)screen=LOGIN;else if(manual)boot(1);
 Uint32 sample=SDL_GetTicks();int frames=0;
 while(running){
  Uint32 before=SDL_GetTicks();SDL_Event e;while(SDL_PollEvent(&e))handle(&e);
  pump();
  if(runTest&&screen==LOGIN&&!hidden){
   if(!beginVideo("","",runTest))say("Could not start the playback test.");
   runTest=0;
  }
  if(hidden){SDL_Delay(100);sample=SDL_GetTicks();frames=0;continue;}
  if(!draw()){SDL_Delay(16);sample=SDL_GetTicks();frames=0;continue;}
  frames++;
  Uint32 t=SDL_GetTicks();if(t-sample>=1000){fps=(int)(1000.0*frames/(t-sample)+.5);frames=0;sample=t;}
  /* Present already waits for vsync on LG. Pace only when it returns early. */
  if(t-before<9)SDL_Delay(15-(t-before));
 }
 if(reportFd>=0){close(reportFd);unlink(reportPath);}
 endVideo();resetInput();wipe(session,sizeof session);wipe(pin,sizeof pin);
 if(pic[0].thread||pic[1].thread||pic[2].thread||directory.thread||searching()||preview.thread||guide.thread||net.thread)_exit(0);
 for(int i=0;i<COUNT(fonts);i++)if(fonts[i])TTF_CloseFont(fonts[i]);
 SDL_DestroyRenderer(render);SDL_DestroyWindow(win);IMG_Quit();TTF_Quit();SDL_Quit();for(int i=0;i<COUNT(clients);i++)if(clients[i])curl_easy_cleanup(clients[i]);curl_global_cleanup();return 0;
}
#endif
