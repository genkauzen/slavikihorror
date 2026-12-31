#version 150
// Туман посчитан в половинном размере: растягиваем, не пуская его через края предметов
uniform sampler2D uFog;
uniform sampler2D uDepth;
uniform vec2 uTexel;        // размер пикселя тумана
uniform vec2 uPlanes;       // near, far
in vec2 uv;
out vec4 color;

float linear(float d) {
	return uPlanes.x * uPlanes.y / (uPlanes.y - d * (uPlanes.y - uPlanes.x));
}

void main() {
	float here = linear(texture(uDepth, uv).r);
	vec4 sum = vec4(0.0);
	float total = 0.0;
	// четыре точки между пикселями: видеокарта сама усредняет соседей, это то же окно 3x3, но вдвое дешевле
	for (int x = -1; x <= 1; x += 2) {
		for (int y = -1; y <= 1; y += 2) {
			vec2 at = uv + vec2(x, y) * 0.75 * uTexel;
			float there = linear(texture(uDepth, at).r);
			float w = exp(-abs(there - here) / (0.4 + here * 0.06)) + 0.0005;
			sum += texture(uFog, at) * w;
			total += w;
		}
	}
	float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
	color = sum / total + vec4(vec3(noise / 255.0), 0.0);
}
