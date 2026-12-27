// fh2_nativo_copias_en_pase: the same scaled resolve as fh2_copia_escala.cs.glsl, drawn in a render pass instead of
// dispatched. Keep both in step. Compiled by tools/xenos/compilar_copia_escala.py into fh2_copia_escala_spv.h.
#version 450
#extension GL_EXT_samplerless_texture_functions : require

layout(set = 0, binding = 0) uniform texture2D origen;
layout(location = 0) out vec4 color;

layout(push_constant) uniform Constantes {
  ivec2 origen_xy;
  ivec2 destino_xy;
  ivec2 tamano;
  float escala;
  float maximo;
} c;

void main() {
  vec4 texel = texelFetch(origen, c.origen_xy + ivec2(gl_FragCoord.xy) - c.destino_xy, 0);
  texel = mix(texel, vec4(0.0), isnan(texel));
  if (c.maximo < 0.0) {
    texel = clamp(texel, vec4(c.maximo), vec4(-c.maximo));
  } else {
    texel.rgb = min(texel.rgb, vec3(c.maximo));
  }
  color = texel * c.escala;
}
