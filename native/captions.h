/* Plain-text WebVTT with optional cue IDs, timing settings and markup.
   The subtitle worker owns a private cue list until the main thread joins it. */
typedef struct {int start,end;char body[440];} Cue;
typedef struct {Cue *list;int n;char link[URLCAP];SDL_Thread*thread;SDL_atomic_t done,stop;int lang;} Captions;
static Captions cc;
static int stamp(const char*s){
 int h=0,m=0,b=0,ms=0;
 if(sscanf(s,"%3d:%2d:%2d.%3d",&h,&m,&b,&ms)!=4){
  h=0;if(sscanf(s,"%2d:%2d.%3d",&m,&b,&ms)!=3)return -1;
 }
 if(h<0||h>99||m<0||m>=60||b<0||b>=60||ms<0)return -1;
 return ((h*60+m)*60+b)*1000+ms;
}
static void cueText(char*dst,int cap,const char*s){
 int j=(int)strlen(dst);
 while(*s&&j<cap-5){
  if(*s=='<'){const char*end=strchr(s,'>');if(end){s=end+1;continue;}}
  if(*s=='{'){const char*end=strchr(s,'}');if(end){s=end+1;continue;}}
  if(!strncmp(s,"&amp;",5)){dst[j++]='&';s+=5;}
  else if(!strncmp(s,"&lt;",4)){dst[j++]='<';s+=4;}
  else if(!strncmp(s,"&gt;",4)){dst[j++]='>';s+=4;}
  else if(!strncmp(s,"&nbsp;",6)){dst[j++]=' ';s+=6;}
  else{int n=1;while(n<4&&(s[n]&192)==128)n++;memcpy(dst+j,s,n);j+=n;s+=n;}
 }
 dst[j]=0;
}
static void readVtt(Captions*t,char*data){
 if(!data)return;
 char*s=data,*p;Cue*cue=NULL;
 while(*s&&t->n<10000){
  p=s;s+=strcspn(s,"\r\n");if(*s){char sep=*s;*s++=0;if(sep=='\r'&&*s=='\n')s++;}
  if(!*p){cue=NULL;continue;}
  char*mid=strstr(p," --> ");
  if(mid){
   int a=stamp(p),b=stamp(mid+5);cue=NULL;
   if(a<0||b<=a)continue;
   if(t->n%128==0){Cue*q=realloc(t->list,sizeof(Cue)*(t->n+128));if(!q)return;t->list=q;}
   cue=&t->list[t->n++];*cue=(Cue){.start=a,.end=b};
  }else if(cue){
   if(*cue->body)cueText(cue->body,sizeof cue->body," ");
   cueText(cue->body,sizeof cue->body,p);
  }
 }
}
static const char*activeCue(const Captions*t,int ms){
 int lo=0,hi=t->n;
 while(lo<hi){int mid=(lo+hi)/2;if(t->list[mid].start<=ms)lo=mid+1;else hi=mid;}
 return lo&&ms<t->list[lo-1].end?t->list[lo-1].body:"";
}
#ifndef DESKTOP_TEST
static int stopCC(void*u,double a,double b,double c,double d){
 (void)u;(void)a;(void)b;(void)c;(void)d;return GET(stop)||SDL_AtomicGet(&cc.stop);
}
static int getCC(CURL*c,Block*b,const char*link){
 if(!https(link)||GET(stop)||SDL_AtomicGet(&cc.stop))return 0;
 curl_easy_setopt(c,CURLOPT_URL,link);curl_easy_setopt(c,CURLOPT_WRITEDATA,b);b->len=0;
 CURLcode rc=curl_easy_perform(c);long status=0;curl_easy_getinfo(c,CURLINFO_RESPONSE_CODE,&status);
 return rc==CURLE_OK&&status==200&&b->len;
}
static int ccThread(void*unused){
 (void)unused;Block raw={0},data={0};CURL*c=curl_easy_init();
 if(!c)goto done;
 streamOpts(c);curl_easy_setopt(c,CURLOPT_PROGRESSFUNCTION,stopCC);
 if(!getCC(c,&raw,cc.link))goto done;
 if(!strncmp(raw.buf,"#EXTM3U",7)){
  char*src=raw.buf,*line,path[URLCAP],base[URLCAP];char*effective=NULL;
  curl_easy_getinfo(c,CURLINFO_EFFECTIVE_URL,&effective);
  if(!effective||!https(effective))goto done;
  CP(base,effective);
  int parts=0;
  while((line=nextLine(&src))){
   if(!strncmp(line,"#EXT-X-KEY:",11))break;
   if(!*line||*line=='#')continue;
   if(++parts>64||!resolve(path,base,line)||!getCC(c,&data,path))break;
   readVtt(&cc,data.buf);
  }
 }else readVtt(&cc,raw.buf);
done:
 free(raw.buf);free(data.buf);if(c)curl_easy_cleanup(c);SDL_AtomicSet(&cc.done,1);return 0;
}
#endif
static void clearCC(void){
 if(cc.thread){SDL_AtomicSet(&cc.stop,1);SDL_WaitThread(cc.thread,NULL);}
 free(cc.list);memset(&cc,0,sizeof cc);
}
static void captionTick(void){
 if(cc.thread){
  if(!SDL_AtomicGet(&cc.done)){if(cc.lang!=GET(caption))SDL_AtomicSet(&cc.stop,1);return;}
  SDL_WaitThread(cc.thread,NULL);cc.thread=NULL;
 }
 if(cc.lang==GET(caption))return;
 clearCC();cc.lang=GET(caption);
 if(cc.lang>0&&cc.lang<=GET(nsubs)){
  CP(cc.link,player.subLink[cc.lang-1]);
#ifndef DESKTOP_TEST
  cc.thread=SDL_CreateThread(ccThread,"captions",NULL);
#endif
 }
}
