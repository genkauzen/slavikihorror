#version 150
in vec3 color;
in float power;
out vec4 result;
void main() {
    float d = length(gl_PointCoord * 2.0 - 1.0);
    // точка, а у ярких ещё и слабый ореол вокруг
    float size = smoothstep(.12, 1.0, power);
    float core = 1.0 - smoothstep(mix(.55, .10, size), mix(1.0, .30, size), d);
    float halo = pow(max(0.0, 1.0 - d), 3.0) * .28 * size;
    result = vec4(color * (core + halo), 0.0);
}
