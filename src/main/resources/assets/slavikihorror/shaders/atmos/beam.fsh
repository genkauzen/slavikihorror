#version 150
// Луч фонарика на поверхностях. Мир из кубов, поэтому тень честная: от точки к лампе идём по карте "твёрдое или нет"
uniform sampler2D uColor;   // кадр до тумана
uniform sampler3D uLight;   // b - твёрдость
uniform sampler2D uDepth;
uniform mat4 uInverse;
uniform vec3 uCamera;       // камера внутри карты
uniform vec3 uSize;
uniform vec2 uTexel;
uniform float uStrength;
#pragma beams
in vec2 uv;
out vec4 color;

vec3 place(vec2 at) {
	vec4 p = uInverse * vec4(vec3(at, texture(uDepth, at).r) * 2.0 - 1.0, 1.0);
	return p.xyz / p.w;
}

// от точки к лампе по клеткам. Своя клетка и та, где лампа, не заслоняют
float clear(vec3 from, vec3 to) {
	vec3 way = to - from;
	vec3 inv = 1.0 / (abs(way) + 0.00001);
	ivec3 cell = ivec3(floor(from)), last = ivec3(floor(to)), first = cell, go = ivec3(sign(way));
	vec3 next = (step(0.0, way) - (from - floor(from)) * sign(way)) * inv;
	next = mix(next, (from - floor(from)) * inv, lessThan(way, vec3(0.0)));
	float open = 1.0;
	for (int i = 0; i < 64; i++) {
		if (next.x < next.y && next.x < next.z) {
			if (next.x > 1.0) break;
			cell.x += go.x;
			next.x += inv.x;
		} else if (next.y < next.z) {
			if (next.y > 1.0) break;
			cell.y += go.y;
			next.y += inv.y;
		} else {
			if (next.z > 1.0) break;
			cell.z += go.z;
			next.z += inv.z;
		}
		if (cell == last || any(lessThan(cell, ivec3(0))) || any(greaterThanEqual(cell, ivec3(uSize)))) {
			break;
		}
		open *= 1.0 - texelFetch(uLight, cell, 0).b;
		if (open < 0.02) {
			return 0.0;
		}
	}
	return open;
}

void main() {
	color = vec4(0.0);
	if (texture(uDepth, uv).r >= 1.0) {
		return;
	}
	vec3 p = place(uv);
	float power[4] = float[4](0.0, 0.0, 0.0, 0.0);
	float any_light = 0.0;
	for (int k = 0; k < uBeams; k++) {
		power[k] = beam(k, p);
		any_light += 1.0 - smoothstep(6.0, 20.0, dot(p - uBeamAt[k].xyz, p - uBeamAt[k].xyz));
		any_light += power[k];
	}
	if (any_light < 0.004) {
		return;
	}
	// нормаль по тем соседям, что ближе: на краях предметов не врёт
	vec3 x1 = place(uv + vec2(uTexel.x, 0.0)) - p, x2 = p - place(uv - vec2(uTexel.x, 0.0));
	vec3 y1 = place(uv + vec2(0.0, uTexel.y)) - p, y2 = p - place(uv - vec2(0.0, uTexel.y));
	vec3 n = normalize(cross(dot(x1, x1) < dot(x2, x2) ? x1 : x2, dot(y1, y1) < dot(y2, y2) ? y1 : y2));
	n *= -sign(dot(n, p));

	float light = 0.0;
	for (int k = 0; k < uBeams; k++) {
		vec3 to = uBeamAt[k].xyz - p;
		float slope = max(0.0, dot(n, normalize(to)));
		// отсвет вокруг самой лампы: конус бьёт вперёд, а под ногами без него была чёрная яма
		float away = dot(to, to);
		light += 0.26 * uBeamAt[k].w * sqrt(slope) * (1.0 - smoothstep(6.0, 20.0, away)) / (1.0 + 0.35 * away);
		if (power[k] < 0.004) {
			continue;
		}
		light += power[k] * (0.42 + 0.58 * sqrt(slope)) * clear(uCamera + p + n * 0.03, uCamera + uBeamAt[k].xyz);
	}
	// в темноте цвет почти потерян: восстанавливаем рисунок по соседям, шум прячет ступени
	float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
	vec3 c = texture(uColor, uv).rgb;
	vec3 around = c;
	float wide = 6.0;
	for (int i = 0; i < 6; i++) {
		float a = float(i) * 1.0472 + noise * 1.0;
		around += texture(uColor, uv + vec2(cos(a), sin(a)) * uTexel * wide * (1.0 + float(i % 2) * 1.6)).rgb;
	}
	const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
	float base = dot(around, LUMA) / 7.0;
	vec3 own = max(vec3(0.0), c + noise / 255.0) / (0.012 + pow(base, 0.62) * 0.36);
	own = own * 1.25 / (1.0 + 0.55 * own);
	vec3 add = own * vec3(1.0, 0.85, 0.64) * light * uStrength * (1.0 - clamp(dot(c, LUMA), 0.0, 1.0));
	// вплотную к стене пятно не выгорает в сплошной рыжий круг: яркое сжимаем целиком, а не по каналам, и оно бледнеет, как на глаз
	float top = max(add.r, max(add.g, add.b));
	float soft = top <= 0.40 ? top : 0.40 + 0.42 * (1.0 - exp(-(top - 0.40) / 0.75));
	add *= soft / max(top, 0.0001);
	add = mix(add, vec3(1.0, 0.93, 0.82) * dot(add, LUMA) * 1.08, 0.45 * smoothstep(0.35, 1.3, top));
	color = vec4(add, 0.0);
}
