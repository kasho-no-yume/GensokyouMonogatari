#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 InverseView;
uniform vec3 Eye;
uniform float Range;
uniform vec4 Cut;
uniform vec4 FogColor;
in vec2 uv;
out vec4 fragColor;

float density(vec3 p) {
    vec2 coord = p.xz / 8960.0 + 0.5;
    if (any(lessThan(coord, vec2(0))) || any(greaterThan(coord, vec2(1)))) return 0.0;
    vec2 field = textureLod(Sampler1, coord, 0.0).rg;
    if (field.r < 0.001) return 0.0;
    float h = p.y - 255.0 * field.g / field.r;
    float visibility = 32.0 - 19.0 * smoothstep(2.0, 19.0, h) - 5.0 * smoothstep(19.0, 28.0, h);
    float woods = smoothstep(70.0, 100.0, length(p.xz - vec2(1650, 2300)));
    float roof = smoothstep(7.0, 24.0, h);
    return field.r * mix(0.04, 1.0, max(woods, roof)) / visibility;
}

void main() {
    float depth = texture(Sampler0, uv).r;
    vec4 world = InverseView * (vec4(uv, depth, 1.0) * 2.0 - 1.0);
    vec3 ray = world.xyz / world.w;
    float span = min(length(ray), Range);
    vec3 dir = normalize(ray);
    // IP translates the camera, so its depth already includes the approach to the cut. Sample
    // that prefix in the original forest and the remainder in the destination's coordinate system.
    float prefix = 0.0;
    if (Cut.w != 0.0) prefix = Cut.w > 0.0 ? (Cut.z - Eye.x) / dir.x : (Cut.z - Eye.z) / dir.z;
    float amount = 0.0;
    float stride = max(1.0, span / 96.0);
    for (int i = 0; i < 96; ++i) {
        float t = float(i) * stride;
        if (t >= span || amount >= 1.0) break;
        float stepLength = min(stride, span - t);
        float mid = t + 0.5 * stepLength;
        vec3 samplePos = Eye + dir * mid;
        if (mid < prefix) samplePos.xz -= Cut.xy;
        amount += stepLength * density(samplePos);
    }
    vec3 mist = mix(FogColor.rgb, vec3(0.65, 0.76, 0.71), 0.46);
    fragColor = vec4(mist, smoothstep(0.045, 1.0, amount));
}
