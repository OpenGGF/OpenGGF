// A replacement tile shader with two independent colour passes.
uniform int PriorityPass;
uniform int MaskOutput;
out vec4 FragColor;

void main() {
    if (MaskOutput != 0) {
        FragColor = vec4(1.0);
    } else if (PriorityPass == 0) {
        FragColor = vec4(1.0, 0.0, 0.0, 1.0);
    } else if (PriorityPass == 1) {
        if ((int(gl_FragCoord.x) & 1) == 0) discard;
        FragColor = vec4(0.0, 1.0, 0.0, 1.0);
    } else {
        FragColor = vec4(0.0, 0.0, 1.0, 1.0);
    }
}
