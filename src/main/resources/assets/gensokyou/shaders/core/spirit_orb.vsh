#version 150

#moj_import <fog.glsl>

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float FogStart;
uniform float FogEnd;
uniform int FogShape;
uniform float Time;
in vec3 Position;
in vec4 Color;
in vec3 Normal;
out vec4 vertexColor;
out vec3 viewNormal;
out vec3 viewPos;
out vec3 flowPos;

void main() {
    vec4 mv = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * mv;
    viewPos = mv.xyz;
    viewNormal = mat3(ModelViewMat) * Normal;
    vertexColor = Color;
    vertexColor.a *= 1.0 - smoothstep(FogStart, FogEnd, fog_distance(Position, FogShape));
    // Rotate the pattern, not the lighting. The surface coordinates have no UV seam or poles.
    float c = cos(Time), s = sin(Time);
    flowPos = Normal;
    flowPos.xz = mat2(c, s, -s, c) * Normal.xz;
}
