// fh2_nativo_copias_en_pase: one triangle over the whole target; the scissor leaves the copied rectangle.
#version 450

void main() {
  gl_Position = vec4(vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2) * 2.0 - 1.0, 0.0, 1.0);
}
