#version 150

uniform float Time;
uniform float Density;
in vec4 vertexColor;
in vec3 viewNormal;
in vec3 viewPos;
in vec3 flowPos;
out vec4 fragColor;

void main() {
    if (vertexColor.a < .001) discard;
    vec3 n = normalize(viewNormal);
    vec3 v = normalize(-viewPos);
    float depth = clamp(dot(n, v), 0.0, 1.0);
    vec3 p = normalize(flowPos);
    vec3 warp = sin(4.0 * p.yzx + vec3(Time, -Time, 2.0 * Time) + sin(p.zxy * 3.0));
    float vein = sin(8.0 * p.y + 2.5 * warp.x + 1.6 * warp.y + 3.0 * p.x + Time * 2.0);
    float jade = .5 + .5 * dot(n, normalize(vec3(-.52, .68, .45)));
    vec3 color = mix(vec3(.005, .105, .105), vec3(.025, .72, .29), jade * jade);
    color += vec3(.13, .44, .22) * (.24 + .12 * vein + .55 * exp(-13.0 * abs(vein))) * (warp.z * .45 + .55);

    // Light suspended inside the jade; a thin polished lip and an off-axis reflection.
    float heart = pow(depth, 9.0) * (.85 + .15 * sin(Time * 6.0));
    float edge = pow(1.0 - depth, 2.4);
    float reflection = max(0.0, dot(n, normalize(v + vec3(-.55, .68, .0))));
    color += vec3(.35, .79, .18) * heart + vec3(.58, .48, .52) * pow(depth, 85.0);
    color += vec3(.48, .96, .69) * edge + vec3(.72, 1.0, .92) * pow(reflection, 95.0);
    fragColor = vec4(color * vertexColor.rgb, mix(Density, 1.0, depth) * vertexColor.a);
}
