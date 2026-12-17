enum {FILTER=1,KEYCAP,TOP,HERO,FEATURE,TITLE,CHEV,EPISODE,SEASON,RESULT,CMD,TOOL,CHOICE,SEEK,DISMISS};
typedef struct{SDL_Rect r;int mode,a,b;} Hit;
static Hit hit[120],pointed;
static int nhit,pointX,pointY,pointKnown,pointerActive,layout=-1;
/* Keep a target by function and item, never by its position in the draw list.
   Hovering must not reflow a shelf or scroll the choices underneath the hand. */
static int viewKey(void){return player.thread?100+player.panel:screen;}
static void releasePoint(void){
 if(pointed.mode==TITLE&&screen==LIBRARY&&zone==2)changedAt=SDL_GetTicks();
 pointed.mode=0;
}
static int pointing(void){return pointed.mode&&layout==viewKey();}
/* Pointer ownership does not end between targets. Blank space has no
   highlight, even when the D-pad's saved selection is on another row. */
static int focused(int hover,int arrows){return pointerActive?hover:arrows;}
static int containsPoint(SDL_Rect r){
 return pointX>=r.x&&pointX<r.x+r.w&&pointY>=r.y&&pointY<r.y+r.h;
}
static Hit targetAtPointer(void){
 for(int i=nhit-1;i>=0;i--)if(containsPoint(hit[i].r))return hit[i];
 return (Hit){0};
}
static int pointedTile(void){
 return pointing()&&pointed.mode==TITLE&&zone==2&&pointed.a<total&&pointed.b<rows[pointed.a].n;
}
static int focusRow(void){return pointedTile()?pointed.a:row;}
static int focusCol(void){return pointedTile()?pointed.b:col;}
static void beginRegions(void){
 if(layout!=viewKey()){releasePoint();layout=viewKey();}
 nhit=0;
}
static void trackPoint(Hit h){
 if(h.mode==DISMISS)h.mode=0;
 if(h.mode==pointed.mode&&h.a==pointed.a&&h.b==pointed.b){pointed=h;return;}
 releasePoint();pointed=h;
 if(pointedTile())changedAt=SDL_GetTicks();
}
static void endRegions(void){
 /* A shelf may animate under a stationary pointer. Resolve the topmost
    visible target after clipping so OK and the outline stay together. */
 if(pointerActive&&!net.thread&&layout==viewKey())trackPoint(targetAtPointer());
 else if(!pointerActive||net.thread)releasePoint();
}
static void handoff(void);
static void invoke(Hit h,int x);
/* The app, not an individual screen or decoder, owns the input mode.
   A press often comes with stale motion and a late CURSOR_SHOW. Keep the
   D-pad in charge across repeat events and async screen transitions. */
enum { BUTTON_QUIET_MS=350, POINTER_TRAVEL=24 };
static Uint32 lastButtonAt;
static int anchorX,anchorY,anchorKnown;
static void buttonInput(Uint32 now){
 if(!buttonMode){anchorKnown=pointKnown;anchorX=pointX;anchorY=pointY;}
 pointerActive=0;buttonMode=1;lastButtonAt=now;setCursor(0);
}
static int allowMotion(int x,int y,Uint32 now){
 if(!buttonMode)return 1;
 if(!anchorKnown||now-lastButtonAt<BUTTON_QUIET_MS){
  anchorX=x;anchorY=y;anchorKnown=1;return 0;
 }
 if(abs(x-anchorX)<POINTER_TRAVEL&&abs(y-anchorY)<POINTER_TRAVEL)return 0;
 buttonMode=0;pointKnown=player.hasPoint=0;setCursor(1);return 1;
}
static void cursorNotice(int show,Uint32 now){
 if(!show){
  if(player.thread){handoff();pointerActive=0;}
  /* Leave the last library target in place for the upcoming arrow. */
  cursorOff=1;return;
 }
 if(buttonMode&&now-lastButtonAt<BUTTON_QUIET_MS){
  cursorOff=0;setCursor(0);return;
 }
 /* Some TVs stop sending motion until the remote is shaken. A wake alone
    must never change focus. Wait for travel or a click before targeting. */
 if(player.thread)player.pointerAt=now;
 cursorOff=0;
#ifdef DESKTOP_TEST
 SDL_ShowCursor(SDL_ENABLE);
#endif
}
static void resetInput(void){
 releasePoint();pointerActive=pointKnown=player.hasPoint=anchorKnown=buttonMode=0;setCursor(1);
}
/* Ignore duplicate coordinates and small motion from a resting remote.
   The anchor stays fixed until motion exceeds the threshold. */
