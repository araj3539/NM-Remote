#define DESKTOP_TEST
#include "main.c"
#undef NDEBUG
#include <assert.h>
#undef assert
#define assert(x) do{if(!(x)){fprintf(stderr,"Assertion failed line %d: %s\n",__LINE__,#x);exit(1);}}while(0)
static int logged=0,helpCalls=0,authCalls=0,reject=0;
void fixture(Job*j){
 const char *s=NULL;
 if(j->op==HOME)s=logged?"{\"status\":\"ok\",\"post\":[{\"cate\":\"Documentaries\",\"ids\":\"42,43,44,45,46,47\"},{\"cate\":\"Comedy\",\"ids\":\"101,102\"}]}":"{\"status\":\"otp\",\"post\":[{\"ids\":\"42\"}]}";
 if(j->op==GUIDE){
  assert(!j->token[0]&&!j->arg[0]);helpCalls++;
  s="{\"pub_msg\":\"\",\"pub_msg_img\":{\"img\":\"https://tv.imgcdn.kim/otp2.jpg\"}}";
 }
 if(j->op==BANNER){
  assert(!j->token[0]);
  SDL_RWops*rw=SDL_RWFromFile("dusk.jpg","rb");
  if(rw){
   j->size=(size_t)SDL_RWsize(rw);j->data=malloc(j->size);
   assert(SDL_RWread(rw,j->data,1,j->size)==j->size);SDL_RWclose(rw);
  }else j->image=SDL_CreateRGBSurfaceWithFormat(0,1040,280,32,SDL_PIXELFORMAT_ARGB8888);
 }
 if(j->op==AUTH&&reject){authCalls++;s="{\"status\":\"error\"}";}
 else if(j->op==AUTH){authCalls++;logged=1;s="{\"status\":\"ok\",\"usertoken\":\"test-only\"}";}
 if(j->op==DETAIL)s="{\"status\":\"ok\",\"title\":\"The Coast\",\"description\":\"A journey along a rugged coastline with brilliant, sweeping vistas.\",\"episodes\":[{\"id\":\"90\",\"title\":\"Part one\"},{\"id\":\"91\",\"title\":\"Part two\"}]}";
 if(j->op==SEARCH){
  assert(j->provider==j->tag);
  s=j->tag==0?"{\"ott\":\"nf\",\"status\":\"y\",\"searchResult\":[{\"id\":\"12\",\"t\":\"The Coast\"}]}":j->tag==1?"{\"ott\":\"pv\",\"status\":\"y\",\"searchResult\":[{\"id\":\"HELLO4\",\"t\":\"Sea\"}]}":"{\"ott\":\"hs\",\"status\":\"y\",\"searchResult\":[{\"id\":\"512\",\"t\":\"AB\"}]}";
 }
 if(j->op==PLAY)s="{\"status\":\"ok\",\"video_link\":\"https://example.invalid/test.mp4\"}";
 if(s){j->size=strlen(s);j->data=malloc(j->size+1);memcpy(j->data,s,j->size+1);}
}
static void waitForUI(void){for(int i=0;i<2500&&(net.thread||guide.thread);i++){SDL_Delay(1);pump();}assert(!net.thread&&!guide.thread);}
static void shot(const char*name){
 draw();
 SDL_Surface*surface=SDL_CreateRGBSurfaceWithFormat(0,1280,720,32,SDL_PIXELFORMAT_ARGB8888);
 SDL_RenderReadPixels(render,NULL,SDL_PIXELFORMAT_ARGB8888,surface->pixels,surface->pitch);
 SDL_SaveBMP(surface,name);SDL_FreeSurface(surface);
}
static void press(int sym,int scan){
 SDL_Event e;memset(&e,0,sizeof e);e.type=SDL_KEYDOWN;e.key.keysym.sym=sym;e.key.keysym.scancode=scan;handle(&e);
}
static Hit target(int mode,int a,int b){
 for(int i=nhit-1;i>=0;i--)if(hit[i].mode==mode&&hit[i].a==a&&hit[i].b==b)return hit[i];
 fprintf(stderr,"Missing target %d %d %d\n",mode,a,b);exit(1);
}
static void hoverItem(int mode,int a,int b){
 Hit h=target(mode,a,b);
 /* Simulate a deliberate return to pointer navigation. */
 if(buttonMode){lastButtonAt-=BUTTON_QUIET_MS;anchorKnown=1;anchorX=-100;anchorY=-100;}
 pointer(h.r.x+h.r.w/2,h.r.y+h.r.h/2,0);
 assert(pointing()&&pointed.mode==mode&&pointed.a==a&&pointed.b==b);
}
static unsigned pixel(int x,int y){
 Uint32 value=0;SDL_Rect rect={x,y,1,1};
 assert(SDL_RenderReadPixels(render,&rect,SDL_PIXELFORMAT_ARGB8888,&value,4)==0);
 return value&0xffffff;
}
int main(void){
 SDL_SetMainReady();SDL_SetHint("SDL_VIDEODRIVER","dummy");assert(SDL_Init(SDL_INIT_VIDEO|SDL_INIT_TIMER)==0);assert(TTF_Init()==0);
 win=SDL_CreateWindow("test",0,0,1280,720,SDL_WINDOW_HIDDEN);assert(win);
 render=SDL_CreateRenderer(win,-1,SDL_RENDERER_SOFTWARE);assert(render);
 start(&net,HOME,"",0);waitForUI();assert(screen==LOGIN&&!total);
 assert(!authCalls&&helpCalls==1&&loginArt);assert(!bannerAllowed("https://tv.imgcdn.kim.example/test"));
 assert(!bannerAllowed("http://tv.imgcdn.kim/test"));assert(!bannerAllowed("https://tv.imgcdn.kim/../test"));
 action(YELLOW);waitForUI();assert(!authCalls&&helpCalls==2&&loginArt);
 shot("../.test/login.bmp");assert(face(-43)&&labels[0].t);pointer(785,211,1);assert(eq(pin,"1"));action(DEL);
 press(SDLK_RIGHT,0);press(SDLK_RETURN,0);assert(eq(pin,"2"));action(DEL);
 hoverItem(KEYCAP,5,0);draw();assert(pixel(910,196)==TILE&&pixel(1076,295)==WHITE);
 press(SDLK_RETURN,0);assert(eq(pin,"6"));action(DEL);
 hoverItem(KEYCAP,3,0);press(SDLK_RIGHT,0);assert(focus==4&&!pointing());
 pointer(pointX+2,pointY,0);assert(!pointing());press(SDLK_RETURN,0);assert(eq(pin,"5"));action(DEL);
 for(int i=0;i<6;i++)press(SDLK_1+i,0);
 assert(focus==11&&strlen(pin)==6);action(OK);waitForUI();assert(!loginArt&&authCalls==1&&screen==LIBRARY&&total==2&&rows[0].n==6&&!pin[0]);
 for(int i=0;i<7;i++)action(RIGHT);assert(col==5);action(DOWN);assert(row==1&&col==1);action(UP);assert(row==0);
 draw();
 int oldCol=col,oldOffset=offset[row];
 for(int j=0;j<1000;j++)pointer(1245+j%2,405,0);
 assert(col==oldCol&&offset[row]==oldOffset);
 scroll[0]=offset[0]=0;col=0;shelfY=1;draw();
 hoverItem(TITLE,0,2);draw();
 Hit tile=target(TITLE,0,2);
 pointer(tile.r.x+tile.r.w+6,tile.r.y+50,0);draw();
 assert(pointerActive&&!pointing()&&!focused(0,1)&&pixel(51,380)!=WHITE);
 /* Moving geometry cannot drag an outline away from a stationary cursor. */
 pointer(tile.r.x+20,tile.r.y+50,0);
 assert(pointing()&&pointed.b==2);
 beginRegions();
 assert(!region(tile.r.x+237,tile.r.y,222,125,TITLE,0,2));
 region(tile.r.x,tile.r.y,222,125,TITLE,0,3);
 endRegions();assert(pointing()&&pointed.b==3);
 draw();hoverItem(TITLE,0,2);draw();
 assert(eq(displayID(),"44")&&pixel(51,380)!=WHITE&&pixel(525,380)==WHITE);
 press(0,485);press(SDLK_RIGHT,0);assert(zone==2&&row==0&&col==3&&!pointing());
 pointer(pointX+1,pointY+1,0);assert(!pointing()&&eq(displayID(),"45"));
 draw();hoverItem(TOP,2,0);press(SDLK_LEFT,0);assert(zone==0&&nav==1);
 press(SDLK_DOWN,0);draw();hoverItem(TITLE,0,1);
 assert(slideAllowed("https://occ-1.nflxso.net/dnm/api/path"));
 assert(!slideAllowed("https://nflxso.net.evil.com/dnm/api/path"));
 shot("../.test/browse.bmp");action(OK);assert(eq(selected,"43"));waitForUI();assert(screen==INFO&&episodes.n==2);action(RIGHT);assert(ep==1);shot("../.test/info.bmp");
 hoverItem(EPISODE,0,0);press(SDLK_RIGHT,0);assert(ep==1&&!pointing());
 action(OK);waitForUI();assert(player.thread&&screen==INFO);SET(duration,3600);SET(phase,3);SET(position,15);
 SET(hadFrame,1);
 player.overlay=SDL_GetTicks();SET(caption,1);cc.lang=1;
 char idleText[]="WEBVTT\n\n00:00.050 --> 00:01.000\nA quiet scene\n";
 readVtt(&cc,idleText);SET(clockMs,100);
 assert(draw()&&eq(player.lastCue,"A quiet scene"));assert(!draw());
 SET(clockMs,1000);assert(draw()&&!player.lastCue[0]);assert(!draw());
 SET(caption,0);clearCC();player.overlay=SDL_GetTicks()+3000;
 puts("PASS: static subtitle redraw skipped and expired subtitle cleared");
 Uint32 now=SDL_GetTicks();
 assert(cursorOff&&buttonMode);
 assert(allowMotion(650,530,lastButtonAt+BUTTON_QUIET_MS+10));
 assert(movedPointer(650,530,0,now));
 for(int i=0;i<400;i++)assert(!movedPointer(652,528,0,now+10*i));
 videoIdle(now+2599);assert(!cursorOff);
 videoIdle(now+2600);assert(cursorOff);
 videoIdle(now+3010);assert(!controlsUp(now+3010)&&!pointing());
 assert(!movedPointer(656,529,0,now+3100)&&cursorOff);
 assert(movedPointer(668,530,0,now+3250)&&!cursorOff);
 player.bar=2;videoIdle(now+7000);assert(!player.bar&&cursorOff);
 player.panel=1;videoIdle(now+7500);assert(controlsUp(now+7500));player.panel=0;
 assert(movedPointer(668,530,1,now)&&!cursorOff);
 assert(lowBuffer(6000,2800,5300,2550)&&!lowBuffer(6000,2800,5300,2500));
 assert(lowBuffer(6000,2800,5410,2450)&&lowBuffer(6000,2800,2800,5000));
 SET(position,155);CP(player.nowPlaying,"The Coast");draw();pointer(777,531,0);shot("../.test/player6.bmp");
 action(OK);assert(GET(seek)==1+(777-55)*3600/1170);SET(seek,0);SET(moving,0);
 player.bar=1;draw();hoverItem(TOOL,2,0);draw();
 assert(pixel(78,604)==TILE&&pixel(546,605)==WHITE);
 press(SDLK_RIGHT,0);assert(player.bar==4&&!pointing());
 SET(nq,3);press(SDLK_RETURN,0);assert(player.panel==3);draw();
 hoverItem(CHOICE,1,1);press(SDLK_DOWN,0);assert(player.option==2);
 press(0,482);assert(!player.panel);draw();
 puts("PASS: one highlight, matching pointer and OK targets, arrow handoff, jitter rejection, player menu and timeline");
 lastButtonAt-=BUTTON_QUIET_MS;pointer(600,300,0);SET(position,15);
 puts("PASS: idle timer, pointer jitter, motion and click wake, bar timeout, settings persistence, buffer guard");
 press(SDLK_RETURN,0);assert(GET(pause));press(SDLK_RIGHT,0);assert(GET(seek)==26);
 press(SDLK_UP,0);assert(player.bar==2);press(SDLK_LEFT,0);press(SDLK_LEFT,0);
 assert(player.bar==1&&GET(seek)==26);SET(tracks,2);press(0,487);assert(player.panel==1);action(DOWN);action(OK);assert(GET(language)==1);
 SET(nsubs,1);press(0,488);action(DOWN);action(OK);assert(GET(caption)==1);
 SET(nq,3);press(0,486);action(DOWN);action(OK);assert(GET(quality)==1);
 LoadedFormat active={1280,720,1,0,48000,2,2,0},want=active;
 assert(canReuse(active,want));
 want.w=1920;want.h=1080;want.quality=0;
 /* Playlist changed, then a seek cancelled its first read. The decoder is still 720p. */
 assert(!canReuse(active,want));assert(canReuse(want,want));assert(!canReuse(want,active));
 want=active;want.language=1;assert(!canReuse(active,want));
 want=active;want.hz=44100;assert(!canReuse(active,want));
 want=active;want.quality=0;assert(!canReuse(active,want));
 want=active;want.w=960;assert(!canReuse(active,want));
 want=active;want.sps=1138;assert(!canReuse(active,want));
 want=active;want.refresh=1;assert(!canReuse(active,want));
 press(0,486);action(OK);assert(GET(quality)==1&&GET(refresh)==1&&GET(seek)>0);
 puts("PASS: interrupted quality switch, matching-format reuse, track changes and forced picture refresh");
 action(YELLOW);action(DOWN);action(RIGHT);assert(player.captionSize==2);action(DOWN);action(LEFT);assert(player.captionOffset==-250);action(BACK);
 action('5');assert(GET(seek)==1801);
 draw();pointer(640,531,1);assert(GET(seek)==1801);

 CP(player.names[1],"English");CP(player.subName[0],"English");CP(player.qualities[1],"720p");
 SET(moving,0);SET(seek,0);SET(position,1800);releasePoint();
 shot("../.test/controls.bmp");press(0,482);assert(GET(stop));setCursor(0);SET(done,1);pump();assert(!player.thread&&screen==INFO&&buttonMode&&SDL_ShowCursor(SDL_QUERY)==SDL_DISABLE);
 SDL_Event lost={0};lost.type=SDL_WINDOWEVENT;lost.window.event=SDL_WINDOWEVENT_FOCUS_LOST;handle(&lost);
 assert(!buttonMode&&!cursorOff&&SDL_ShowCursor(SDL_QUERY)==SDL_ENABLE);
 press(0,482);assert(screen==LIBRARY);
 press(0,487);assert(screen==KEYS);press(SDLK_a,0);press(SDLK_RIGHT,0);
 assert(buttonMode&&cursorOff&&focus==1&&SDL_ShowCursor(SDL_QUERY)==SDL_DISABLE);
 /* Queued motion, visibility races and a click reported at the old key. */
 draw();Hit stale=target(KEYCAP,9,0);
 SDL_Event motion={0};motion.type=SDL_MOUSEMOTION;motion.motion.x=stale.r.x+5;motion.motion.y=stale.r.y+5;
 handle(&motion);press(0,484);handle(&motion);
 assert(!pointing()&&focus==1&&cursorOff);
 SDL_Event click={0};click.type=SDL_MOUSEBUTTONDOWN;click.button.button=SDL_BUTTON_LEFT;
 click.button.x=motion.motion.x;click.button.y=motion.motion.y;handle(&click);assert(eq(query,"AB"));
 Uint32 stamp=lastButtonAt;
 assert(!allowMotion(400,300,stamp+BUTTON_QUIET_MS-1));
 assert(!allowMotion(420,318,stamp+900)&&buttonMode&&cursorOff);
 assert(allowMotion(425,300,stamp+910)&&!buttonMode&&!cursorOff);
 SDL_Event wheel={0};wheel.type=SDL_MOUSEWHEEL;wheel.wheel.y=1;handle(&wheel);
 assert(buttonMode&&cursorOff&&!pointing());
 cursorNotice(1,lastButtonAt+800);assert(!cursorOff&&!pointing());
 assert(!allowMotion(anchorX+3,anchorY+2,lastButtonAt+810));
 press(SDLK_RIGHT,0);assert(cursorOff);
 SDL_Event repeat={0};repeat.type=SDL_KEYDOWN;repeat.key.keysym.sym=SDLK_RIGHT;repeat.key.repeat=1;
 lastButtonAt-=500;handle(&repeat);assert(SDL_GetTicks()-lastButtonAt<100&&cursorOff);
 puts("PASS: immediate key and wheel hide, delayed wake, jitter, stale click, key repeat, focus reset");
 focus=39;action(OK);SDL_Delay(3);pump();
 for(int i=0;i<500&&searching();i++){SDL_Delay(2);pump();}
 assert(screen==RESULTS&&results.n==3&&eq(resultItem(0)->name,"AB")&&results.hit[0].source==2);shot("../.test/search.bmp");
 hoverItem(KEYCAP,3,0);
 /* Sweep through all seven gutters in the first row one pixel at a time.
    A previous search result must never light up between adjacent keys. */
 for(int x=53;x<556;x++){
  pointer(x,270,0);
  assert(pointerActive&&pointing()&&pointed.mode==KEYCAP&&pointed.a==(x-49)/64);
 }
 pointer(580,270,0);draw();
 assert(!pointing()&&pointerActive&&!focused(0,1)&&pixel(605,214)!=WHITE);
 hoverItem(KEYCAP,3,0);press(SDLK_LEFT,0);assert(screen==KEYS&&focus==2);draw();
 hoverItem(RESULT,1,0);press(SDLK_RIGHT,0);assert(screen==RESULTS&&scol==2);
 action(YELLOW);assert(filter==0&&results.n==1&&eq(resultItem(0)->name,"The Coast"));
 action(YELLOW);assert(filter==1&&results.n==1&&eq(resultItem(0)->id,"HELLO4"));
 action(OK);assert(net.provider==1);waitForUI();assert(screen==INFO);
 action(OK);assert(net.provider==1);waitForUI();assert(player.thread);endVideo();action(BACK);
 action(YELLOW);assert(filter==2&&results.n==1);action(YELLOW);assert(filter==-1&&results.n==3);
 changeFilter(4);assert(!results.n&&screen==KEYS);
 changeFilter(-1);assert(results.n==3);submitSearch();assert(screen==RESULTS);
 unsigned char png[24]="\x89PNG\r\n\x1a\n\0\0\0\rIHDR";
 png[18]=5;png[22]=3;assert(artHeaderOK(png,sizeof png));
 png[16]=1;assert(!artHeaderOK(png,sizeof png));assert(!artHeaderOK(png,17));
 unsigned char jpg[]={255,216,255,192,0,8,8,2,208,5,0,3};
 assert(artHeaderOK(jpg,sizeof jpg));jpg[9]=255;assert(!artHeaderOK(jpg,sizeof jpg));
 assert(!artHeaderOK(jpg,9));
 Job cell={0};
 for(int i=0;i<100;i++){
  snprintf(cell.url,sizeof cell.url,"https://imgcdn.kim/poster/341/%d.jpg",i);
  cell.data=calloc(100001,1);cell.size=100000;keepArt(&cell);assert(stored<=ART_BUDGET);
 }
 recallArt(&cell);assert(cell.cached&&cell.size==100000&&artReuse==1);reset(&cell);
 for(int i=0;i<COUNT(compressed);i++)forgetArt(i);assert(stored==0);

 action(BACK);action(BACK);assert(screen==LIBRARY);press(0,489);assert(stats);
 press(0,486);waitForUI();assert(!session[0]&&screen==LOGIN);
 assert(!https("file:///abc")&&!https("http://example.org")&&!https("https://test.invalid/\n"));
 Job j={0};j.op=AUTH;j.data="{\"status\":\"error\"}";acceptReply(&j);assert(strstr(message,"rejected"));
 j.data="{\"status\":\"ok\"}";acceptReply(&j);assert(strstr(message,"No usable"));
 j.data="{}";acceptReply(&j);assert(strstr(message,"Unexpected"));assert(!session[0]);
 j.op=HOME;j.data="invalid";screen=START;acceptReply(&j);assert(screen==FAIL);j.data="{\"status\":\"error\"}";acceptReply(&j);assert(screen==FAIL);
 char url[URLCAP];assert(resolve(url,"https://example.org/f/m?x","track/a")&&eq(url,"https://example.org/f/track/a"));
 assert(resolve(url,"https://example.org/f/m","/audio")&&eq(url,"https://example.org/audio"));
 assert(!resolve(url,"https://example.org/a","http://example.com/test"));
 assert(resolve(url,"https://example.org/f/list?old","?new")&&eq(url,"https://example.org/f/list?new"));
 assert(!https("https://user@example.org/")&&!https("https://bad host/path"));
 Variants*m=calloc(1,sizeof *m);
 char data[]="#EXTM3U\n#EXT-X-MEDIA:TYPE=SUBTITLES,NAME=\"English\",URI=\"captions.m3u8\"\n#EXT-X-MEDIA:TYPE=AUDIO,NAME=\"Hindi\",URI=\"a\"\n#EXT-X-MEDIA:TYPE=AUDIO,NAME=\"English\",DEFAULT=YES,URI=\"b\"\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1920x1080\n1080\n#EXT-X-STREAM-INF:BANDWIDTH=2,RESOLUTION=1280x720\n720\n#EXT-X-STREAM-INF:RESOLUTION=854x480\n480";
 assert(master(m,data,"https://host/playlist")&&m->count==2&&m->preferred==1&&eq(m->video,"https://host/720")&&m->w==1280);
 assert(m->nq==3&&m->chosen==1&&m->qh[2]==480&&m->nsubs==1&&eq(m->subLink[0],"https://host/captions.m3u8"));free(m);
 m=calloc(1,sizeof *m);
 char mixed[]="#EXTM3U\n#EXT-X-STREAM-INF:RESOLUTION=1280x720,CODECS=\"hvc1.1\"\na\n#EXT-X-STREAM-INF:RESOLUTION=1280x720,CODECS=\"avc1.64001F,mp4a.40.2\"\nb\n#EXT-X-STREAM-INF:RESOLUTION=bad\nc";
 assert(master(m,mixed,"https://host/list")&&m->nq==1&&eq(m->video,"https://host/b"));free(m);
 puts("PASS: pointer-only gaps on Home and Search, moving shelves and keyboard sweep");
 puts("PASS: empty search filter recovery, mixed codecs, malformed dimensions and playlist URL resolution");
 char vtt[]="WEBVTT\r\n\r\n1\r\n00:02:42.458 --> 00:02:43.583 align:center\r\n<i>Hello</i>\r\n&amp; goodbye!\r\n\r\n03:02.001 --> 03:04.000\nTwo\n";
 Captions tcc={0};readVtt(&tcc,vtt);
 assert(tcc.n==2&&eq(activeCue(&tcc,162458),"Hello & goodbye!")&&!*activeCue(&tcc,163583)&&eq(activeCue(&tcc,183000),"Two"));free(tcc.list);

 Track t={0};char media[]="#EXTM3U\r\n#EXTINF:5.123,\r\na.ts\r\n#EXTINF:5,\r\nb.ts";
 t.raw.buf=media;assert(parseTrack(&t)&&t.n==2&&t.duration==10123000&&indexAt(&t,5500000)==1);free(t.part);
 char enc[]="#EXTM3U\n#EXT-X-KEY:METHOD=AES-128\n#EXTINF:5,\na.ts";t=(Track){0};t.raw.buf=enc;assert(!parseTrack(&t));
 Chunk*c=calloc(1,sizeof *c);c->bytes.buf=malloc(200000);
 for(int i=0;i<2;i++){
  FILE*f=fopen("bars.ts","rb");assert(f);c->bytes.len=fread(c->bytes.buf,1,200000,f);fclose(f);
  assert(unpack(c,i,0));printf("Test clip track %d frames %d, sample rate %d, channels %d\n",i,c->n,c->hz,c->channels);
  assert(i?(c->n>=281&&c->hz==48000&&c->channels==2):(c->n==144));
  for(int j=0;j<c->n;j++)assert(c->frames[j].len>0&&c->frames[j].offset+c->frames[j].len<=(int)c->bytes.len&&c->frames[j].us>=0&&c->frames[j].us<6100000);
 }
 uint32_t priorSPS=0;
 for(int res=720;res<=1080;res+=360){
  for(int audio=0;audio<2;audio++){
   FILE*f=fopen(res==720?"switch720.ts":"switch1080.ts","rb");assert(f);
   c->bytes.len=fread(c->bytes.buf,1,200000,f);fclose(f);
   assert(unpack(c,audio,0));assert(audio?c->hz==48000:c->n==144);
   if(!audio){assert(c->sps&&c->sps!=priorSPS);priorSPS=c->sps;}
  }
 }
 free(c->bytes.buf);free(c);
 /* Normal start, explicit sign-out, rejection, and the manual override. */
 int before=authCalls;boot(0);waitForUI();
 assert(authCalls==before+1&&screen==LIBRARY&&*session&&!*pin);
 action(RED);waitForUI();assert(screen==LOGIN&&!session[0]&&loginArt);
 logged=0;reject=1;boot(0);waitForUI();
 assert(authCalls==before+2&&screen==LOGIN&&!session[0]&&loginArt&&!quickAttempt);
 for(int i=0;i<30;i++)pump();
 assert(authCalls==before+2);
 boot(1);waitForUI();assert(screen==LOGIN&&loginArt&&authCalls==before+2);
 reject=0;for(int i=0;i<6;i++)press(SDLK_1+i,0);
 action(OK);waitForUI();assert(screen==LIBRARY&&authCalls==before+3&&*session);
 Job expired={.op=HOME,.data="{\"status\":\"otp\"}"};
 acceptReply(&expired);waitForUI();assert(screen==LOGIN&&loginArt&&!*session);
 puts("PASS: public code startup, manual sign-out, rejected code with no retry, explicit manual mode, later OTP and manual recovery");
 /* Offline preview, made entirely with the bundled illustration and fixtures. */
 screen=START;shot("../.test/startup.bmp");
 screen=LIBRARY;zone=1;featureN=1;feature=heroBtn=section=0;
 CP(featured[0].name,"The Coast");CP(featured[0].id,"42");CP(featured[0].metadata,"2026     1h 42m     HD");
 CP(featured[0].desc,"Beyond the mountains, a small fishing town prepares for the last crossing of the season.");
 CP(rows[0].name,"Evening picks");CP(rows[1].name,"Documentaries");
 CP(rows[0].items[0].name,"Northern Lights");CP(rows[0].items[1].name,"In the Valley");
 CP(rows[0].items[2].name,"Blue Hour");CP(rows[0].items[3].name,"On the Horizon");CP(rows[0].items[4].name,"Last Light");
 CP(backdrop,"https://imgcdn.kim/poster/h/------------------.jpg");
 if(art[0].t)SDL_DestroyTexture(art[0].t);
 art[0]=(Art){.t=IMG_LoadTexture(render,"dusk.jpg"),.created=SDL_GetTicks()-500};
 CP(art[0].url,"https://imgcdn.kim/poster/h/42.jpg");assert(art[0].t);
 stats=0;say("");shot("../.test/home.bmp");
 press(0,505);assert(!running);
 puts("PASS: separate instruction fetch, banner decoding, refresh, rejection and malformed session, offline login gate, session, keypad, pointer, arrows, colour keys, focus bounds, library, title, episode, search, in-app controls, audio, quality, CC, timing, HLS variants, stable hover, Back, sign out, URL & JSON errors, Exit");
 return 0;
}
