#version 460

//============================================================================================================
//
//                  Copyright (c) 2025, Qualcomm Innovation Center, Inc. All rights reserved.
//                              SPDX-License-Identifier: BSD-3-Clause
//
//============================================================================================================
// Snapdragon Game Super Resolution 1, sgsr/v1/include/glsl/sgsr1_shader_mobile.frag in RGBA mode
// (github.com/SnapdragonGameStudios/snapdragon-gsr, license in LICENSE-SGSR.txt), for the presenter: separate
// texture and sampler, push constants, the sharpness as a parameter. The idea of offering it here is from Jurena's
// AYN Thor fork (github.com/Jurena/fh2-recompiled). mediump as in the original: half floats on mobile GPUs.
// Compiled with tools/compilar_shaders.sh.

precision mediump float;
precision highp int;

layout(push_constant) uniform SgsrConstants {
  layout(offset = 16) highp ivec2 output_offset;
  highp vec2 output_size_inv;
  highp vec2 input_size;
  highp vec2 input_size_inv;
  highp float edge_sharpness;
} constants;

layout(set = 0, binding = 0) uniform mediump texture2D guest_output_texture;
layout(set = 0, binding = 1) uniform mediump sampler guest_output_sampler;

layout(location = 0) out vec4 color_out;

#define GUEST_OUTPUT sampler2D(guest_output_texture, guest_output_sampler)

const float kEdgeThreshold = 8.0 / 255.0;

float FastLanczos2(float x) {
  float wa = x - 4.0;
  float wb = x * wa - wa;
  wa *= wa;
  return wb * wa;
}

vec2 WeightY(float dx, float dy, float c, float std) {
  float x = (dx * dx + dy * dy) * 0.55 + clamp(abs(c) * std, 0.0, 1.0);
  float w = FastLanczos2(x);
  return vec2(w, w * c);
}

void main() {
  highp vec2 uv = (vec2(ivec2(gl_FragCoord.xy) - constants.output_offset) + 0.5) * constants.output_size_inv;
  vec3 color = textureLod(GUEST_OUTPUT, uv, 0.0).rgb;

  highp vec2 image_coord = uv * constants.input_size + vec2(-0.5, 0.5);
  highp vec2 image_pixel = floor(image_coord);
  highp vec2 coord = image_pixel * constants.input_size_inv;
  vec2 pl = image_coord - image_pixel;
  vec4 left = textureGather(GUEST_OUTPUT, coord, 1);

  float edge_vote = abs(left.z - left.y) + abs(color.g - left.y) + abs(color.g - left.z);
  if (edge_vote > kEdgeThreshold) {
    coord.x += constants.input_size_inv.x;
    vec4 right = textureGather(GUEST_OUTPUT, coord + vec2(constants.input_size_inv.x, 0.0), 1);
    vec4 up_down;
    up_down.xy = textureGather(GUEST_OUTPUT, coord - vec2(0.0, constants.input_size_inv.y), 1).wz;
    up_down.zw = textureGather(GUEST_OUTPUT, coord + vec2(0.0, constants.input_size_inv.y), 1).yx;

    float mean = (left.y + left.z + right.x + right.w) * 0.25;
    left -= vec4(mean);
    right -= vec4(mean);
    up_down -= vec4(mean);
    float center = color.g - mean;

    float sum = dot(abs(left), vec4(1.0)) + dot(abs(right), vec4(1.0)) + dot(abs(up_down), vec4(1.0));
    // An edge can still have a flat neighbourhood after the 10-bit rounding: never divide by 0.
    float std = 2.181818 / max(sum, 1.0 / 1024.0);

    vec2 a = WeightY(pl.x, pl.y + 1.0, up_down.x, std);
    a += WeightY(pl.x - 1.0, pl.y + 1.0, up_down.y, std);
    a += WeightY(pl.x - 1.0, pl.y - 2.0, up_down.z, std);
    a += WeightY(pl.x, pl.y - 2.0, up_down.w, std);
    a += WeightY(pl.x + 1.0, pl.y - 1.0, left.x, std);
    a += WeightY(pl.x, pl.y - 1.0, left.y, std);
    a += WeightY(pl.x, pl.y, left.z, std);
    a += WeightY(pl.x + 1.0, pl.y, left.w, std);
    a += WeightY(pl.x - 1.0, pl.y - 1.0, right.x, std);
    a += WeightY(pl.x - 2.0, pl.y - 1.0, right.y, std);
    a += WeightY(pl.x - 2.0, pl.y, right.z, std);
    a += WeightY(pl.x - 1.0, pl.y, right.w, std);

    float max_y = max(max(left.y, left.z), max(right.x, right.w));
    float min_y = min(min(left.y, left.z), min(right.x, right.w));
    float final_y = clamp(constants.edge_sharpness * (a.y / a.x), min_y, max_y);
    // Smooths high contrast input.
    float delta_y = clamp(final_y - center, -23.0 / 255.0, 23.0 / 255.0);
    color = clamp(color + delta_y, 0.0, 1.0);
  }
  color_out = vec4(color, 1.0);
}
