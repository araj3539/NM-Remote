#include <curl/curl.h>
#include <SDL.h>
int main(int argc,char **argv){
 (void)argc;(void)argv;
 if (SDL_Init(SDL_INIT_TIMER)) return 1;
 CURL *c = curl_easy_init();
 if (c) curl_easy_cleanup(c);
 SDL_Quit();
 return 0;
}
