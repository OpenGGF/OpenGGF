layout(location = 0) in vec4 aPlace;   // its middle on the 224-high screen; what it is; how much of it is seen
layout(location = 1) in vec4 aBasis;   // half its width and half its height on that screen
layout(location = 2) in vec4 aCell;    // its cell on the sheet of drawings, 0 to 1
layout(location = 3) in vec4 aSize;    // the cell's corner and size in the drawing's own units
layout(location = 4) in vec4 aPaint;   // its colour, and the outline's thickness in units
layout(location = 5) in vec4 aShade;   // its second colour, and a number that is its own
uniform vec2 uScale;                   // from that screen to clip space
out vec2 vSheet;
out vec2 vUnit;
flat out ivec2 vKind;
flat out float vSeen;
flat out vec4 vPaint, vShade;
flat out vec2 vDown;                   // -1 where the drawing is turned over

void main()
{
    vec2 part = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)), side = part * 2.0 - 1.0;
    vec2 at = aPlace.xy + aBasis.xy * side.x + aBasis.zw * side.y;
    gl_Position = vec4(at.x * uScale.x - 1.0, 1.0 - at.y * uScale.y, 0.0, 1.0);
    vSheet = aCell.xy + aCell.zw * part;
    vUnit = aSize.xy + aSize.zw * part;
    vKind = ivec2(int(aPlace.z + 0.5));
    vSeen = aPlace.w;
    vPaint = aPaint;
    vShade = aShade;
    vDown = vec2(aBasis.x < 0.0 ? -1.0 : 1.0, aBasis.w < 0.0 ? -1.0 : 1.0);
}
