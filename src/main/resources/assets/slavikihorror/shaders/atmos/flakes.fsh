#version 150
in vec2 spot;
in vec4 tint;
out vec4 color;
void main() {
	float soft = 1.0 - smoothstep(0.35, 1.0, length(spot));
	color = vec4(tint.rgb, tint.a * soft);
}
