#version 150
in vec3 way;
uniform vec3 uShift;
uniform float uTime, uBright;
uniform vec3 uPole, uFrom, uTo;
uniform vec2 uMeteor;   // где летит 0..1 и сила
uniform vec4 uCraft;
uniform sampler3D uNoise;
out vec4 result;

// случайные числа лежат в готовой текстуре: купол закрывает весь экран, считать их на месте слишком дорого
float noise(vec3 x) {
    vec3 i = floor(x), f = fract(x);
    return textureLod(uNoise, (i + f * f * (3.0 - 2.0 * f) + .5) / 32.0, 0.0).r;
}
float fbm(vec3 p) {
    float sum = 0.0, part = .5;
    for (int i = 0; i < 5; i++) {
        sum += noise(p) * part;
        p = p * 2.03 + 11.7;
        part *= .5;
    }
    return sum;
}
void main() {
    vec3 look = normalize(way);
    look += .0022 * sin(look.yzx * 7.0 + uTime * vec3(.23, .19, .27));
    vec3 d = normalize(look - uShift * .15);            // дно: самое дальнее
    vec3 mid = normalize(look - uShift * .9), near = normalize(look - uShift * 2.4);
    // Млечный Путь: неровная полоса, посередине рваная тёмная пыль
    float off = dot(d, uPole) + (fbm(d * 2.2) - .5) * .20;
    float band = exp(-off * off * 26.0);
    vec3 light = vec3(0.0);
    if (band > .01) {
        float clouds = fbm(d * 5.0 + 3.0);
        float dust = smoothstep(.40, .68, fbm(mid * 7.0 + 21.0)) * exp(-off * off * 120.0);
        float glow = band * (.25 + 1.5 * clouds * clouds) * (1.0 - .88 * dust);
        vec3 tint = mix(vec3(.42, .50, .72), vec3(.78, .62, .52), smoothstep(.45, .75, fbm(d * 3.0 + 40.0)) * exp(-off * off * 60.0));
        light += tint * glow * .22;
        light += vec3(.55, .16, .24) * pow(smoothstep(.60, .80, fbm(d * 11.0 + 70.0)), 2.0) * band * .10;   // редкие туманности
    }
    // глубина: дальнее синее свечение, перед ним тёмные клочья пыли, ещё ближе тонкая дымка
    float deep = noise(d * 1.7 + 5.0) * .6 + noise(d * 3.9 + 9.0) * .4;
    light += vec3(.020, .034, .072) * smoothstep(.30, .85, deep);
    float veil = smoothstep(.46, .80, noise(mid * 3.1 + 31.0) * .65 + noise(mid * 8.3 + 13.0) * .35);
    light *= 1.0 - .62 * veil;
    light += vec3(.030, .036, .050) * pow(smoothstep(.52, .90, noise(near * 4.6 + 55.0) * .7 + noise(near * 12.0 + 77.0) * .3), 2.0);
    // метеор: яркая голова, гаснущий хвост
    if (uMeteor.y > 0.0) {
        vec3 head = normalize(mix(uFrom, uTo, uMeteor.x)), tail = normalize(mix(uFrom, uTo, max(0.0, uMeteor.x - .38)));
        vec3 line = head - tail;
        float along = clamp(dot(d - tail, line) / max(dot(line, line), 1e-6), 0.0, 1.0);
        float away = distance(d, tail + line * along);
        float fade = sin(uMeteor.x * 3.14159);
        light += vec3(.80, .92, 1.0) * uMeteor.y * fade * (smoothstep(.0028, .0, away) * along * along + .35 * smoothstep(.010, .0, distance(d, head)));
    }
    light += vec3(.9, .95, 1.0) * uCraft.w * .55 * smoothstep(.0022, .0008, distance(d, uCraft.xyz));
    result = vec4(light * uBright, 0.0);
}
