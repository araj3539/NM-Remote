/* webOS 4 ARM EABI. Bind to the TV's installed Starfish and ACB libraries.
   Keep callbacks independent from the SDL render thread. */
#include <dlfcn.h>
#include <stdbool.h>
typedef void (*SignalFn)(int,int64_t,const char*,void*);
typedef void (*AcbFn)(long,long,long,long,long,const char*);
typedef struct {
 void (*construct)(void*,const char*),(*release)(void*),(*feed)(void*,void*,const char*),(*freeString)(void*);
 bool (*load)(void*,const char*,SignalFn,void*),(*play)(void*),(*pause)(void*),(*unload)(void*),(*foreground)(void*),(*eos)(void*);
 bool (*flush)(void*);
 const char*(*id)(void*);
 long (*create)(void);
 bool (*init)(long,int,const char*,AcbFn),(*bind)(long,const char*),(*sink)(long,int);
 int (*state)(long,int,int,long*),(*window)(long,long,long,long,long,bool,long*),(*info)(long,const char*,long*),(*finish)(long);
 void (*destroy)(long);
} LG;
static LG lg;
static int linkLG(void){
 static void *s,*a,*lib;
 if(!s)s=dlopen("libplayerAPIs.so.1",RTLD_NOW|RTLD_LOCAL);
 if(!a)a=dlopen("libAcbAPI.so.1",RTLD_NOW|RTLD_LOCAL);
 if(!lib)lib=dlopen("libstdc++.so.6",RTLD_NOW|RTLD_LOCAL);
 if(!s||!a||!lib)return 0;
 #define BIND(handle,field,symbol) if(!(lg.field=dlsym(handle,symbol)))return 0
 #define SMP(field,tail) BIND(s,field,"_ZN17StarfishMediaAPIs" tail)
 #define ACB(field,tail) BIND(a,field,"AcbAPI_" tail)
 SMP(construct,"C1EPKc");SMP(release,"D1Ev");SMP(feed,"4FeedB5cxx11EPKc");
 SMP(load,"4LoadEPKcPFvixS1_PvES2_");SMP(play,"4PlayEv");SMP(pause,"5PauseEv");
 SMP(unload,"6UnloadEv");SMP(foreground,"16notifyForegroundEv");SMP(id,"10getMediaIDEv");SMP(eos,"7pushEOSEv");
 BIND(lib,freeString,"_ZNSt7__cxx1112basic_stringIcSt11char_traitsIcESaIcEED1Ev");
 ACB(create,"create");ACB(init,"initialize");ACB(bind,"setMediaId");ACB(sink,"setSinkType");
 ACB(state,"setState");ACB(window,"setDisplayWindow");ACB(info,"setMediaVideoData");
 ACB(finish,"finalize");ACB(destroy,"destroy");
 lg.flush=dlsym(s,"_ZN17StarfishMediaAPIs5flushEv");
 #undef SMP
 #undef BIND
 #undef ACB
 return 1;
}
typedef struct {
 void*obj;long plane;int attached,requested,started,announced;
 LoadedFormat loaded;
 SDL_atomic_t ready,seen,ended,failed,active,lastMs,drops;
} Decoder;
static Decoder dec;
static void planeEvent(long a,long b,long c,long d,long e,const char*s){
 (void)a;(void)b;(void)c;(void)d;(void)e;(void)s;
}
static void decoderEvent(int type,int64_t val,const char*info,void*context){
 Decoder*d=context;if(!SDL_AtomicGet(&d->active))return;
 long ticket=0;
 switch(type){
 case 0:SDL_AtomicSet(&d->lastMs,(int)(val/1000000));SDL_AtomicAdd(&d->seen,1);break;
 case 4:if(info)lg.info(d->plane,info,&ticket);break;
 case 0x12:case 0x13:SDL_AtomicSet(&d->failed,1);break;
 case 0x16:SDL_AtomicSet(&d->ready,1);break;
 case 0x1c:SDL_AtomicSet(&d->ended,1);break;
 case 0x30:SDL_AtomicAdd(&d->drops,1);break;
 }
}
static void planeState(int state){long ticket=0;lg.state(dec.plane,1,state,&ticket);}
static void closeDecoder(void){
 SDL_AtomicSet(&dec.active,0);
 if(dec.requested)lg.unload(dec.obj);
 if(dec.attached)planeState(0);
 if(dec.obj){lg.release(dec.obj);free(dec.obj);}
 if(dec.attached)lg.finish(dec.plane);
 if(dec.plane)lg.destroy(dec.plane);
 memset(&dec,0,sizeof dec);
}
static int resetPipeline(void){
 if(!dec.obj||!dec.requested||!dec.announced||!lg.flush||SDL_AtomicGet(&dec.failed))return 0;
 if(!lg.flush(dec.obj))return 0;
 SDL_AtomicSet(&dec.lastMs,0);SDL_AtomicSet(&dec.seen,0);SDL_AtomicSet(&dec.ended,0);
 dec.started=0;planeState(2);return 1;
}
static const char *startDecoder(int width,int height,int fps,Chunk*a){
 if(!linkLG())return "This TV lacks the required LG media interface.";
 dec.plane=lg.create();
 if(!dec.plane||!lg.init(dec.plane,10,APPID,planeEvent))return "LG could not reserve a video window.";
 dec.attached=1;dec.obj=calloc(1,16384);
 if(!dec.obj)return "Decoder memory is unavailable.";
 lg.construct(dec.obj,NULL);lg.foreground(dec.obj);
 const char*id=lg.id(dec.obj);
 if(!id||!lg.bind(dec.plane,id))return "LG could not attach the video window.";
 char data[2048];
 snprintf(data,sizeof data,
  "{\"args\":[{\"mediaTransportType\":\"BUFFERSTREAM\",\"option\":{\"appId\":\"" APPID "\","
  "\"queryPosition\":false,\"externalStreamingInfo\":{\"contents\":{\"codec\":{\"video\":\"H264\",\"audio\":\"AAC\"},"
  "\"esInfo\":{\"pauseAtDecodeTime\":true,\"ptsToDecode\":0,\"seperatedPTS\":true,\"videoFpsValue\":%d,\"videoFpsScale\":1},"
  "\"format\":\"RAW\",\"provider\":\"Chrome\",\"aacInfo\":{\"channels\":%d,\"format\":\"adts\",\"frequency\":%d,\"profile\":%d}},"
  "\"restartStreaming\":false,\"streamQualityInfo\":true,\"streamQualityInfoNonFlushable\":true,\"totalStreamSize\":256,"
  "\"bufferingCtrInfo\":{\"preBufferByte\":0,\"bufferMinLevel\":0,\"bufferMaxLevel\":0,\"qBufferLevelAudio\":0,\"qBufferLevelVideo\":0,"
  "\"srcBufferLevelAudio\":{\"minimum\":1024,\"maximum\":1048576},\"srcBufferLevelVideo\":{\"minimum\":1024,\"maximum\":8388608}}},"
  "\"adaptiveStreaming\":{\"audioOnly\":false,\"maxWidth\":%d,\"maxHeight\":%d,\"maxFrameRate\":%d}}}]}",
  fps,a->channels,a->hz/1000,a->profile,width,height,fps<30?30:fps);
 SDL_AtomicSet(&dec.active,1);
 if(!lg.load(dec.obj,data,decoderEvent,&dec))return "LG rejected this stream configuration.";
 dec.requested=1;long task=0;lg.window(dec.plane,0,0,width,height,true,&task);
 return NULL;
}
static void announce(void){
 if(!dec.announced&&SDL_AtomicGet(&dec.ready)){
  lg.sink(dec.plane,0);planeState(1);dec.announced=1;
  dec.started=lg.play(dec.obj);planeState(2);
 }
}
static int submit(Chunk*c,int audio,int64_t timeUs){
 Sample*f=&c->frames[c->i];char payload[200];
 snprintf(payload,sizeof payload,"{\"bufferAddr\":\"%p\",\"bufferSize\":%d,\"pts\":%lld,\"esData\":%d}",
  (void*)(c->bytes.buf+f->offset),f->len,(long long)(timeUs*1000),audio?2:1);
 /* GCC C++11 ABI uses a hidden return pointer before this for std::string.
    Its first word points to the data. Let the TV's own destructor free it. */
 union {uint64_t aligned[8];char*data;} result={0};
 lg.feed(&result,dec.obj,payload);
 const char*r=result.data?result.data:"";
 int status=strstr(r,"Ok")?1:(strstr(r,"BufferFull")||strstr(r,"Pending"))?0:-1;
 lg.freeString(&result);
 if(status==1){c->i++;if(!dec.started)dec.started=lg.play(dec.obj);}
 announce();return status;
}
