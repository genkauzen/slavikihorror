#version 150
in vec4 Place;   // направление и сила
in vec4 Tint;    // цвет и своё число
uniform mat4 uMatrix;
uniform vec3 uShift;   // куда ушёл глаз: близкие звёзды сдвигаются сильнее дальних
uniform float uTime, uBright, uScale;
out vec3 color;
out float power;
void main() {
    float close = Tint.w * Tint.w;      // своя глубина у каждой
    vec3 at = normalize(Place.xyz - uShift * (.15 + 1.85 * close));
    // небо чуть дышит, как дно сквозь спокойную воду
    at += .0016 * (.3 + close) * sin(at.yzx * 9.0 + uTime * vec3(.31, .27, .36));
    gl_Position = uMatrix * vec4(at * 100.0, 1.0);
    power = Place.w;
    // мерцают сильнее яркие, каждая в своём ритме
    float beat = sin(uTime * (1.1 + Tint.w * 2.7) + Tint.w * 90.0) * sin(uTime * (.63 + Tint.w) + Tint.w * 37.0);
    color = Tint.rgb * (.13 + 1.35 * power + .13 * close) * (1.0 + (.12 + .35 * power) * beat) * uBright;
    gl_PointSize = (1.15 + .35 * close + 5.2 * smoothstep(.16, 1.0, power)) * uScale;
}
