#include "horizon.h"
static void backdropAt(const char*pattern,const char*id,int height){
 SDL_Texture*t=NULL;requested=NULL;
 for(int i=0;i<featureN;i++)if(eq(id,featured[i].id)&&slideAllowed(slides[i])){t=imageFor(slides[i],id);break;}
 if(!t&&(!requested||!requested->busy||!requested->url[0]||!slideAllowed(requested->url)))t=imageFor(pattern,id);
 Uint32 age=t&&requested?SDL_GetTicks()-requested->created:0;
 int y=height>470?0:-5;
 if(!t||age<210){
  SDL_Texture*cover=landscape(*id?posterStyle(id)%COUNT(skies):0);
  if(cover){SDL_SetTextureAlphaMod(cover,170);picture(cover,275,y,1005,565);SDL_SetTextureAlphaMod(cover,255);}
 }
 if(t){
  int a=age>=210?255:255-(int)((210-age)*(210-age)*255/44100);
  SDL_SetTextureAlphaMod(t,a);picture(t,275,y,1005,565);SDL_SetTextureAlphaMod(t,255);
 }
 box(275,0,152,height,BG);
 shade(426,0,480,height+12,0,255);
 shade(426,0,382,height+12,0,163);
 shade(0,0,1280,143,1,218);
 shade(0,height-185,1280,186,2,255);
 box(0,height,1280,720-height,BG);
}
static void navigation(void){
 brand(53,31);
 const char*names[]={"Home","Movies","Series","Search"};int x=344;
 for(int i=0;i<4;i++){
  int w=i==3?154:115,on=zone==0&&nav==i;
  int hot=region(x,19,w,51,TOP,i,0);
  on=focused(hot,on);if(on)rounded(x+3,19,w-6,51,25,WHITE);
  unsigned c=on?INK:section==i||hot?WHITE:DIM;
  if(i==3)magnify(x+26,42,c);
  center(x+(i==3?25:0),19,w-(i==3?25:0),50,-20,c,names[i]);
  if(!on&&section==i)rounded(x+w/2-13,69,26,4,2,HOT);
  x+=w+4;
 }
 static Uint32 last;static char now[40];Uint32 ms=SDL_GetTicks();
 if(!last||ms-last>10000){
  time_t t=time(NULL);struct tm*tm=localtime(&t);
  if(tm)strftime(now,sizeof now,"%I:%M %p",tm);last=ms;
 }
 if(!stats)text(1122,31,-20,135,WHITE,*now=='0'?now+1:now);
}
static void eyebrow(int x,int y,const char*s){
 rounded(x,y+4,5,17,2,HOT);text(x+15,y,-16,580,WHITE,s);
}
static void playButton(int x,int y,int details,int selectedBtn,int mode){
 int w=details?156:140;
 int hot=region(x,y,w,52,mode,details,0);
 selectedBtn=focused(hot,selectedBtn);
 unsigned fill=selectedBtn?WHITE:details?FAINT:HOT;
 unsigned fg=fill==WHITE?INK:WHITE;
 if(selectedBtn)rounded(x-4,y-4,w+8,60,30,HOT);
 rounded(x,y,w,52,26,fill);
 if(details){
  dot(x+32,y+26,11,fg);dot(x+32,y+26,9,fill);center(x+19,y+13,26,26,-15,fg,"i");
 }else triangle(x+33,y+26,fg);
 text(x+56,y+11,-21,w-60,fg,details?"Details":"Play");
}
static void tileArt(Row*r,int index,int x,int y,int w,int h,int on){
 const Item*i=r->items+index;
 if(on){rounded(x-5,y-5,w+10,h+10,12,WHITE);rounded(x-2,y-2,w+4,h+4,9,BG);}
 SDL_Texture*t=imageFor(r->pattern,i->id);
 Uint32 age=t&&requested?SDL_GetTicks()-requested->created:0;
 if(!t||age<175){
  unsigned seed=posterStyle(i->id);seed=seed-seed%6+(index+posterStyle(r->name)%6)%6;
  const char*label=screen==LIBRARY&&r==&rows[focusRow()]&&eq(peek.id,i->id)?peek.name:i->name;
  waitingArt(x,y,w,h,seed,screen==LIBRARY?label:NULL,on,requested&&!requested->busy&&!t);
 }
 if(t){
  int alpha=age>=175?255:255-(int)((175-age)*(175-age)*255/30625);
  SDL_SetTextureAlphaMod(t,alpha);picture(t,x,y,w,h);SDL_SetTextureAlphaMod(t,255);
 }
 SDL_Rect corners[24];
 for(int k=0;k<6;k++){
  static const int pads[6]={4,3,2,1,1,1};
  int pad=pads[k];
  corners[4*k]=(SDL_Rect){x,y+k,pad,1};corners[4*k+1]=(SDL_Rect){x+w-pad,y+k,pad,1};
  corners[4*k+2]=(SDL_Rect){x,y+h-1-k,pad,1};corners[4*k+3]=(SDL_Rect){x+w-pad,y+h-1-k,pad,1};
 }
 color(BG);SDL_RenderFillRects(render,corners,24);
}
static void shelf(int r,int y){
 Row*l=&rows[r];int active=zone==2&&focusRow()==r&&(!pointerActive||pointedTile());
 text(54,y,-24,960,WHITE,l->name);
 if(active){
  char index[48];snprintf(index,sizeof index,"%d  /  %d",focusCol()+1,l->n);text(1134,y+3,18,110,DIM,index);
 }
 scroll[r]=smooth(scroll[r],(float)offset[r]);
 for(int j=(int)scroll[r];j<l->n&&j<=(int)ceilf(scroll[r])+4;j++){
  int x=54+(int)((j-scroll[r])*237);
  if(x<-160||x>1260)continue;
  int hot=region(x,y+45,222,125,TITLE,r,j);
  int on=focused(hot,active&&col==j);
  tileArt(l,j,x,y+45,222,125,on);
 }
 if(offset[r]>0){int h=region(0,y+45,51,125,CHEV,r,-1);arrow(26,y+107,-1,h?HOT:WHITE);}
 if(offset[r]+5<l->n){int h=region(1229,y+45,51,125,CHEV,r,5);arrow(1251,y+107,1,h?HOT:WHITE);}
}
static void prefetchCards(Row*r,int first,int count){
 for(int i=first;i<first+count&&i<r->n;i++){
  if(pic[0].thread||pic[1].thread||pic[2].thread)return;
  imageFor(r->pattern,r->items[i].id);
 }
}
static void homeScreen(void){
 int browse=zone==2;
 const char*id=displayID();
 Feature*f=!browse&&featureN?featured+feature:eq(peek.id,id)?&peek:NULL;
 shelfY=browse?smooth(shelfY,1.f):0;int firstY=422-(int)(129*shelfY);
 if(!browse||!changedAt||SDL_GetTicks()-changedAt>155)backdropAt(backdrop,id,firstY+20);
 else backdropAt(backdrop,peek.id,firstY+20);
 navigation();
 const char*name=f?f->name:"",*desc=f?f->desc:"";
 if(!*name)name=browse?rows[focusRow()].name:"Featured today";
 eyebrow(55,browse?94:106,browse?"NOW BROWSING":"IN THE SPOTLIGHT");
 int px=browse?-34:-49;
 if(measure(px,name)>1110)px=browse?-30:-38;
 int end=paragraph(52,browse?122:134,px,629,abs(px)+4,2,WHITE,name);
 if(f&&*f->metadata){text(55,end+7,-17,640,DIM,f->metadata);end+=32;}
 if(!browse){
  if(*desc)paragraph(55,end+9,19,579,25,end<=245?3:2,0xd3d6df,desc);
  playButton(55,343,0,zone==1&&!heroBtn,HERO);playButton(214,343,1,zone==1&&heroBtn,HERO);
  int x=1218-32*featureN;
  for(int i=0;i<featureN;i++){
   int hot=region(x,347,32,52,FEATURE,i,0);
   if(i==feature)rounded(x+2,370,27,7,3,HOT);else dot(x+16,374,4,hot?WHITE:0xa2a4b0);x+=32;
  }
 }else if(f&&*desc)paragraph(55,end+8,18,620,24,end<=201?2:1,DIM,desc);
 static float line;
 if(!browse||fabsf(line-row)>1.85f)line=browse?row:0;
 line=smooth(line,browse?row:0);
 int first=(int)line;
 SDL_Rect clip={0,firstY-10,1280,730-firstY};
 SDL_RenderSetClipRect(render,&clip);
 for(int r=first;r<total&&r<first+4;r++){
  int y=firstY+(int)(201*(r-line));if(y>=720)break;
  int count=nhit;shelf(r,y);
  for(int i=count;i<nhit;i++){
   SDL_Rect*b=&hit[i].r;
   if(b->y<clip.y){b->h-=clip.y-b->y;b->y=clip.y;}
  }
 }
 SDL_RenderSetClipRect(render,NULL);
 if(!net.thread&&(!changedAt||SDL_GetTicks()-changedAt>210)){
  int focusRow=browse?row:0;
  prefetchCards(&rows[focusRow],offset[focusRow]+5,3);
  if(focusRow+2<total)prefetchCards(&rows[focusRow+2],offset[focusRow+2],5);
 }
}
static void detailScreen(void){
 backdropAt(poster,selected,episodes.n?468:564);
 int hot=region(46,31,128,50,CMD,BACK,0);arrow(66,56,-1,hot?HOT:WHITE);text(86,41,-20,100,WHITE,"Back");
 eyebrow(55,117,selectedProvider?providerName[selectedProvider]:episodes.n?"SERIES":"MOVIE");
 int yy=paragraph(53,146,-43,672,48,2,WHITE,*title?title:"Details");
 char meta[200];snprintf(meta,sizeof meta,"%s    %s    %s    %s",year,runtime,rating,qualityTag);
 text(55,yy+12,-18,640,WHITE,meta);
 paragraph(55,yy+53,20,626,28,episodes.n?4:6,DIM,description);
 if(!episodes.n){playButton(56,509,0,1,EPISODE);return;}
 if(seasonN){
  int l=region(54,435,143,53,SEASON,-1,0),r=region(197,435,143,53,SEASON,1,0);
  int on=focused(l||r,infoFocus);
  rounded(54,435,286,53,26,on?WHITE:TILE);
  unsigned c=on?INK:WHITE;
  arrow(80,461,-1,l?HOT:c);arrow(312,461,1,r?HOT:c);
  center(93,435,207,53,-19,c,seasonNames[season]);
 }else text(55,442,-24,410,WHITE,"Episodes");
 int shown=pointing()&&pointed.mode==EPISODE?pointed.a:ep;
 snprintf(meta,sizeof meta,"%d of %d episodes",shown+1,episodes.n);text(987,450,18,240,DIM,meta);
 int base=clamp(ep-1,episodes.n>4?episodes.n-4:0);
 for(int n=base;n<episodes.n&&n<base+4;n++){
  int x=54+(n-base)*297;int hotEpisode=region(x,512,281,119,EPISODE,n,0);
  int on=focused(hotEpisode,!infoFocus&&ep==n);
  rounded(x,512,281,119,13,on?WHITE:TILE);
  snprintf(meta,sizeof meta,"EPISODE  %02d",n+1);
  text(x+19,529,-16,236,on?0xc31b38:DIM,meta);
  if(on)triangle(x+237,541,HOT);
  paragraph(x+19,562,-20,246,25,2,on?INK:WHITE,*episodes.items[n].name?episodes.items[n].name:"Play");
 }
 text(55,658,17,1140,DIM,seasonN?"Up   Seasons       Left / Right   Browse       OK   Play episode       Back   Return":"Left / Right   Browse       OK   Play episode       Back   Return");
}
static void keypad(int auth){
 int ox=auth?734:53,oy=auth?169:245,w=auth?162:64,h=auth?99:67;
 for(int i=0;i<(auth?12:40);i++){
  char a[3]={0};const char*label=a;
  if(auth){if(i<9)a[0]='1'+i;else label=i==9?"Delete":i==10?"0":"Sign in";}
  else if(i<36)a[0]=chars[i];else label=i==36?"Space":i==37?"Del":i==38?"Clear":"Find";
  int d=auth?3:8,x=ox+i%d*w,y=oy+i/d*h;
  int ww=w-9;
  if(!auth&&i>=36){x+=i==37?10:i>=38?3:0;ww+=i==36?10:i==37?-7:i==39?-3:0;}
  /* Split each nine-pixel gutter between its two adjacent keys. */
  int hot=region(x-4,y-4,ww+9,h,KEYCAP,i,0);
  int on=focused(hot,screen!=RESULTS&&focus==i);
  rounded(x,y,ww,h-9,12,on?WHITE:i==(auth?11:39)?HOT:TILE);
  center(x,y,ww,h-9,auth?-25:i>=36?-15:-21,on?INK:WHITE,label);
 }
}
static void loginScreen(void){
 brand(54,40);eyebrow(56,163,"TV SIGN-IN");
 text(53,198,-43,650,WHITE,"Enter your TV code");
 if(loginArt){
  int w=0,h=0;SDL_QueryTexture(loginArt,NULL,NULL,&w,&h);
  if(w&&h){float scale=fminf(611.f/w,158.f/h);picture(loginArt,55,282+(158-h*scale)/2,w*scale,h*scale);}
 }else paragraph(55,303,21,611,30,4,DIM,*loginHelp?loginHelp:guide.thread?"Loading instructions...":"Use the current TV code from NetMirror.");
 for(int n=0;n<6;n++){
  int x=55+102*n;rounded(x,474,87,68,11,TILE);
  if(n<(int)strlen(pin))dot(x+43,508,8,WHITE);
  if(n==(int)strlen(pin))rounded(x+8,538,71,4,2,HOT);
 }
 paragraph(55,564,17,610,25,2,DIM,"Enter the code shown by NetMirror. Only use a TV code for tv.imgcdn.kim.");
 keypad(1);text(56,656,17,1150,DIM,"Green   Video test          Yellow   Refresh instructions          Back   Exit");
}
static void searchScreen(void){
 brand(54,34);int hot=region(1068,21,176,55,CMD,BACK,0);arrow(1091,49,-1,hot?HOT:WHITE);text(1112,34,-20,136,WHITE,"Back");
 int fx=282;
 for(int p=-1;p<NP;p++){
  if(p>=0&&!enabled[p])continue;
  const char*label=p<0?"All":providerName[p];int w=measure(-16,label)+32;
  int lit=region(fx,27,w,40,FILTER,p,0);
  rounded(fx,27,w,40,20,filter==p?WHITE:lit?FAINT:TILE);
  center(fx,27,w,40,-16,filter==p?INK:WHITE,label);fx+=w+8;
 }
 text(52,111,-31,450,WHITE,"Search");rounded(53,169,503,58,12,TILE);magnify(80,196,DIM);
 text(111,182,-22,428,*query?WHITE:DIM,*query?query:"Movies and series");
 keypad(0);
 text(54,609,17,522,DIM,"Select Find or move right to browse results.");
 dot(61,656,5,0xfac445);text(77,643,17,484,DIM,"Yellow   Switch platform");
 if(searchFailure&&results.n)text(606,661,16,607,DIM,"Some services did not respond.");
 text(607,114,-25,603,WHITE,results.n?"Top matches":searching()||lookupDue?"Searching...":"Find something to watch");
 if(!results.n){
  paragraph(607,180,20,590,31,4,DIM,*message?message:searching()||lookupDue?"Checking the catalogue...":"Start typing a title. Results will appear here.");
  return;
 }
 int shown=pointing()&&pointed.mode==RESULT?pointed.a:scol;
 char count[42];snprintf(count,sizeof count,"%d / %d",shown+1,results.n);
 text(1111,120,17,123,DIM,count);
 for(int i=searchTop*3;i<results.n&&i<searchTop*3+9;i++){
  int x=608+i%3*210,y=174+(i/3-searchTop)*164;
  int on=focused(region(x,y,194,145,RESULT,i,0),screen==RESULTS&&i==scol);
  Match match=results.hit[i];int source=match.source;
  tileArt(&feeds[source],match.index,x,y,194,109,on);
  const unsigned colors[]={0xb20b24,0x045384,0x3530a8,0x0b615d,0x833574};
  int w=measure(-14,providerName[source])+18;
  rounded(x+6,y+77,w,26,6,colors[source]);center(x+6,y+77,w,26,-14,WHITE,providerName[source]);
  text(x,y+119,-16,196,on?WHITE:DIM,resultItem(i)->name);
 }
 for(int i=searchTop*3+9;i<results.n&&i<searchTop*3+12;i++){
  Match m=results.hit[i];prefetchCards(&feeds[m.source],m.index,1);
 }
}

