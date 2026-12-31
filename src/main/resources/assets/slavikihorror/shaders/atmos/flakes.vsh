#version 150
// Хлопья без буферов: место каждого выводится из его номера, сдвига ветром и камеры
uniform sampler3D uLight;
uniform mat4 uView;
uniform vec3 uCamera;       // камера внутри карты света
uniform vec3 uSize;
uniform vec3 uAt;           // камера в мире, по модулю повтора
uniform vec3 uDrift;
uniform vec3 uWind;
uniform vec3 uSky;
uniform float uGlitter;     // 1 - ледяная пыль вместо хлопьев
uniform float uTime;
uniform float uPixel;       // высота пикселя на экране
uniform int uLamps;
uniform vec4 uLamp[8];
#pragma beams
out vec2 spot;
out vec4 tint;

const float BOX = 32.0;

float hash(float n) {
	return fract(sin(n * 12.9898) * 43758.5453);
}

void main() {
	int id = gl_VertexID / 6;
	int k = gl_VertexID % 6;
	vec2 corner = vec2(k == 1 || k == 2 || k == 4 ? 1.0 : -1.0, k == 2 || k == 4 || k == 5 ? 1.0 : -1.0);
	float n = float(id) + 1.0;
	vec3 own = vec3(hash(n), hash(n + 0.37), hash(n + 0.71));
	// три скорости, кратные четверти: через четыре куба сдвиг повторяется без скачка
	float pace = 0.75 + 0.25 * float(id % 3);
	vec3 sway = vec3(sin(uTime * (0.6 + own.x) + n), 0.0, cos(uTime * (0.5 + own.y) + n)) * 0.22;
	vec3 at = mod(own * BOX + uDrift * pace + sway - uAt, BOX) - BOX * 0.5;
	float far = length(at);

	vec3 cell = (uCamera + at) / uSize;
	vec2 light = texture(uLight, cell).rg;
	float open = smoothstep(0.78, 0.95, light.g);
	float lamp = light.r * light.r * light.r * 1.1;
	for (int i = 0; i < uLamps; i++) {
		vec3 d = at - uLamp[i].xyz;
		lamp += uLamp[i].w * 1.6 / (1.0 + dot(d, d) * 0.35);
	}
	for (int i = 0; i < uBeams; i++) {
		lamp += beam(i, at) * 1.6;
	}
	bool ice = own.z < uGlitter;
	// льдинка видна, только когда поймала свет
	float flash = ice ? pow(max(0.0, sin(uTime * (1.5 + 2.0 * own.x) + n * 2.4)), 14.0) : 1.0;
	float size = ice ? 0.009 : mix(0.018, 0.055, own.y * own.y);

	vec4 middle = uView * vec4(at, 1.0);
	vec4 ahead = uView * vec4(at + uWind * pace * 0.012, 1.0);
	vec2 along = ahead.xy / max(ahead.w, 0.01) - middle.xy / max(middle.w, 0.01);
	// сколько экрана занимает блок на этом расстоянии: длина вертикали
	float block = length(vec2(uView[0][1], length(vec2(uView[1][1], uView[2][1])))) / max(middle.w, 0.01);
	float wide = length(vec2(uView[0][0], length(vec2(uView[1][0], uView[2][0])))) / max(middle.w, 0.01);
	float ratio = wide / max(block, 0.0001);
	float half_size = size * block;
	float real = max(half_size, uPixel * 0.8);
	float thin = min(1.0, half_size / real);
	along.x /= max(ratio, 0.0001);
	float stretch = ice ? 0.0 : min(length(along), 0.09);
	vec2 dir = stretch > 0.0001 ? normalize(along) : vec2(0.0, 1.0);
	vec2 off = dir * corner.y * (real + stretch) + vec2(dir.y, -dir.x) * corner.x * real;
	off.x *= ratio;

	float show = open * thin * flash * smoothstep(0.35, 1.2, far) * (1.0 - smoothstep(BOX * 0.34, BOX * 0.5, far));
	show *= real / (real + stretch * 0.6);
	vec3 color = uSky * 1.5 + vec3(1.0, 0.72, 0.44) * lamp;
	tint = vec4(min(color, vec3(1.0)), clamp(show * (ice ? 0.35 + 2.0 * lamp : 0.85), 0.0, 1.0));
	spot = corner;
	gl_Position = middle.w < 0.1 || show < 0.004 ? vec4(2.0, 2.0, 2.0, 1.0) : middle + vec4(off * middle.w, 0.0, 0.0);
}
