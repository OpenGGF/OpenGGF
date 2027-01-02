#include "halfpipe/pipe.glsl"
layout(location = 0) in vec4 aPlace;  // s, or pipe radii past a hoop's middle; degrees around the pipe; how far up the frame's edge; how far round the lip
layout(location = 1) in vec2 aHoop;   // its s, and how many pipe radii there are to a picture
uniform int uHoops;                   // 1 while the hoops are drawn, 0 for the pipe

void main()
{
    surface(uHoops == 1 ? aHoop.x + aPlace.x / aHoop.y : aPlace.x, aPlace.y, aPlace.z, uHoops == 1 ? 0.0 : aPlace.w);
}
