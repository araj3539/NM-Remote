/* Offline generator for the optional high-resolution startup texture.
   cc skygen.c -lm -o skygen
   ./skygen | ffmpeg -f rawvideo -pixel_format rgb24 -video_size 1280x720 -i - -frames:v 1 package/dusk.jpg
   Set JPEG quality with -q:v 2 when using ffmpeg. */
#include <stdio.h>
#include <math.h>
#include <stdint.h>
#ifdef _WIN32
#include <io.h>
#include <fcntl.h>
#endif
static uint32_t hash(uint32_t i){
 i^=i>>16;i*=0x7feb352du;i^=i>>15;i*=0x846ca68bu;return i^(i>>16);
}
static double randn(int i){return ((int)(hash(i)&65535)-32768)/32768.0;}
static double limit(double n){return n<0?0:n>1?1:n;}
static double mix(double a,double b,double t){return a+(b-a)*limit(t);}
static double noise(double x,int s){
 int i=floor(x);x-=i;return mix(randn(i+s),randn(i+s+1),x*x*(3-2*x));
}
static double terrain(double x,int i){
 double z=0;
 for(double d=150;d>=1.1;d*=.47)z+=noise(x/d,29*i+91+(int)d)*pow(d,.76);
 return z;
}
static double ridge[5][1280],stars[720][1280];
int main(void){
#ifdef _WIN32
 _setmode(_fileno(stdout),_O_BINARY);
#endif
 for(int x=0;x<1280;x++){
  double dx=(x-802)/700.;
  for(int i=0;i<5;i++){
   double edge=pow(fabs(dx),1.45);
   ridge[i][x]=508+i*43-(185+41*i)*edge+terrain(x+135*i,17+i)*(1.08+.17*i);
  }
 }
 for(int j=0;j<640;j++){
  int a=hash(j+29)%1272+4,b=hash(j+6392)%420+4;
  double bright=110*pow((randn(j+21)+1)*.5,3)*(1-b/460.);
  double scale=.18+bright*.006;
  for(int y=-3;y<=3;y++)for(int x=-3;x<=3;x++)stars[y+b][x+a]=bright*exp(-(x*x+y*y)/scale);
 }
 const double sky[4][3]={{7,9,25},{36,30,68},{130,58,99},{247,114,82}};
 const double light[3]={255,204,148},mist[3]={248,115,105},near[3]={6,8,20};
 for(int y=0;y<720;y++)for(int x=0;x<1280;x++){
  double dx=x-981,dy=y-374,rad=sqrt(dx*dx+dy*dy);
  double t=limit(y/500.)*2.999,glow=.57*exp(-rad/200)+.11*exp(-rad/540);
  int level=(int)t;double clouds=terrain(x*.48+47*y,8)*.04;
  double edge=limit((y-270.)/200.)*limit((491-y)/65.);
  double ripple=noise(y*1.8,690)*14+noise(x/24.+y*14,309)*9;
  double shimmer=exp(-fabs(dx+ripple*3)/(28+.25*(y>530?y-530:0)))*(.15+.77*limit(ripple/16.))*(1-limit((y-528.)/144.));
  double vignette=1-.35*pow((x-693)/770.,2)-.08*pow((y-341)/400.,2);
  double grain=randn(y*1280+x)*1.65;
  for(int c=0;c<3;c++){
   double v=mix(sky[level][c],sky[level+1][c],t-level);
   v=mix(v,light[c],glow)+stars[y][x]+edge*clouds;
   v=mix(v,mix(light[c],mist[c],.29+dy/286.),(85-rad)*1.4+.5);
   for(int i=0;i<5;i++){
    if(i==3&&y>=530){
     v=mix(near[c],mist[c],.32-.002*(y-530)+ripple*.0019);
     v=mix(v,light[c],shimmer);
    }
    double h=ridge[i][x];if(i==4&&y<530)h+=noise(x*.9,91)*6;
    if(i<3&&y>529)continue;
    double m=mix(near[c],mist[c],(.48-.11*i)*(.65+glow)+.08*limit((y-h)/69));
    if(c==2)m+=20-4*i;
    v=mix(v,m,y-h+.5);
   }
   v=mix(v,near[c],.8*limit((y-566)/160.));
   putchar((int)(255*limit((v*vignette+grain)/255.)));
  }
 }
 return 0;
}
