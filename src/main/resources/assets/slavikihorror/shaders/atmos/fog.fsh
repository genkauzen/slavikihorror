#version 150
// Объёмный туман: идём по лучу и собираем свет из карты света мира. rgb - свечение, a - сколько видно сквозь
uniform sampler2D uDepth;
uniform sampler3D uLight;   // r - свет блоков, g - свет неба
uniform sampler3D uNoise;
uniform sampler2D uScene;   // кадр до тумана
uniform mat4 uInverse;      // экран -> мир относительно камеры
uniform vec3 uCamera;       // камера внутри карты света, в блоках
uniform vec3 uSize;
uniform vec3 uWorld;        // камера в мире, для неподвижного шума
uniform vec3 uSky;          // цвет тумана под небом
uniform vec3 uWarm;         // цвет ореола ламп
uniform float uOpen;        // сколько неба видит сама камера: за пределами карты
uniform float uDensity;
uniform float uGround;      // высота, у которой туман гуще
uniform float uTime;
uniform float uCold;        // 1 - зима: гряды дымки вместо ровного тумана
uniform float uWind;
uniform float uLift;        // до какой высоты над землёй она не редеет
uniform float uUpper;       // сколько мути выше земли, у крон
uniform float uFar;
uniform int uLamps;
uniform vec4 uLamp[8];      // свет в руках: место относительно камеры и сила
uniform float uNear;        // сколько света глаз находит вплотную даже в полной темноте. 0 - не считать
uniform float uNight;       // сколько света сейчас даёт открытое небо
#pragma beams
in vec2 uv;
out vec4 color;

const int STEPS = 22;

// Свет на поверхности. Она лежит на стыке светлых клеток и глухих, а в глухих света нет: берём среднее только по открытым,
// иначе угол ступени выходит вчетверо темнее ровной стены, и на лестнице пропадают нижние ступени
vec2 lit(vec3 ray) {
	vec3 at = uCamera + ray;
	vec3 edge = min(at, uSize - at);
	float in_map = clamp(min(edge.x, min(edge.y, edge.z)) / 4.0, 0.0, 1.0);
	vec4 near = texture(uLight, at / uSize);
	return mix(vec2(0.0, uOpen), min(near.rg / max(1.0 - near.b, 0.12), 1.0), in_map);
}

// Карта света игры не бывает темнее uNear, иначе вблизи всё умножается на ноль: пола под ногами нет, и лучу нечего показать.
// Без света этот запас тает с расстоянием, ровно и без края: у резкого края получалась чёрная черта на пару блоков ниже ног
float dark(vec3 ray, float len) {
	if (uNear <= 0.0) {
		return 1.0;
	}
	vec2 light = lit(ray * (1.0 - 0.03 / max(len, 0.1)));
	for (int k = 0; k < uLamps; k++) {
		light.r = max(light.r, uLamp[k].w * 1.8 * (1.0 - length(ray - uLamp[k].xyz) / 10.5));
	}
	float have = max(pow(light.r, 1.15), smoothstep(0.0, 0.6, light.g) * uNight);
	for (int k = 0; k < uBeams; k++) {
		have += beam(k, ray);
	}
	// ярче запаса поверхность бывает только от настоящего света: дальние окна и лампы за краем карты не гасим
	vec3 scene = texture(uScene, uv).rgb;
	have = max(have, uNear * smoothstep(0.21, 0.34, max(scene.r, max(scene.g, scene.b))));
	float left = 0.18 + 0.82 * exp(-max(0.0, len - 3.0) / 7.5);
	return mix(left, 1.0, min(have / uNear, 1.0));
}

void main() {
	float depth = texture(uDepth, uv).r;
	vec4 p = uInverse * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
	vec3 ray = p.xyz / p.w;
	float len = length(ray);
	vec3 dir = ray / len;
	float end = depth >= 1.0 ? uFar : min(len, uFar);
	float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));

	vec3 glow = vec3(0.0);
	float seen = 1.0;
	float before = 0.0;
	for (int i = 0; i < STEPS; i++) {
		// у камеры шаги мельче
		float t = end * pow((float(i) + jitter) / float(STEPS), 1.7);
		float dt = t - before;
		before = t;
		vec3 at = dir * t;
		vec3 cell = (uCamera + at) / uSize;
		vec2 light = vec2(0.0, uOpen);
		vec3 edge = min(cell, 1.0 - cell) * uSize;
		float in_map = clamp(min(edge.x, min(edge.y, edge.z)) / 4.0, 0.0, 1.0);
		if (in_map > 0.0) {
			light = mix(light, texture(uLight, cell).rg, in_map);
		}
		vec3 w = uWorld + at;
		float puff = texture(uNoise, w * 0.021 + vec3(uTime * 0.006, 0.0, uTime * 0.004) * uWind).r * 0.65
				+ texture(uNoise, w * 0.067 - vec3(uTime * 0.011, uTime * 0.003, 0.0)).r * 0.35;
		// гряды по 60-100 блоков: видимость разная в разных местах и меняется, пока стоишь
		float bank = texture(uNoise, vec3(w.x, w.y * 2.0, w.z) * 0.0052 - vec3(uTime * 0.0010, 0.0, uTime * 0.0007) * uWind).r;
		float ridge = mix(1.0, 0.35 + 1.5 * smoothstep(0.32, 0.68, bank), uCold);
		// туман лежит на земле, выше крон воздух чистый: видно звёзды
		float high = max(0.0, w.y - uGround);
		float low = exp(-high * 0.045);
		float thick = ridge * uDensity * (uUpper * exp(-max(0.0, high - uLift) * 0.05) + 1.3 * low) * smoothstep(0.15, 0.85, puff + 0.12) * dt;
		// метель остаётся за стеной: в доме воздух чистый, в чаще чище, чем на опушке
		thick *= mix(1.0, 0.12 + 0.88 * smoothstep(0.45, 0.95, light.g), uCold);
		float lamp = light.r * light.r * light.r * 1.9;
		for (int k = 0; k < uLamps; k++) {
			vec3 d = at - uLamp[k].xyz;
			lamp += uLamp[k].w / (1.0 + dot(d, d) * 0.55);
		}
		float cone = 0.0;
		for (int k = 0; k < uBeams; k++) {
			float b = shine(k, at, true);
			// чужой луч за стеной не светит: короткая проверка до лампы
			for (int j = 1; b > 0.01 && j < 7 && in_map > 0.0; j++) {
				vec3 mid = mix(at, uBeamAt[k].xyz, (float(j) - 0.5 + jitter) / 7.0);
				b *= 1.0 - 0.9 * texelFetch(uLight, clamp(ivec3(floor(uCamera + mid)), ivec3(0), ivec3(uSize) - 1), 0).b;
			}
			cone += b;
		}
		// у самых глаз свой луч не слепит
		cone *= 0.30 + 1.3 * smoothstep(3.0, 16.0, length(at));
		float gone = 1.0 - exp(-thick);
		glow += seen * gone * (uSky * light.g * light.g + uWarm * lamp + vec3(1.0, 0.85, 0.64) * cone * 0.85);
		seen *= 1.0 - gone;
	}
	if (depth < 1.0) {
		seen *= dark(ray, len);
	}
	color = vec4(glow, seen);
}
