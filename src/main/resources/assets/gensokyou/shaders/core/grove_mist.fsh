#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 InverseView;
uniform vec3 Eye;
uniform float Range;
uniform vec3 Visibility;
uniform vec4 Court;
uniform vec4 FogColor;
in vec2 uv;
out vec4 fragColor;

float density(vec3 p) {
    vec2 coord = p.xz / 8960.0 + 0.5;
    if (any(lessThan(coord, vec2(0))) || any(greaterThan(coord, vec2(1)))) return 0.0;
    vec2 field = textureLod(Sampler1, coord, 0.0).rg;
    if (field.r < 0.001) return 0.0;
    float h = p.y - 255.0 * field.g / field.r;
    float visibility = mix(Visibility.x, Visibility.y, smoothstep(2.0, 19.0, h));
    visibility = mix(visibility, Visibility.z, smoothstep(19.0, 28.0, h));
    vec2 outside = max(max(Court.xy - p.xz, p.xz - Court.zw), vec2(0.0));
    float woods = smoothstep(0.0, 16.0, length(outside));
    // Keep nearby eaves and courtyards legible on the upper roofs. The natural side of
    // the buffer still reaches full density in 16 blocks, even from inside the estate.
    float roof = smoothstep(22.0, 44.0, h);
    return field.r * mix(0.04, 1.0, max(woods, roof)) / visibility;
}

// Both directions store the same translation at the east/south cell of a physical cut.
ivec2 offsetAt(ivec2 cell, int axis) {
    ivec2 p = cell + ivec2(280);
    if (any(lessThan(p, ivec2(0))) || any(greaterThanEqual(p, ivec2(560)))) return ivec2(0);
    ivec4 code = ivec4(texelFetch(Sampler2, ivec2(p.x * 2 + axis, p.y), 0) * 255.0 + 0.5);
    if (all(equal(code, ivec4(0)))) return ivec2(0);
    return code.xz + 256 * code.yw - p;
}

void main() {
    float depth = texture(Sampler0, uv).r;
    vec4 world = InverseView * (vec4(uv, depth, 1.0) * 2.0 - 1.0);
    vec3 ray = world.xyz / world.w;
    float span = min(length(ray), Range);
    vec3 dir = normalize(ray);
    float amount = 0.0;
    float stride = clamp(span / 96.0, 1.0, 8.0);
    ivec2 last = ivec2(floor(Eye.xz / 16.0));
    ivec2 shift = ivec2(0);
    for (int i = 0; i < 96; ++i) {
        float t = float(i) * stride;
        if (t >= span || amount >= 1.0) break;
        float stepLength = min(stride, span - t);
        vec3 pos = Eye + dir * (t + 0.5 * stepLength);
        ivec2 cell = ivec2(floor(pos.xz / 16.0));
        if (any(notEqual(cell, last))) {
            ivec2 cut = max(cell, last);
            if (cell.x != last.x && cell.y != last.y) {
                vec2 hit = (vec2(cut) * 16.0 - Eye.xz) / dir.xz;
                if (hit.x <= hit.y) {
                    shift += offsetAt(ivec2(cut.x, last.y) + shift, 0);
                    shift += offsetAt(ivec2(cell.x, cut.y) + shift, 1);
                } else {
                    shift += offsetAt(ivec2(last.x, cut.y) + shift, 1);
                    shift += offsetAt(ivec2(cut.x, cell.y) + shift, 0);
                }
            } else shift += offsetAt(cut + shift, cell.x != last.x ? 0 : 1);
            last = cell;
        }
        pos.xz += vec2(shift) * 16.0;
        amount += stepLength * density(pos);
    }
    vec3 mist = mix(FogColor.rgb, vec3(0.65, 0.76, 0.71), 0.46);
    fragColor = vec4(mist, smoothstep(0.045, 1.0, amount));
}