static int movedPointer(int x,int y,int click,Uint32 now){
 int limit=cursorOff?9:5;
 if(!click&&player.hasPoint&&abs(x-player.pointerX)<limit&&abs(y-player.pointerY)<limit)return 0;
 player.pointerX=x;player.pointerY=y;player.hasPoint=1;
 player.pointerAt=now;player.overlay=now+3000;
 setCursor(1);return 1;
}
static void videoIdle(Uint32 now){
 if(!player.thread)return;
 if(now-player.pointerAt>=2600&&!cursorOff){
  handoff();pointerActive=0;setCursor(0);
 }
 if(!player.panel&&!GET(pause)&&(Sint32)(now-player.overlay)>=0)player.bar=0;
}
static int controlsUp(Uint32 now){
 return !GET(hadFrame)||GET(pause)||GET(moving)||GET(seek)||player.panel||player.bar||GET(stop)||(Sint32)(player.overlay-now)>0;
}

static const char chars[]="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
static int region(int x,int y,int w,int h,int mode,int a,int b){
 if(nhit>=COUNT(hit))return 0;
 Hit target={{x,y,w,h},mode,a,b};hit[nhit++]=target;
 return pointerActive&&pointing()&&pointed.mode==mode&&pointed.a==a&&pointed.b==b&&containsPoint(target.r);
}
static int itemsIn(int panel){
 return panel==1?GET(tracks):panel==2?GET(nsubs)+3:GET(nq);
}
static void settings(int p){
 player.panel=p;player.bar=0;
 player.option=p==1?GET(language):p==2?GET(caption):GET(quality);
}
static void seekTo(int seconds){
 if(GET(duration)<2)return;
 int to=clamp(seconds,GET(duration)-1);
 SET(requestedAt,(int)SDL_GetTicks());SET(moving,1);SET(position,to);
 SET(seek,1+to);
}
static void changeChoice(int dir){
 int p=player.panel,i=player.option;
 if(p==2&&i>GET(nsubs)){
  if(i==GET(nsubs)+1)player.captionSize=(player.captionSize+dir+3)%3;
  else player.captionOffset=clamp(player.captionOffset+dir*250+5000,10000)-5000;
  return;
 }
 if(!itemsIn(p)||i<0||i>=itemsIn(p))return;
 if(p==2)SET(caption,i);
 else if(p==1&&i!=GET(language)){SET(language,i);seekTo(GET(position));}
 else if(p==3){
  if(i==GET(quality))SDL_AtomicAdd(&player.refresh,1);
  else SET(quality,i);
  seekTo(GET(position));
 }
 player.panel=0;
}
static void videoKey(int key){
 player.overlay=SDL_GetTicks()+3200;
 if(key==BACK){
  if(player.panel||player.bar){player.panel=player.bar=0;return;}
  SET(stop,1);return;
 }
 if(key==GREEN||key==YELLOW||key==RED){settings(key==GREEN?1:key==YELLOW?2:3);return;}
 if(player.panel){
  int n=itemsIn(player.panel);
  if(n)player.option=clamp(player.option,n-1);
  if(key==UP||key==DOWN){if(n)player.option=clamp(player.option+(key==UP?-1:1),n-1);}
  else if(key==OK)changeChoice(1);
  else if(key==LEFT||key==RIGHT){
   if(player.panel==2&&player.option>GET(nsubs))changeChoice(key==LEFT?-1:1);
   else settings(1+(player.panel-1+(key==RIGHT?1:2))%3);
  }
  return;
 }
 if(player.bar&&key!=MEDIA){
  if(key==LEFT||key==RIGHT)player.bar=1+clamp(player.bar-1+(key==LEFT?-1:1),3);
  if(key==UP||key==DOWN)player.bar=0;
  if(key==OK){
   if(player.bar==1){SET(pause,!GET(pause));player.bar=0;}
   else settings(player.bar-1);
  }
  return;
 }
 if(key==OK||key==MEDIA)SET(pause,!GET(pause));
 if(key==UP||key==DOWN)player.bar=2;
 if(key==LEFT||key==RIGHT){
  int at=GET(seek);at=at?at-1:GET(position);
  int to=clamp(at+(key==RIGHT?10:-10),GET(duration)>0?GET(duration)-1:0);
  if(to!=at)seekTo(to);
 }
 if(key>='0'&&key<='9')seekTo((key-'0')*GET(duration)/10);
}
static void changeFilter(int which){
 filter=which;say("");
 if(*query&&!lookupDue&&!searching()){autoSelect=screen==RESULTS;combine();}
}
static void beginSearch(void){
 clearSearch();filter=-1;
 screen=KEYS;focus=0;query[0]=0;lookupDue=0;results.n=autoSelect=searchTop=0;say("");
}
static void editSearch(void){
 clearSearch();lookupDue=strlen(query)>=2?SDL_GetTicks()+420:0;say("");
}
static void submitSearch(void){
 if(!*query){say("Enter a title first.");return;}
 if(results.n){screen=RESULTS;return;}
 autoSelect=1;
 if(!searchMask)lookupDue=SDL_GetTicks()|1;
}
static void activate(int key){
 int auth=screen==LOGIN;char*s=auth?pin:query;int n=(int)strlen(s);
 if(key==BACK){if(auth)running=0;else{clearSearch();screen=LIBRARY;say("");}return;}
 if(key==DEL){if(n)s[n-1]=0;if(!auth)editSearch();return;}
 if(key>=UP&&key<=RIGHT){
  int d=auth?3:8,last=auth?11:39;
  if(key==LEFT&&focus%d)focus--;
  if(key==RIGHT){
   if(focus%d!=d-1)focus++;
   else if(!auth&&results.n){screen=RESULTS;scol=searchTop*3;}
  }
  if(key==UP&&focus>=d)focus-=d;
  if(key==DOWN&&focus+d<=last)focus+=d;

  return;
 }
 if(key==MEDIA&&!auth){submitSearch();return;}
 if(key==OK){
  if(auth&&focus==11){
   if(n!=6){say("Enter all six digits.");return;}
   start(&net,AUTH,s,0);wipe(pin,sizeof pin);return;
  }
  if(!auth&&focus==39){submitSearch();return;}
  if((auth&&focus==9)||(!auth&&focus==37)){activate(DEL);return;}
  if(!auth&&focus==38){query[0]=0;editSearch();return;}
  key=auth?(focus<9?49+focus:48):(focus==36?' ':chars[focus]);
 }
 if(n<(auth?6:38)&&((key>='0'&&key<='9')||(!auth&&((key>='A'&&key<='Z')||key==' ')))){
  s[n]=(char)key;s[n+1]=0;say("");if(auth&&n==5)focus=11;if(!auth)editSearch();
 }
}
static void chooseTitle(const char*id,int direct){
 if(!valid(id))return;
 selectedProvider=screen==RESULTS?results.hit[scol].source:0;CP(selected,id);previous=screen;start(&net,direct?PLAY:DETAIL,selected,0);
}
static void pickTile(int r,int c){
 zone=2;row=clamp(r,total-1);Row*l=rows+row;col=clamp(c,l->n-1);
 if(col<offset[row])offset[row]=col;if(col>=offset[row]+5)offset[row]=col-4;
 changedAt=SDL_GetTicks();say("");
}
static void moveFeature(int delta){
 if(!featureN)return;
 feature=(feature+featureN+delta)%featureN;changedAt=SDL_GetTicks();zone=1;heroBtn=0;
}
static void topAction(int i){
 if(i==3){beginSearch();return;}
 if(i==section){zone=featureN?1:2;row=col=heroBtn=0;offset[0]=0;changedAt=SDL_GetTicks();return;}
 start(&net,HOME,"",i);
}
/* Transfer the highlighted item before advancing the D-pad. A webOS cursor
   hide notification can arrive before the corresponding key event. */