static const char *menuNames[]={"","Audio","Subtitles","Quality"};
static const char*optionLabel(int p,int i){
 if(p==1){const char*n=player.names[i];while(isdigit((unsigned char)*n))n++;if(*n=='.')n++;while(*n==' ')n++;return *n?n:"Original";}
 if(p==3)return *player.qualities[i]?player.qualities[i]:"Source";
 if(!i)return "Off";
 if(i<=GET(nsubs))return *player.subName[i-1]?player.subName[i-1]:"Subtitles";
 static char tmp[64];const char*sizes[]={"Small","Medium","Large"};
 if(i==GET(nsubs)+1)snprintf(tmp,sizeof tmp,"Size     %s",sizes[player.captionSize]);
 else snprintf(tmp,sizeof tmp,"Delay    %+.2f s",player.captionOffset/1000.);
 return tmp;
}
static int currentOption(int p){return p==1?GET(language):p==2?GET(caption):GET(quality);}
static void optionPanel(void){
 int panel=player.panel,n=itemsIn(panel);
 rounded(728,58,496,604,21,0x141821);
 region(728,58,496,604,DISMISS,0,0);
 for(int j=1;j<=3;j++){
  int x=752+(j-1)*151;int hot=region(x,82,148,55,TOOL,j,0);
  if(hot||panel==j)rounded(x,82,148,55,27,panel==j?WHITE:FAINT);
  center(x,82,148,55,-19,panel==j?INK:WHITE,menuNames[j]);
 }
 int first=clamp(player.option-4,n>7?n-7:0);
 if(!n)text(761,201,20,420,DIM,"No additional tracks available");
 if(n>7){
  int y=162+(int)(first*400/n);
  rounded(1205,162,4,400,2,FAINT);rounded(1205,y,4,2800/n,2,WHITE);
 }
 for(int j=first;j<n&&j<first+7;j++){
  int y=162+(j-first)*58,adjust=panel==2&&j>GET(nsubs);
  int hot=region(752,y,448,52,CHOICE,j,1);
  if(adjust)hot|=region(752,y,135,52,CHOICE,j,-1);
  if(focused(hot,player.option==j))rounded(752,y,448,52,10,FAINT);
  if(adjust){arrow(776,y+26,-1,DIM);arrow(1173,y+26,1,DIM);}
  else if(j==currentOption(panel))dot(777,y+26,6,HOT);
  text(803,y+11,-20,353,WHITE,optionLabel(panel,j));
 }
 box(756,580,441,1,FAINT);
 text(761,601,17,426,DIM,panel==2?"Left / Right   Adjust or switch tabs":panel==3&&player.option==GET(quality)&&n?"OK   Refresh picture        Back   Close":"OK   Select        Back   Close");
}
static const char*visibleCue(void){
 if(!GET(caption)||GET(moving)||GET(phase)!=3)return "";
 if(cc.lang!=GET(caption)||cc.thread)return "Loading subtitles...";
 return cc.n?activeCue(&cc,GET(clockMs)-player.captionOffset):"Subtitles unavailable";
}
static void drawVideo(const char*caption){
 int phase=GET(phase),paused=GET(pause),pending=GET(seek);
 SDL_SetRenderDrawBlendMode(render,SDL_BLENDMODE_NONE);SDL_SetRenderDrawColor(render,0,0,0,GET(hadFrame)?0:255);SDL_RenderClear(render);
 int visible=controlsUp(SDL_GetTicks());
 char line[220];
 if(visible&&!player.panel){
  shade(0,0,1280,160,1,214);shade(0,412,1280,308,2,255);
  int at=pending?pending-1:GET(position),end=GET(duration);
  const char*state=GET(stop)?"Closing":(pending||GET(moving))?"Seeking":phase==0?"Opening stream":phase==1?"Buffering":phase==2?"Starting decoder":paused?"Paused":"Playing";
  int hot=region(30,24,65,63,CMD,BACK,0);arrow(63,56,-1,hot?HOT:WHITE);
  text(98,35,-26,875,WHITE,player.test?"Video test":player.nowPlaying);
  dot(1034,55,5,HOT);text(1052,40,-19,203,WHITE,state);
  if(phase<3&&!GET(hadFrame)){int n=SDL_GetTicks()/10%196;rounded(533,359,214,5,2,TILE);rounded(533+n,359,18,5,2,HOT);}
  snprintf(line,sizeof line,"%d:%02d:%02d    /    %d:%02d:%02d",at/3600,at/60%60,at%60,end/3600,end/60%60,end%60);
  int pg=end?clamp(at*1170/end,1170):0;
  hot=region(55,511,1170,40,SEEK,0,0);
  int hover=hot&&end>0&&!cursorOff;
  text(hover&&player.pointerX<370?955:55,478,-20,270,WHITE,line);
  if(!hover)text(886,482,17,340,DIM,"Left / Right   10 sec        Down   Controls");
  int thick=hover?10:6;
  rounded(55,531-thick/2,1170,thick,thick/2,0x737785);
  rounded(55,531-thick/2,pg,thick,thick/2,HOT);dot(55+pg,531,hover?10:8,WHITE);
  if(hover){
   int px=clamp(player.pointerX-55,1169);
   int target=(int)((int64_t)px*end/1170);
   int bx=clamp(px-6,1138);
   if(bx<20)bx=20;
   snprintf(line,sizeof line,"%d:%02d:%02d",target/3600,target/60%60,target%60);
   rounded(bx,460,122,44,13,WHITE);center(bx,460,122,44,-19,INK,line);
   box(54+px,511,3,30,WHITE);
  }
  for(int j=0;j<4;j++){
   int x=j?151+364*(j-1):55,w=j?345:72;
   int on=focused(region(x,571,w,70,TOOL,j,0),player.bar==j+1);
   unsigned fg=on?INK:WHITE;
   rounded(x,571,w,70,j?15:32,on?WHITE:TILE);
   if(!j){if(paused)triangle(x+30,606,fg);else{box(x+26,595,7,22,fg);box(x+39,595,7,22,fg);}continue;}
   dot(x+23,593,5,j==1?0x38c989:j==2?0xfac445:HOT);
   text(x+40,581,16,w-46,on?INK:DIM,menuNames[j]);
   text(x+39,603,-20,w-62,fg,itemsIn(j)?optionLabel(j,currentOption(j)):"Source");
   arrow(x+w-26,605,1,fg);
  }
  text(56,663,17,1140,DIM,hover?"Click to jump to this time        Back   Stop":"OK   Pause / play        0 - 9   Jump to position        Back   Stop");
 }
 if(!visible&&phase==1){
  rounded(1010,38,214,56,28,INK);
  int step=SDL_GetTicks()/210%3;
  for(int i=0;i<3;i++)dot(1038+i*13,66,4,i==step?HOT:DIM);
  text(1082,52,-20,135,WHITE,"Buffering");
 }
 if(*caption){
  int size=player.captionSize*5+23;
  const char*s=caption;
  char lines[4][512];int w=player.panel?652:1112;
  int n=linesOf(s,-size,w,3,lines);
  for(int i=0;i<n;i++){
   int tw=measure(-size,lines[i]),x=((player.panel?723:1280)-tw)/2,y=(visible&&!player.panel?462:660)-(n-i)*(size+13);
   rounded(x-13,y-1,tw+26,size+13,6,0x030406);text(x,y,-size,w,WHITE,lines[i]);
  }
 }
 if(player.panel)optionPanel();
 int notice=SDL_AtomicSet(&player.trackError,0);
 if(notice){player.notice=notice;player.noticeUntil=SDL_GetTicks()+4000;}
 if(player.notice&&(Sint32)(player.noticeUntil-SDL_GetTicks())>0){
  rounded(60,116,500,56,16,INK);
  center(60,116,500,56,-18,WHITE,player.notice==1?"Audio unavailable. Kept the previous track.":"Quality unavailable. Kept the previous stream.");
 }
 if(stats){snprintf(line,sizeof line,"%d UI FPS     %d drops     Seek %d ms",fps,GET(drops),GET(seekTime));rounded(47,101,394,44,11,INK);text(63,110,-17,365,WHITE,line);}
 SDL_RenderPresent(render);
}
static int draw(void){
 beginRegions();
 if(opening&&screen!=START){SDL_DestroyTexture(opening);opening=NULL;}
 if(player.thread){
  videoIdle(SDL_GetTicks());
  const char*caption=visibleCue();
  int steady=!stats&&!GET(trackError)&&(!player.notice||(Sint32)(player.noticeUntil-SDL_GetTicks())<=0)
             &&GET(phase)==3&&!controlsUp(SDL_GetTicks());
  /* ACB owns the movie. Leave the transparent SDL surface alone between
     subtitle changes, but always clear the last caption at its end. */
  if(steady&&player.overlayCleared&&eq(caption,player.lastCue)){endRegions();return 0;}
  drawVideo(caption);endRegions();player.overlayCleared=steady;
  if(steady)CP(player.lastCue,caption);
  return 1;
 }
 color(BG);SDL_RenderClear(render);
 if(screen==LOGIN)loginScreen();
 else if(screen==LIBRARY)homeScreen();
 else if(screen==INFO)detailScreen();
 else if(screen==KEYS||screen==RESULTS)searchScreen();
 else if(screen==START)intro();
 else{
  brand(534,279);center(0,351,1280,46,-23,DIM,"Unable to load the catalogue");
  if(screen==FAIL){region(535,423,210,58,CMD,OK,0);rounded(535,423,210,58,29,WHITE);center(535,423,210,58,-21,INK,"Retry");}
 }
 if(stats){
  char t[64];snprintf(t,sizeof t,"%d UI FPS",fps);rounded(1088,25,140,41,20,TILE);center(1088,25,140,41,-17,WHITE,t);
 }
 if(net.thread&&screen!=START){
  int x=(SDL_GetTicks()/2)%1380-100;box(x,0,112,4,HOT);
 }
 if(*message&&screen!=KEYS){
  int w=clamp(measure(19,message)+64,1170);
  rounded((1280-w)/2,641,w,54,27,FAINT);center((1280-w)/2,641,w,54,19,WHITE,message);
 }
 endRegions();SDL_RenderPresent(render);return 1;
}
