#version 150
uniform sampler2D Sampler0;
uniform mat4 InverseView;
uniform mat4 View;
uniform vec4 Cut;
in vec2 uv;
out vec4 fragColor;

void main() {
    if (Cut.w == 0.0) {
        fragColor = texture(Sampler0, uv);
        gl_FragDepth = 1.0;
        return;
    }
    // Intersect the full-height plane analytically: a geometry quad would disappear when
    // the eye gets closer than the camera near clip, or above the building limit.
    vec3 ray = (InverseView * vec4(uv * 2.0 - 1.0, 1.0, 1.0)).xyz;
    vec2 axes = abs(Cut.w) == 1.0 ? ray.xz : ray.zx;
    if (axes.x * Cut.w <= 0.0) discard;
    float t = Cut.x / axes.x;
    float along = t * axes.y;
    if (t < 0.0 || along < Cut.y || along >= Cut.z) discard;
    vec4 clip = View * vec4(ray * t, 1.0);
    gl_FragDepth = clamp(0.5 * (1.0 + clip.z / max(clip.w, 0.000001)) - 0.0000002, 0.0, 1.0);
    fragColor = vec4(0.0);
}
