#version 460
#extension GL_EXT_samplerless_texture_functions : require

// present_prerotate: the painted SDR image (guest output and UI) into a
// swapchain that is already turned as the panel is, pixel by pixel. The push
// constants are hdr_output.ps.glsl's; only these two are used.
layout(push_constant) uniform HdrOutputConstants {
  layout(offset = 52) uint output_flags;  // Bits 1-2: 1 = 90, 2 = 270 degrees.
  layout(offset = 56) vec2 size;          // The unrotated size.
} constants;

layout(set = 0, binding = 0) uniform texture2D stand_in;

layout(location = 0) out vec4 output_color;

void main() {
  ivec2 pixel = ivec2(gl_FragCoord.xy);
  ivec2 size = ivec2(constants.size);
  uint rotation = (constants.output_flags >> 1u) & 3u;
  if (rotation == 1u) {
    pixel = ivec2(pixel.y, size.y - 1 - pixel.x);
  } else if (rotation == 2u) {
    pixel = ivec2(size.x - 1 - pixel.y, pixel.x);
  }
  output_color = vec4(texelFetch(stand_in, pixel, 0).rgb, 1.0);
}
