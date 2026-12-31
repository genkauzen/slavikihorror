#version 150
// Мягкие тени в углах, под мебелью и у стволов: сколько соседних поверхностей закрывают точку
uniform sampler2D uDepth;
uniform mat4 uInverse;      // экран -> мир относительно камеры
uniform vec2 uTexel;
uniform float uStrength;
in vec2 uv;
out vec4 color;

const int TAPS = 10;
const float RADIUS = 0.75;  // в блоках

vec3 place(vec2 at) {
	vec4 p = uInverse * vec4(vec3(at, texture(uDepth, at).r) * 2.0 - 1.0, 1.0);
	return p.xyz / p.w;
}

// у края предмета берём ту сторону, где глубина не прыгает
vec3 slope(vec3 here, vec2 by) {
	vec3 next = place(uv + by) - here;
	vec3 back = here - place(uv - by);
	return dot(next, next) < dot(back, back) ? next : back;
}

void main() {
	color = vec4(1.0);
	if (texture(uDepth, uv).r >= 1.0) {
		return;
	}
	vec3 here = place(uv);
	float far = length(here);
	float fade = 1.0 - smoothstep(20.0, 36.0, far);
	if (fade <= 0.0) {
		return;
	}
	vec3 normal = normalize(cross(slope(here, vec2(uTexel.x, 0.0)), slope(here, vec2(0.0, uTexel.y))));
	normal *= dot(normal, here) > 0.0 ? -1.0 : 1.0;
	// сколько экрана занимает радиус на этом расстоянии
	vec4 left = uInverse * vec4(-1.0, 0.0, 1.0, 1.0), right = uInverse * vec4(1.0, 0.0, 1.0, 1.0);
	float span = length(normalize(left.xyz / left.w) - normalize(right.xyz / right.w));
	float reach = min(RADIUS / (span * far), 0.22);
	float turn = 6.2831853 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
	float shut = 0.0;
	for (int i = 0; i < TAPS; i++) {
		float r = sqrt((float(i) + 0.5) / float(TAPS)) * reach;
		float a = turn + float(i) * 2.3999632;
		vec2 at = uv + vec2(cos(a), sin(a) * uTexel.y / uTexel.x) * r;
		if (at.x < 0.0 || at.y < 0.0 || at.x > 1.0 || at.y > 1.0) {
			continue;
		}
		vec3 to = place(at) - here;
		float d2 = dot(to, to);
		float up = dot(to, normal) / sqrt(d2 + 0.0001);
		shut += max(up - 0.08 - 0.004 * far, 0.0) * (1.0 - smoothstep(0.35 * RADIUS * RADIUS, 1.6 * RADIUS * RADIUS, d2));
	}
	float open = clamp(1.0 - 1.9 * shut / float(TAPS), 0.35, 1.0);
	color = vec4(mix(1.0, open, fade * uStrength));
}
