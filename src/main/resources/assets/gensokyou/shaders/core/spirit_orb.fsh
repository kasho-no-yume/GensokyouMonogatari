#version 150

uniform float Time;
uniform float Fill;
in vec4 vertexColor;
in vec3 viewNormal;
in vec3 viewPos;
in vec3 flowPos;
out vec4 fragColor;

void main() {
    vec3 n = normalize(viewNormal);
    float facing = dot(n, normalize(-viewPos));
    float depth = clamp(abs(facing), 0.0, 1.0);

    // A transparent emerald body with folded, wind-swept bands of mint light.
    vec3 p = normalize(flowPos);
    vec3 curl = sin(3.6 * p.zxy + vec3(Time, -2.0 * Time, Time) + 1.25 * sin(p.yzx * 4.2));
    vec3 q = p + .23 * curl;
    float tide = 8.0 * q.y + 2.2 * q.x + 1.45 * sin(3.0 * q.z - Time) + 2.0 * Time;
    float fold = sin(tide + .42 * sin(7.0 * q.x + 5.0 * q.z + Time));
    float mist = smoothstep(-.82, .98, fold) * (.68 + .32 * curl.x);
    float silk = exp(-22.0 * abs(fold - .48)) * smoothstep(-.6, .6, curl.z);
    float rim = pow(1.0 - depth, 2.2);
    float light = .5 + .5 * dot(n, normalize(vec3(-.48, .78, .4)));
    vec3 color = mix(vec3(.008, .19, .15), vec3(.04, .79, .32), .62 * light + .38 * mist);
    color += vec3(.34, .45, .23) * mist + vec3(.48, .74, .51) * (silk + rim);
    color += vec3(.22, .86, .34) * pow(depth, 5.0) * .46;

    // Inside the field, keep the altar and its focus clearly visible.
    float coverage = Fill + .39 + .46 * mist + .26 * rim + .45 * silk;
    coverage *= smoothstep(.0, .16, depth) * (facing < 0.0 ? .14 : 1.0);
    fragColor = vec4(color * vertexColor.rgb, coverage * vertexColor.a);
}
