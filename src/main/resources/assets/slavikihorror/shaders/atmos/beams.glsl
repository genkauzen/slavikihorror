// Лучи фонариков: общие для тумана, поверхностей и хлопьев. Вставляется строкой "#pragma beams"
uniform int uBeams;
uniform vec4 uBeamAt[4];    // откуда светит относительно камеры и сила
uniform vec4 uBeamTo[4];    // куда, w - во сколько раз луч длиннее фонарика; меньше нуля - фара: широкий плоский свет, в воздухе почти не виден

// сколько света луча k приходит в точку, без препятствий. air - в воздухе: муть размывает край, иначе в тумане висит резкий диск
float shine(int k, vec3 at, bool air) {
	vec3 d = at - uBeamAt[k].xyz;
	float far = length(d);
	vec3 to = uBeamTo[k].xyz;
	float c = dot(d, to) / max(far, 0.001);
	bool car = uBeamTo[k].w < 0.0;
	float span = far / max(1.0, abs(uBeamTo[k].w));
	if (c < (car ? 0.4 : 0.72) || span > 32.0) {
		return 0.0;
	}
	// угол от середины, 1 - край яркого пятна (около 19 градусов)
	float off = sqrt(max(0.0, 2.0 - 2.0 * c)) / 0.335;
	vec3 side = normalize(vec3(to.z, 0.0, -to.x) + vec3(0.0001, 0.0, 0.0));
	if (car) {
		// две фары рядом дают не круг, а полосу поперёк дороги; из седла смотришь вдоль луча, поэтому дымка в нём едва заметна
		vec3 n = d / max(far, 0.001);
		float wide = dot(n, side), high = dot(n, cross(side, to));
		float off = sqrt(wide * wide + high * high * 2.4) / 0.60;
		float fade = (1.0 - smoothstep(17.0, 32.0, span)) / (0.7 + span * span / 620.0);
		return (air ? 0.045 * exp(-off * off * 1.3) : 1.0 - smoothstep(0.25, 1.25, off)) * fade * uBeamAt[k].w;
	}
	float round = atan(dot(d, cross(side, to)), dot(d, side));
	// старая лампа: пятно не круглое, с тёмным кольцом от отражателя и волоском нити
	float edge = off * (1.0 + 0.028 * sin(round * 3.0 + 0.7) + 0.022 * sin(round * 2.0) + 0.012 * sin(round * 7.0));
	float fade = (1.0 - smoothstep(20.0, 32.0, span)) / (0.75 + span * span / 330.0);
	if (air) {
		return 0.75 * exp(-off * off * 1.7) * fade * uBeamAt[k].w;
	}
	float spot = 1.0 - smoothstep(0.62, 1.08, edge);
	spot *= 0.80 - 0.16 * exp(-pow((edge - 0.55) / 0.11, 2.0)) + 0.45 * exp(-edge * edge * 6.0);
	float halo = 0.13 * (1.0 - smoothstep(0.7, 2.2, off));
	return (spot + halo) * fade * uBeamAt[k].w;
}

float beam(int k, vec3 at) {
	return shine(k, at, false);
}
