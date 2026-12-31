#version 150
// Картинка с камеры на штативе. Ночной режим серо-зелёный и видит в темноте, без него - обычные цвета и настоящий свет.
// Снег и рваные строки - плохая связь (Noise). Срывы, призрак, негатив и расползание цвета - он рядом (Glitch.java)

uniform sampler2D DiffuseSampler;
uniform sampler2D GhostSampler;   // кадр, который задержался
uniform vec2 InSize;
uniform float Seed;      // случайное число, новое на каждый кадр камеры
uniform float Roll;      // случайное число, новое два с половиной раза в секунду: рваные полосы не мельтешат
uniform float Noise;     // помехи связи 0..1
uniform float Night;     // 1 - ночной режим
uniform float Tear;      // срыв строк, знак - в какую сторону
uniform float TearAt;
uniform float TearTall;
uniform float Smear;
uniform float Ghost;
uniform float Negative;
uniform float Monitor;

in vec2 texCoord;
out vec4 fragColor;

const vec3 GREY = vec3(0.30, 0.59, 0.11);

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

vec3 scene(vec2 uv) {
    return texture(DiffuseSampler, clamp(uv, 0.0, 1.0)).rgb;
}

float lifted(vec3 c) {
    return pow(dot(c, GREY), 0.60);
}

// ночной режим: тени вытянуты, светлое мягко сжимается без жёсткого перегиба
float tone(float l) {
    l = max(0.0, l * 1.22 - 0.025);
    return l / (1.0 + max(0.0, l - 0.35) * 0.35);
}

// обычный режим: дешёвый объектив, чуть глуше цвета, тени приподняты, плавный filmic/Reinhard роллофф
vec3 plain(vec3 c) {
    c = max(c, vec3(0.0));
    c = pow(c, vec3(0.86));
    c = mix(vec3(dot(c, GREY)), c, 0.88);
    return c * (1.0 + c * 0.35) / (1.0 + c * 0.55);
}

float band(float y, float at, float tall) {
    return step(abs(y - at), tall * 0.5);
}

void main() {
    // помехи растут медленнее, чем он подходит: рвётся картинка, но его самого видно почти до объектива
    float mess = pow(Noise, 1.7);
    vec2 grid = max(vec2(1.0), floor(InSize));
    vec2 cell = floor(texCoord * grid);
    float line = floor(texCoord.y * 360.0);
    float salt = floor(Seed * 911.0), turn = floor(Roll * 733.0);

    // плохая связь: полосы строк уезжают вбок
    float torn = step(1.0 - mess * 0.42, hash(vec2(floor(line / 19.0), turn)));
    float shift = torn * (hash(vec2(line, salt + 7.0)) - 0.35) * mess * 0.094 + (hash(vec2(line, salt + 3.0)) - 0.5) * mess * 0.008;

    // он рядом: широкая полоса срывается целиком, вторая, тоньше, - в другую сторону, остальные строки только дрожат
    float slip = band(texCoord.y, TearAt, TearTall) - 0.6 * band(texCoord.y, fract(TearAt + 0.43), TearTall * 0.4);
    shift += Tear * (slip * (0.060 + 0.022 * hash(vec2(line, salt))) + 0.0035 * sin(line * 0.23 + salt));
    vec2 uv = (cell + 0.5) / grid + vec2(shift, 0.0);
    vec2 fringe = vec2(Smear * 0.0085 + abs(Tear * slip) * 0.012, 0.0);
    vec2 drift = vec2(Ghost * 0.05 * (Tear < 0.0 ? -1.0 : 1.0), 0.0);

    float grain = hash(cell + salt * 1.7) - 0.5;
    float snow = clamp(smoothstep(0.75, 1.0, mess) * 0.42 + torn * mess * 0.29, 0.0, 0.55);
    float negative = Negative * band(texCoord.y, TearAt, TearTall);      // одна полоса на миг, и вполсилы: не вспышка
    float flake = hash(cell * vec2(0.5, 1.0) + salt * 3.1) * 0.85;

    vec3 c;
    if (Night > 0.5) {
        float l = lifted(scene(uv));
        // местный контраст: 8 точек по кольцу для чётких силуэтов без блочного ореола
        vec2 wide = vec2(0.0115 * InSize.y / max(1.0, InSize.x) * 1.7778, 0.0205);
        float around = 0.0;
        around += lifted(scene(uv + vec2( wide.x,  0.0))) * 0.15;
        around += lifted(scene(uv + vec2(-wide.x,  0.0))) * 0.15;
        around += lifted(scene(uv + vec2( 0.0,  wide.y))) * 0.15;
        around += lifted(scene(uv + vec2( 0.0, -wide.y))) * 0.15;
        around += lifted(scene(uv + vec2( wide.x,  wide.y) * 0.7071)) * 0.10;
        around += lifted(scene(uv + vec2(-wide.x,  wide.y) * 0.7071)) * 0.10;
        around += lifted(scene(uv + vec2( wide.x, -wide.y) * 0.7071)) * 0.10;
        around += lifted(scene(uv + vec2(-wide.x, -wide.y) * 0.7071)) * 0.10;
        float crisp = clamp(l - around, -0.22, 0.22) * mix(0.62, 0.78, Monitor);
        l = mix(l, lifted(texture(GhostSampler, uv + drift).rgb), Ghost);
        // зелень тянется за светлым в обе стороны
        float before = tone(lifted(scene(uv - fringe))), after = tone(lifted(scene(uv + fringe)));
        l = tone(l) + crisp;
        vec3 three = Smear > 0.0 ? vec3(l, max(l, mix(l, max(before, after), min(1.0, Smear * 1.6))), l) : vec3(l);
        three.r = mix(three.r, before, min(0.7, Smear));
        three.b = mix(three.b, after, min(0.7, Smear));
        three += grain * (mix(0.018, 0.009, Monitor) + mess * 0.08);
        three = mix(three, 0.52 - three * 0.6, negative);
        three = mix(three, vec3(flake), snow);
        c = mix(vec3(0.024, 0.042, 0.029), vec3(0.72, 0.94, 0.66), clamp(three, 0.0, 1.0));
    } else {
        c = scene(uv);
        c.r = mix(c.r, scene(uv - fringe).r, min(1.0, Smear * 2.0));
        c.b = mix(c.b, scene(uv + fringe).b, min(1.0, Smear * 2.0));
        c = mix(c, texture(GhostSampler, uv + drift).rgb, Ghost);
        c = plain(c);
        c += grain * (mix(0.011, 0.006, Monitor) + 0.014 * dot(c, GREY) + mess * 0.08);
        c = mix(c, 0.30 - c * 0.4, negative);
        c = mix(c, vec3(flake), snow);
    }

    c *= mod(gl_FragCoord.y, 2.0) < 1.0 ? mix(0.975, 0.988, Monitor) - mess * 0.09 : 1.0;
    vec2 off = texCoord - 0.5;
    c *= 1.0 - smoothstep(0.08, 0.65, dot(off, off)) * mix(0.26, 0.13, Monitor);

    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
