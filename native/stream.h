/* Bounded HLS VOD reader. All offsets in a Track index its own storage. */
#include <stdint.h>
#define URLCAP 4096
#define MAXDATA (10*1024*1024)
#define NLANG 12
typedef struct {char *buf; size_t len,cap;} Block;
typedef struct {char *url; int64_t at;} Part;
typedef struct {Block raw; char base[URLCAP]; Part *part; int n; int64_t duration;} Track;
typedef struct {char video[URLCAP],audio[NLANG][URLCAP],name[NLANG][60]; int w,h,count,preferred;
 char subLink[NLANG][URLCAP],subName[NLANG][60],qualityLink[8][URLCAP];
 int nsubs,nq,qw[8],qh[8],chosen;} Variants;
typedef struct {int offset,len; int64_t us;} Sample;
typedef struct {Block bytes; Sample frames[4096]; int n,i,hz,channels,profile;uint32_t sps;} Chunk;
static void disposeTrack(Track*t){free(t->raw.buf);free(t->part);memset(t,0,sizeof *t);}
static int https(const char*s){
 if(strncmp(s,"https://",8)||!s[8]||strlen(s)>=URLCAP||!printable(s)||strpbrk(s,"\r\n\t\"\\ "))return 0;
 size_t n=strcspn(s+8,"/?#");
 return n&&!memchr(s+8,'@',n);
}
static int resolve(char*out,const char*base,const char*path){
 if(!*path||!https(base))return 0;
 if(*path=='?'){
  int size=snprintf(out,URLCAP,"%.*s%s",(int)strcspn(base,"?#"),base,path);
  return size>0&&size<URLCAP&&https(out);
 }
 int n;
 if(!strncmp(path,"https://",8))n=snprintf(out,URLCAP,"%s",path);
 else if(!strncmp(path,"//",2))n=snprintf(out,URLCAP,"https:%s",path);
 else{
  if(strchr(path,':')&&strcspn(path,":")<strcspn(path,"/?#"))return 0;
  int root=8+(int)strcspn(base+8,"/?#"),pos=(int)strcspn(base,"?#");
  while(pos>root&&base[pos-1]!='/')pos--;
  if(path[0]=='/')pos=root;
  n=snprintf(out,URLCAP,"%.*s%s%s",pos,base,pos==root&&*path!='/'?"/":"",path);
 }
 return n>0&&n<URLCAP&&https(out);
}
static char *nextLine(char**s){
 if(!*s||!**s)return NULL;
 char*p=*s,*e=p+strcspn(p,"\r\n");if(*e)*e++=0;
 *s=e+strspn(e,"\r\n");return p;
}
static int attr(char*out,size_t cap,const char*s,const char*k){
 size_t n=strlen(k);*out=0;
 while(*s){
  const char*b=strchr(s,'=');if(!b)break;
  const char*v=b+1;int quoted=*v=='"';v+=quoted;
  const char*end=v+strcspn(v,quoted?"\"":",");
  if(b-s==(ptrdiff_t)n&&!strncmp(k,s,n)){
   if((size_t)(end-v)>=cap)return 0;
   memcpy(out,v,end-v);out[end-v]=0;return 1;
  }
  if(*end=='"')end++; if(*end!=',')break;s=end+1;
 }
 return 0;
}
static int master(Variants*m,char*data,const char*base){
 char*line;int score=-1,w=0,h=0,pending=0;char uri[URLCAP],tmp[80];
 if(!data||strncmp(data,"#EXTM3U",7))return 0;
 while((line=nextLine(&data))){
  if(!strncmp(line,"#EXT-X-MEDIA:",13)){
   char*s=line+13;int j=m->count;
   if(!attr(tmp,sizeof tmp,s,"TYPE")||!attr(uri,sizeof uri,s,"URI"))continue;
   if(eq(tmp,"SUBTITLES")&&m->nsubs<NLANG){
    int k=m->nsubs;
    if(!resolve(m->subLink[k],base,uri))continue;
    if(!attr(m->subName[k],60,s,"NAME"))attr(m->subName[k],60,s,"LANGUAGE");
    if(!*m->subName[k])snprintf(m->subName[k],60,"Track %d",k+1);
    m->nsubs++;continue;
   }
   if(!eq(tmp,"AUDIO")||j>=NLANG||!resolve(m->audio[j],base,uri))continue;
   if(!attr(m->name[j],sizeof m->name[j],s,"NAME"))attr(m->name[j],sizeof m->name[j],s,"LANGUAGE");
   if(attr(tmp,sizeof tmp,s,"DEFAULT")&&eq(tmp,"YES"))m->preferred=j;
   m->count++;
  }else if(!strncmp(line,"#EXT-X-STREAM-INF:",18)){
   pending=1;w=h=0;
   if(attr(tmp,sizeof tmp,line+18,"RESOLUTION")&&
      (sscanf(tmp,"%5dx%5d",&w,&h)!=2||w<=0||h<=0))pending=0;
   /* Do not select an HEVC, AV1, or VP9 rendition for the AVC decoder. */
   if(attr(tmp,sizeof tmp,line+18,"CODECS")&&!strstr(tmp,"avc1")&&!strstr(tmp,"avc3")&&
      (strstr(tmp,"hvc1")||strstr(tmp,"hev1")||strstr(tmp,"av01")||strstr(tmp,"vp09")))pending=0;
  }else if(*line&&*line!='#'&&pending){
   pending=0;int rank=(h<=720&&w<=1280)?20000+h:15000-h;
   if(h>1080||w>1920||w<0||h<0||!resolve(uri,base,line))continue;
   int seen=0;
   for(int i=0;i<m->nq;i++)if(m->qh[i]==h)seen=1;
   if(seen||m->nq>=COUNT(m->qh))continue;
   int index=m->nq++;m->qw[index]=w;m->qh[index]=h;CP(m->qualityLink[index],uri);
   if(rank>score){CP(m->video,uri);score=rank;m->w=w;m->h=h;m->chosen=index;}
  }else if(!strncmp(line,"#EXTINF:",8)){CP(m->video,base);break;}
 }
 if(!m->h){m->w=1280;m->h=720;}
 return *m->video&&m->w>0&&m->w<=1920&&m->h>0&&m->h<=1080;
}
static int parseTrack(Track*t){
 char*s=t->raw.buf,*line;int64_t dt=0;
 if(!s||strncmp(s,"#EXTM3U",7))return 0;
 while((line=nextLine(&s))){
  if(!strncmp(line,"#EXT-X-KEY:",11)||!strncmp(line,"#EXT-X-MAP:",11)||!strncmp(line,"#EXT-X-BYTERANGE:",17))return 0;
  if(!strncmp(line,"#EXTINF:",8)){
   double seconds=strtod(line+8,NULL);if(!(seconds>0&&seconds<=60))return 0;
   dt=(int64_t)(seconds*1e6+.5);
  }else if(*line&&*line!='#'&&dt){
   if(t->n>=24000||t->duration+dt>86400000000LL)return 0;
   if(!(t->n%128)){Part*p=realloc(t->part,(t->n+128)*sizeof *p);if(!p)return 0;t->part=p;}
   t->part[t->n++]=(Part){line,t->duration};t->duration+=dt;dt=0;
  }
 }
 return t->n>0;
}
static int indexAt(Track*t,int64_t us){
 int j=0;while(j+1<t->n&&t->part[j+1].at<=us)j++;return j;
}
static int adts(Chunk*c,int n,int64_t at){
 static const int rates[]={96000,88200,64000,48000,44100,32000,24000,22050,16000,12000,11025,8000,7350};
 int i=0;c->n=0;
 while(i+7<=n){
  unsigned char*p=(unsigned char*)c->bytes.buf+i;
  if(p[0]!=255||(p[1]&0xf6)!=0xf0){if(c->n)return 0;i++;continue;}
  int f=(p[2]>>2)&15,len=((p[3]&3)<<11)|(p[4]<<3)|(p[5]>>5);
  if(f>=COUNT(rates)||len<7||len>n-i||c->n>=COUNT(c->frames))return 0;
  c->hz=rates[f];c->profile=1+(p[2]>>6);c->channels=((p[2]&1)<<2)|(p[3]>>6);
  int j=c->n++;c->frames[j]=(Sample){i,len,at+j*1024000000LL/c->hz};i+=len;
 }
 return c->n&&c->channels>0;
}
/* A segment consists of 188-byte transport packets. Compact elementary
   payloads in place, excluding adaptation fields and PES stuffing. */
