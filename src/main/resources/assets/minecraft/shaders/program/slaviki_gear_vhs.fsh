#version 150
// Быстрая реалистичная VHS-C камера (всего 3 выборки текстуры на пиксель):
// чёткая яркость (Y), мягкий горизонтальный хрома-сдвиг (I/Q), ореол ярких источников,
// узкая строка головок снизу, тонкие сканлайны и помехи при сильной близости в кадре.

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Seed;
uniform float Noise;
uniform float Time;

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec3 rgbToYiq(vec3 c) {
    return vec3(
        dot(c, vec3(0.299, 0.587, 0.114)),
        dot(c, vec3(0.596, -0.274, -0.322)),
        dot(c, vec3(0.211, -0.523, 0.312))
    );
}

vec3 yiqToRgb(vec3 y) {
    return vec3(
        y.x + 0.956 * y.y + 0.621 * y.z,
        y.x - 0.272 * y.y - 0.647 * y.z,
        y.x - 1.106 * y.y + 1.703 * y.z
    );
}

vec3 sampleRgb(vec2 uv) {
    return texture(DiffuseSampler, clamp(uv, 0.0, 1.0)).rgb;
}

void main() {
    vec2 size = max(vec2(1.0), InSize);
    vec2 texel = 1.0 / size;
    vec2 off = texCoord - 0.5;
    float edge = dot(off, off) * 2.0; // 0 в центре, 1 в углу
    float salt = floor(Seed * 911.0);
    float line = floor(texCoord.y * 420.0);

    // мягкий широкий объектив: центр прямой и резкий
    vec2 uv = 0.5 + off * (1.0 - 0.018 * (1.0 - edge));

    // узкая нижняя строка переключения видеоголовок
    float headBand = smoothstep(0.016 + Noise * 0.056, 0.0, texCoord.y);
    float headWave = sin(texCoord.y * 190.0 + Time * 28.0) * headBand * (0.0014 + Noise * 0.011);
    float headJitter = (hash(vec2(line, salt)) - 0.5) * headBand * (0.0022 + Noise * 0.026);

    // трекинг-срыв появляется только при заметных помехах
    float nGate = smoothstep(0.04, 0.35, Noise);
    float trackPos = fract(Time * 0.17 + Seed * 0.13);
    float trackBand = exp(-pow((texCoord.y - trackPos) * (18.0 - Noise * 6.0), 2.0)) * nGate;
    float tearBand = step(1.0 - Noise * 0.24, hash(vec2(floor(line / 11.0), salt))) * nGate;
    uv.x += headWave + headJitter + trackBand * (hash(vec2(line, salt + 3.0)) - 0.5) * 0.014 * Noise
          + tearBand * (hash(vec2(line, salt + 11.0)) - 0.5) * 0.022 * Noise;

    // 3 выборки текстуры на весь шейдер: центр + левый/правый край для I/Q-сдвига и ореола
    float rim = smoothstep(0.32, 1.0, edge);
    float bleed = (1.6 + Noise * 2.6 + rim * 1.1) * texel.x;
    vec3 c0 = sampleRgb(uv);
    vec3 cL = sampleRgb(uv - vec2(bleed, 0.0));
    vec3 cR = sampleRgb(uv + vec2(bleed, 0.0));

    float luma = rgbToYiq(c0).x;
    vec2 iq = rgbToYiq(c0 * 0.36 + cL * 0.24 + cR * 0.40).yz * 0.87;
    vec3 c = yiqToRgb(vec3(luma, iq));

    // лёгкий горизонтальный ореол ярких источников из тех же выборок
    vec3 glow = max(vec3(0.0), (cL + cR) * 0.5 - vec3(0.72));
    c += glow * 0.14;

    // сбалансированная плёночная кривая: мягкие света и читаемые пещеры
    c = clamp(c, 0.0, 1.0);
    c = c / (1.0 + max(vec3(0.0), c - vec3(0.75)) * 0.18);
    c = c * 0.965 + vec3(0.011, 0.010, 0.014);

    // мягкие разрешение-независимые сканлайны (~420 строк)
    float scan = 0.5 + 0.5 * sin(texCoord.y * 420.0 * 3.14159265);
    c *= 1.0 - (0.026 + Noise * 0.054) * scan;

    // тонкое зерно магнитной ленты, заметнее в полутенях и при помехах
    vec2 cell = floor(texCoord * size);
    float grain = (hash(cell + salt * 1.73) - 0.5);
    float weight = 0.65 + (1.0 - luma) * 0.55;
    c += grain * (0.018 + Noise * 0.072) * weight;

    // редкие горизонтальные выпадения ленты (только при Noise > 0.12)
    float dropGate = smoothstep(0.12, 0.55, Noise);
    if (dropGate > 0.001) {
        float seg = 18.0 + 96.0 * hash(vec2(line, salt + 5.0));
        float drop = step(1.0 - dropGate * Noise * 0.008, hash(vec2(floor(cell.x / seg) + salt, line)));
        float whiteDrop = step(0.35, hash(vec2(line, salt + 19.0)));
        c = mix(c, whiteDrop > 0.5 ? vec3(0.72, 0.71, 0.69) : c * 0.45, drop * 0.58);
    }

    // нижняя полоса переключения головок
    c += (hash(vec2(cell.x * 0.5 + salt, line)) - 0.5) * headBand * (0.04 + Noise * 0.16);

    // мягкое оптическое виньетирование по углам
    c *= 1.0 - smoothstep(0.22, 1.0, edge) * 0.16;

    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
