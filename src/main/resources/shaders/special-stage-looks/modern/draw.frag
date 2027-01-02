// One layer of a drawing as distances to its line, 0.5 on it and more inside; see Drawings.java.
uniform sampler2D uPieces;  // 2048 in a row: from and to of every straight piece, and below it half the thickness at both ends
uniform vec4 uCorner;       // the cell's corner on the sheet, and what lies there, in units
uniform vec2 uPerUnit;      // texels in a unit, and how many units a distance reaches
uniform int uFirst, uCount;
uniform vec2 uSize;         // how wide and high the drawing becomes
uniform int uLines;         // 1 for lines with a thickness, 0 for the border of an area
out vec4 outColour;

void main()
{
    vec2 at = (gl_FragCoord.xy - uCorner.xy) / uPerUnit.x + uCorner.zw;
    float nearest = 1000.0;
    bool inside = false;
    for (int i = uFirst; i < uFirst + uCount; i++) {
        ivec2 place = ivec2(i % 2048, i / 2048 * 2);
        vec4 piece = texelFetch(uPieces, place, 0) * uSize.xyxy;
        vec2 along = piece.zw - piece.xy, off = at - piece.xy;
        float t = clamp(dot(off, along) / dot(along, along), 0.0, 1.0), far = length(off - along * t);
        if (uLines == 1) {
            vec2 thick = texelFetch(uPieces, place + ivec2(0, 1), 0).xy;
            far -= mix(thick.x, thick.y, t);
        } else if ((piece.y > at.y) != (piece.w > at.y) && off.x < along.x * off.y / along.y) {
            inside = !inside;
        }
        nearest = min(nearest, far);
    }
    outColour = vec4(clamp(0.5 + (inside ? nearest : -nearest) / (2.0 * uPerUnit.y), 0.0, 1.0));
}