static void handoff(void){
 if(!pointing()){releasePoint();return;}
 Hit h=pointed;releasePoint();int a=h.a;
 switch(h.mode){
  case TOP: zone=0;nav=a;break;
  case FEATURE: if(a<featureN){feature=a;moveFeature(0);}break;
  case HERO: zone=1;heroBtn=a;break;
  case TITLE: if(a<total&&h.b<rows[a].n)pickTile(a,h.b);break;
  case KEYCAP: if(screen==RESULTS)screen=KEYS;focus=a;break;
  case RESULT: if(a<results.n){screen=RESULTS;scol=a;}break;
  case EPISODE: infoFocus=0;if(a<episodes.n)ep=a;break;
  case SEASON: infoFocus=1;break;
  case CHOICE: if(player.panel&&a<itemsIn(player.panel))player.option=a;break;
  case TOOL: if(!player.panel)player.bar=a+1;break;
  case SEEK: player.bar=0;break;
  default:break;
 }
}
static void action(int key){
 if(net.thread)releasePoint();
 if(key==OK&&pointing()&&!net.thread){
  Hit h=pointed;releasePoint();invoke(h,pointX);return;
 }
 if((key>=UP&&key<=RIGHT)||key==MEDIA)handoff();
 else releasePoint();
 if(key==EXIT){running=0;return;}
 if(key==BLUE){stats=!stats;return;}
 if(player.thread){videoKey(key);return;}
 if(net.thread){
  if(key==RED&&screen==START){SDL_AtomicSet(&net.stop,1);showLogin("");return;}
  if(key==BACK){
   if(screen==START)running=0;
   else {SDL_AtomicSet(&net.stop,1);say("");}
  }
  return;
 }
 if(screen==FAIL){if(key==RED){showLogin("");return;}if(key==OK){if(*session){screen=START;start(&net,HOME,"",0);}else showLogin("");}if(key==BACK)running=0;return;}
 if(screen==LOGIN&&key==GREEN){say("");beginVideo("","",1);return;}
 if(screen==LOGIN&&key==YELLOW){say("");refreshHelp();return;}
 if((screen==KEYS||screen==RESULTS)&&key==YELLOW){
  int f=filter+1;while(f<NP&&!enabled[f])f++;changeFilter(f>=NP?-1:f);return;
 }
 if(screen==LOGIN||screen==KEYS){activate(key);return;}
 if(screen==START)return;
 if(key==RED){showLogin("Signed out. You can enter a different TV code here.");return;}
 if(key==GREEN){beginSearch();return;}
 if(key==YELLOW){start(&net,HOME,"",section);return;}
 if(screen==INFO){
  if(key==BACK){screen=previous;say("");return;}
  if(key==UP&&seasonN)infoFocus=1;
  if(key==DOWN)infoFocus=0;
  if(key==LEFT||key==RIGHT){
   int dir=key==LEFT?-1:1;
   if(infoFocus&&seasonN){int next=clamp(season+dir,seasonN-1);if(next!=season)start(&net,EPISODES,seasonIds[next],next);}
   else if(episodes.n)ep=clamp(ep+dir,episodes.n-1);
  }
  if(key==OK||key==MEDIA){
   if(infoFocus){infoFocus=0;return;}
   start(&net,PLAY,episodes.n?episodes.items[ep].id:selected,0);
  }
  return;
 }
 if(screen==RESULTS){
  if(!results.n){screen=KEYS;return;}
  if(key==BACK||(key==LEFT&&scol%3==0)){screen=KEYS;return;}
  if(key==UP&&scol>=3)scol-=3;
  if(key==DOWN&&scol+3<results.n)scol+=3;
  if(key==LEFT&&scol>0)scol--;
  if(key==RIGHT&&scol+1<results.n)scol++;
  if(scol/3<searchTop)searchTop=scol/3;
  if(scol/3>=searchTop+3)searchTop=scol/3-2;
  if(key==OK||key==MEDIA)chooseTitle(resultItem(scol)->id,key==MEDIA);
  return;
 }
 if(key==BACK){
  if(zone==2&&featureN){zone=1;heroBtn=0;changedAt=SDL_GetTicks();}
  else if(zone==0)zone=featureN?1:2;else running=0;return;
 }
 if(zone==0){
  if(key==LEFT||key==RIGHT)nav=clamp(nav+(key==LEFT?-1:1),3);
  if(key==DOWN){zone=featureN?1:2;heroBtn=0;changedAt=SDL_GetTicks();}
  if(key==OK)topAction(nav);return;
 }
 if(zone==1){
  if(key==UP){zone=0;nav=section;}
  if(key==DOWN)pickTile(0,offset[0]);
  if(key==LEFT){if(heroBtn)heroBtn--;else moveFeature(-1);}
  if(key==RIGHT){if(heroBtn<1)heroBtn++;else moveFeature(1);}
  if(key==OK||key==MEDIA)chooseTitle(displayID(),key==MEDIA||!heroBtn);
  return;
 }
 if(key==UP&&row==0){zone=featureN?1:0;heroBtn=0;nav=section;changedAt=SDL_GetTicks();return;}
 if(key==UP||key==DOWN){
  int r=clamp(row+(key==DOWN?1:-1),total-1);pickTile(r,offset[r]+col-offset[row]);
 }
 if(key==LEFT||key==RIGHT)pickTile(row,col+(key==LEFT?-1:1));
 if(key==OK||key==MEDIA)chooseTitle(displayID(),key==MEDIA);
}
static void invoke(Hit h,int x){
  int a=h.a;SDL_Rect b=h.r;
  if(player.thread)player.overlay=SDL_GetTicks()+3000;
  switch(h.mode){
   case FILTER:changeFilter(a);break;
   case KEYCAP:if(screen==RESULTS)screen=KEYS;focus=a;action(OK);break;
   case TOP:topAction(a);break;
   case FEATURE:feature=a;moveFeature(0);break;
   case HERO:zone=1;heroBtn=a;action(OK);break;
   case TITLE:if(screen==LIBRARY){pickTile(a,h.b);action(OK);}break;
   case CHEV:{
    int max=rows[a].n-5;
    offset[a]=clamp(offset[a]+(h.b<0?-4:4),max>0?max:0);
    pickTile(a,offset[a]+(h.b<0?0:4));break;
   }
   case EPISODE:ep=a;infoFocus=0;action(OK);break;
   case SEASON:infoFocus=1;action(a<0?LEFT:RIGHT);break;
   case RESULT:if(a<results.n){screen=RESULTS;scol=a;action(OK);}break;
   case CMD:action(a);break;
   case TOOL:if(!a){SET(pause,!GET(pause));player.bar=0;}else settings(a);break;
   case CHOICE:if(player.panel&&a<itemsIn(player.panel)){player.option=a;changeChoice(h.b);}break;
   case SEEK:seekTo((int)((int64_t)(x-b.x)*GET(duration)/b.w));break;
   case DISMISS:player.panel=player.bar=0;break;
  }
}
static void pointer(int x,int y,int click){
 if(net.thread||layout!=viewKey())return;
 if(!click&&!allowMotion(x,y,SDL_GetTicks()))return;
 if(click){buttonMode=0;setCursor(1);}
 if(player.thread){
  if(!movedPointer(x,y,click,SDL_GetTicks()))return;
 }else if(!click&&pointerActive&&pointKnown&&x==pointX&&y==pointY)return;
 setCursor(1);pointerActive=pointKnown=1;pointX=x;pointY=y;
 Hit h=targetAtPointer();
 if(!click){trackPoint(h);return;}
 releasePoint();
 if(h.mode)invoke(h,x);
 else if(player.thread){if(player.panel||player.bar)player.panel=player.bar=0;else videoKey(OK);}
 /* A click can edit the query without changing screens. Keep the key lit. */
 if(!net.thread&&layout==viewKey())trackPoint(h);
}