static int unpack(Chunk*c,int audio,int64_t at){
 unsigned char*b=(unsigned char*)c->bytes.buf;int n=(int)c->bytes.len;
 int pid=-1,left=0,out=0,first=0;int64_t origin=-1,low=INT64_MAX;c->n=c->i=0;
 if(n<376||n>MAXDATA)return 0;
 while(first+188<n&&(b[first]!=0x47||b[first+188]!=0x47))first++;
 for(int off=first;off+188<=n;off+=188){
  unsigned char*q=b+off;if(q[0]!=0x47)return 0;
  int id=((q[1]&31)<<8)|q[2],start=q[1]&64;
  if((pid!=-1&&pid!=id)||!(q[3]&16))continue;
  int k=4+((q[3]&32)?1+q[4]:0);if(k>=188)continue;
  unsigned char*p=q+k;int avail=188-k;
  if(start){
   if(avail<9||p[0]||p[1]||p[2]!=1||(audio?(p[3]&224)!=192:(p[3]&240)!=224)){if(pid==id)return 0;continue;}
   pid=id;if((q[3]&192)||(q[1]&128))return 0;
   int head=9+p[8],size=p[4]*256+p[5];if(head>avail)return 0;
   left=size?size+6-head:MAXDATA;if(left<0)return 0;
   if(!audio){
    if(!(p[7]&128)||head<14||c->n>=COUNT(c->frames))return 0;
    int64_t pts=((int64_t)(p[9]&14)<<29)|((int64_t)p[10]<<22)|((p[11]&254)<<14)|(p[12]<<7)|(p[13]>>1);
    if(origin==-1)origin=pts;
    int64_t delta=((pts-origin+(1LL<<32))&0x1ffffffffLL)-(1LL<<32);
    if(delta<low)low=delta;
    c->frames[c->n++]=(Sample){out,0,delta};
   }
   p+=head;avail-=head;
  }
  if(pid!=id||!left)continue;
  int copy=avail<left?avail:left;memmove(b+out,p,copy);out+=copy;left-=copy;
  if(!audio)c->frames[c->n-1].len+=copy;
 }
 if(audio)return adts(c,out,at);
 /* An AVC sequence parameter set identifies the coded format even when
    the playlist omits dimensions or repeats the same resolution label. */
 c->sps=0;
 for(int j=0;j+4<out&&j<65536;j++){
  if(b[j]||b[j+1]||b[j+2]!=1||(b[j+3]&31)!=7)continue;
  uint32_t fingerprint=2166136261u;
  int end=j+4;
  while(end<out&&end-j<4096){
   if(end+2<out&&!b[end]&&!b[end+1]&&b[end+2]<=1)break;
   fingerprint=(fingerprint^b[end++])*16777619u;
  }
  if(end-j<8||end-j>=4096)return 0;
  c->sps=fingerprint?fingerprint:1;break;
 }
 for(int j=0;j<c->n;j++){
  Sample*f=&c->frames[j];if(!f->len)return 0;
  f->us=at+(f->us-low)*1000000/90000;
  if(f->us-at>65000000)return 0;
 }
 return c->sps&&c->n>0;
}
