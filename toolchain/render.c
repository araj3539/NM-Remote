#include <SDL2/SDL.h>
#include <GLES2/gl2.h>
#include <stdio.h>
int main(int argc, char **argv) { (void)argc; (void)argv;
    if (SDL_Init(SDL_INIT_VIDEO | SDL_INIT_EVENTS)) { fprintf(stderr, "SDL: %s\n", SDL_GetError()); return 1; }
    SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK,SDL_GL_CONTEXT_PROFILE_ES);
    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION,2);
    SDL_Window *w = SDL_CreateWindow("Test", 0, 0, 1280,720,SDL_WINDOW_FULLSCREEN);
    if (!w) return 2;
    SDL_Renderer *r=SDL_CreateRenderer(w,-1,SDL_RENDERER_ACCELERATED|SDL_RENDERER_PRESENTVSYNC); if(!r)return 3;
    SDL_SetRenderDrawColor(r,23,36,112,255); SDL_RenderClear(r); SDL_RenderPresent(r);
    SDL_DestroyRenderer(r);SDL_DestroyWindow(w);SDL_Quit();return 0;
}
