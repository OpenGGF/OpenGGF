
uniform sampler2D SlotFaceTexture;
uniform bool PortraitAtlas;
uniform sampler2D Palette;
in vec2 windowUV;

uniform int SlotFace0;
uniform int SlotFace1;
uniform int SlotFace2;
uniform int SlotNextFace0;
uniform int SlotNextFace1;
uniform int SlotNextFace2;
uniform float SlotOffset0;
uniform float SlotOffset1;
uniform float SlotOffset2;

uniform float PaletteLine;

const float SLOT_WIDTH = 32.0;
const float SLOT_HEIGHT = 32.0;
const float FACE_WIDTH = 32.0;
const float FACE_HEIGHT = 32.0;
const float TEXTURE_HEIGHT = 256.0;

out vec4 FragColor;

void main() {
    float localX = windowUV.x * (3.0 * SLOT_WIDTH);
    float localY = windowUV.y * SLOT_HEIGHT;
    int slotIndex = int(floor(localX / SLOT_WIDTH));
    if (slotIndex > 2) {
        slotIndex = 2;
    }

    int slotFace;
    int slotNextFace;
    float slotOffset;
    if (slotIndex == 0) {
        slotFace = SlotFace0;
        slotNextFace = SlotNextFace0;
        slotOffset = SlotOffset0;
    } else if (slotIndex == 1) {
        slotFace = SlotFace1;
        slotNextFace = SlotNextFace1;
        slotOffset = SlotOffset1;
    } else {
        slotFace = SlotFace2;
        slotNextFace = SlotNextFace2;
        slotOffset = SlotOffset2;
    }

    float slotLocalX = localX - float(slotIndex) * SLOT_WIDTH;
    float slotLocalY = localY;

    float u = slotLocalX / FACE_WIDTH;
    float scrolledY = slotLocalY + slotOffset * SLOT_HEIGHT;
    float faceIndex = float(slotFace);
    if (scrolledY >= FACE_HEIGHT) {
        scrolledY -= FACE_HEIGHT;
        faceIndex = float(slotNextFace);
    }

    float textureV = (faceIndex * FACE_HEIGHT + scrolledY) / TEXTURE_HEIGHT;
    vec4 sampleColor = texture(SlotFaceTexture, vec2(u, textureV));
    if (PortraitAtlas && sampleColor.a > 0.5) {
        float nativeRow = (PaletteLine + 0.5) / float(textureSize(Palette, 0).y);
        vec3 white = texture(Palette, vec2((1.0 + 0.5) / 16.0, nativeRow)).rgb;
        FragColor = vec4(sampleColor.rgb * white, 1.0);
        return;
    }
    float colorIndex = sampleColor.r * 255.0;
    if (colorIndex < 0.5) {
        discard;
    }

    float paletteX = (colorIndex + 0.5) / 16.0;
    // The supplied texture owns its physical row capacity, independently of the registry.
    float paletteY = (PaletteLine + 0.5) / float(textureSize(Palette, 0).y);
    FragColor = texture(Palette, vec2(paletteX, paletteY));
}
