#version 150

in vec4 vertexColor;
in vec2 offset;
out vec4 fragColor;

void main() {
    float edge = max(0.0, 1.0 - dot(offset, offset));
    float veil = edge * edge;
    float spine = veil * veil * veil;
    vec3 light = mix(vertexColor.rgb, vec3(1.0), 0.24 * spine * spine * vertexColor.a);
    fragColor = vec4(light, vertexColor.a * (0.72 * veil + 0.28 * spine));
}
