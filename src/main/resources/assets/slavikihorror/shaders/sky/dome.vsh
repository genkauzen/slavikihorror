#version 150
in vec3 Place;
uniform mat4 uMatrix;
out vec3 way;
void main() {
    way = Place;
    gl_Position = uMatrix * vec4(Place * 50.0, 1.0);
}
