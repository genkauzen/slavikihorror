#version 150
// Последний штрих: свечение ярких мест, холодные тени, тёплый свет, зерно, тёмные края
uniform sampler2D uColor;
uniform sampler2D uGlow;    // вчетверо меньше и с мипами: они и есть размытие
uniform float uStrength;
uniform float uNight;
uniform float uCold;        // 1 - зима: снег и небо холодные, тёплым остаётся только огонь
uniform float uTime;
uniform float uFear;        // 0..1, Intruder рядом
uniform float uShock;       // 0..1, только что увидел его: цвет и края на миг проваливаются
uniform float uEyes;        // привыкание глаз: 1 - привык, меньше - вышел в темноту, больше - слепит
uniform float uBlack;       // пасть накрыла
uniform float uLids;        // 1 - глаза открыты, 0 - закрыты
uniform float uBlood;       // 0..1, его едят: края темнеют в красное, цвет уходит
uniform float uFilm;        // 1 - вид «Плёнка»: мягче, с зерном, у краёв цвет чуть расползается
in vec2 uv;
out vec4 color;

float hash(vec2 p) {
	return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
	vec3 c = textureLod(uColor, uv, 0.0).rgb;
	if (uFilm > 0.0) {
		vec2 px = 1.0 / vec2(textureSize(uColor, 0));
		vec2 out_ = uv - 0.5;
		// цвет расползается только у краёв и не больше полутора пикселей: надписи в середине читаются
		vec2 off = out_ * dot(out_, out_) * 6.0 * px * uFilm;
		vec3 near = textureLod(uColor, uv + px * vec2(0.6, 0.6), 0.0).rgb + textureLod(uColor, uv + px * vec2(-0.6, 0.6), 0.0).rgb
				+ textureLod(uColor, uv + px * vec2(0.6, -0.6), 0.0).rgb + textureLod(uColor, uv - px * vec2(0.6, 0.6), 0.0).rgb;
		c = mix(c, near * 0.25, 0.55 * uFilm);
		c.r = mix(c.r, textureLod(uColor, uv + off, 0.0).r, 0.7 * uFilm);
		c.b = mix(c.b, textureLod(uColor, uv - off, 0.0).b, 0.7 * uFilm);
	}
	vec3 source = c;
	vec3 bloom = vec3(0.0);
	for (int i = 0; i < 5; i++) {
		vec3 b = textureLod(uGlow, uv, float(i)).rgb;
		bloom += max(b - 0.42, 0.0) * 0.34;
	}
	// свет добавляется туда, где для него осталось место: снег у лампы не превращается в белый лист
	c += bloom * vec3(1.0, 0.86, 0.68) * (1.0 - clamp(c, 0.0, 1.0));
	c *= uEyes;
	float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
	// зелень и синева глуше, огонь остаётся живым
	float warm = clamp((c.r - c.b) * 2.2, 0.0, 1.0);
	c = mix(vec3(l), c, mix(0.74, 0.90, warm) - 0.10 * uNight * (1.0 - warm));
	// вода и небо не должны быть открыточными
	float blue = clamp((c.b - max(c.r, c.g)) * 3.0, 0.0, 1.0);
	c = mix(c, vec3(dot(c, vec3(0.2126, 0.7152, 0.0722))) * vec3(0.92, 1.0, 1.06), blue * 0.55);
	// тени уходят в холодный, свет - в тёплый; зимой белое остаётся холодным
	vec3 bright = mix(vec3(1.05, 1.0, 0.92), vec3(0.95, 1.0, 1.06), uCold * (1.0 - warm));
	c = mix(c * vec3(0.86, 0.97, 1.12), c * bright, smoothstep(0.05, 0.60, l));
	// мягкий контраст: середина чуть темнее, света не выбиты
	float top = max(c.r, max(c.g, c.b));
	c *= top > 0.6 ? (0.6 + 0.36 * (1.0 - exp((0.6 - top) / 0.36))) / top : 1.0;
	// то, что и так в тени, контраст не топит: иначе он съедает треть последнего света
	float shadow = 1.0 - smoothstep(0.06, 0.30, dot(c, vec3(0.2126, 0.7152, 0.0722)));
	c = mix(c, c * c * (3.0 - 2.0 * c), 0.28 * (1.0 - shadow));
	c = mix(c, vec3(dot(c, vec3(0.2126, 0.7152, 0.0722))) * 0.86, 0.6 * uShock);
	vec2 q = uv - 0.5;
	float edge = dot(q, q);
	c *= 1.0 - min(0.95, 0.46 - 0.26 * shadow + 0.5 * uFear + 0.4 * uShock) * smoothstep(0.12, 0.62, edge);
	float grain = hash(floor(uv * vec2(textureSize(uColor, 0)) / 2.0) + fract(uTime) * 61.0) - 0.5;
	c += grain * (0.020 + 0.05 * uFear) * (0.35 + l);
	if (uFilm > 0.0) {
		float ink_ = dot(c, vec3(0.2126, 0.7152, 0.0722));
		// мягкие цвета: чёрное чуть приподнято, светлое не выбито, в тенях зелень, в свете тепло
		c = mix(c, mix(vec3(ink_), c, 0.86) * vec3(1.02, 1.0, 0.95) + vec3(0.010, 0.013, 0.012) * (1.0 - ink_), uFilm);
		c = mix(c, c * (1.0 - 0.10 * smoothstep(0.5, 1.0, ink_)), uFilm);
		// зерно крупнее пикселя и живёт в полутонах, в черноте его почти нет
		vec2 cell = floor(uv * vec2(textureSize(uColor, 0)) / 1.6);
		float speck = hash(cell + fract(uTime * 1.7) * 97.0) + hash(cell * 1.31 + fract(uTime * 2.3) * 53.0) - 1.0;
		c += speck * 0.050 * uFilm * (0.18 + smoothstep(0.02, 0.35, ink_) * (1.0 - 0.6 * ink_));
	}
	c = mix(source, c, uStrength);
	// кровь заливает глаза с краёв, неровно, и гасит всё, что не красное
	float torn = hash(floor(uv * 46.0)) * 0.05 + 0.05 * sin(uv.x * 23.0) * sin(uv.y * 17.0 + 1.3);
	float flood = smoothstep(0.46 - 0.40 * uBlood, 0.62, edge + torn * uBlood) * uBlood;
	float ink = dot(c, vec3(0.30, 0.55, 0.15));
	c = mix(c, vec3(ink * 1.05, ink * 0.55, ink * 0.50), 0.55 * uBlood);
	c = mix(c, vec3(0.11 + ink * 0.25, 0.004, 0.004), flood);
	float lid = smoothstep(0.0, 0.12, uLids * 0.62 - abs(q.y) - 0.10 * q.x * q.x * (1.0 - uLids) + 0.12 * uLids);
	c += (hash(gl_FragCoord.xy) - 0.5) / 255.0;
	color = vec4(c * (1.0 - uBlack) * (uLids >= 1.0 ? 1.0 : lid), 1.0);
}
