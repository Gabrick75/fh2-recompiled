cmake_minimum_required(VERSION 3.22)
project(zerofg VERSION 1.3.0 LANGUAGES CXX)

# ZeroFG: a Vulkan frame generation engine. This builds the static library
# `zerofg` (and the alias `zerofg::zerofg`).
#
# Needs at configure/build time:
#   - the Vulkan headers: ZEROFG_VULKAN_HEADERS_DIR, or a Vulkan SDK that
#     find_package(Vulkan) can locate;
#   - for the shaders, nothing more: a release ships them compiled
#     (shaders/prebuilt). With Python 3, glslangValidator and spirv-opt (the
#     Vulkan SDK: set VULKAN_SDK, or have both on PATH) they are compiled from
#     shaders/ instead. ZEROFG_PREBUILT_SHADERS picks one: AUTO (the
#     default: compile when the tools are there), ON, OFF.
# Nothing links against a Vulkan loader: ZeroFG resolves every entry point
# through the vkGetInstanceProcAddr the host passes in.
#
# Changing a shader: build the target zerofg_update_prebuilt_shaders (with the
# tools) and commit shaders/prebuilt with the change; zerofg_check_prebuilt_shaders
# fails while the shipped SPIR-V differs from the sources.

set(ZEROFG_VULKAN_HEADERS_DIR "" CACHE PATH
    "Directory holding vulkan/vulkan.h (empty: find_package(Vulkan))")
set(ZEROFG_PREBUILT_SHADERS "AUTO" CACHE STRING
    "Use the shipped SPIR-V in shaders/prebuilt: AUTO, ON or OFF")
set_property(CACHE ZEROFG_PREBUILT_SHADERS PROPERTY STRINGS AUTO ON OFF)

find_package(Python3 COMPONENTS Interpreter)
find_program(ZEROFG_GLSLANG_VALIDATOR glslangValidator
             HINTS "$ENV{VULKAN_SDK}/Bin" "$ENV{VULKAN_SDK}/bin")
find_program(ZEROFG_SPIRV_OPT spirv-opt
             HINTS "$ENV{VULKAN_SDK}/Bin" "$ENV{VULKAN_SDK}/bin")
if(Python3_Interpreter_FOUND AND ZEROFG_GLSLANG_VALIDATOR AND ZEROFG_SPIRV_OPT)
  set(_zerofg_shader_tools TRUE)
else()
  set(_zerofg_shader_tools FALSE)
endif()
if(ZEROFG_PREBUILT_SHADERS STREQUAL "AUTO")
  if(_zerofg_shader_tools)
    set(_zerofg_prebuilt FALSE)
  else()
    set(_zerofg_prebuilt TRUE)
  endif()
elseif(ZEROFG_PREBUILT_SHADERS)
  set(_zerofg_prebuilt TRUE)
else()
  if(NOT _zerofg_shader_tools)
    message(FATAL_ERROR "ZEROFG_PREBUILT_SHADERS is OFF, but Python 3, "
            "glslangValidator or spirv-opt is missing")
  endif()
  set(_zerofg_prebuilt FALSE)
endif()
if(_zerofg_prebuilt)
  message(STATUS "ZeroFG: shipped SPIR-V (shaders/prebuilt)")
else()
  message(STATUS "ZeroFG: shaders compiled from shaders/")
endif()

if(ZEROFG_VULKAN_HEADERS_DIR)
  set(_zerofg_vulkan_include "${ZEROFG_VULKAN_HEADERS_DIR}")
else()
  find_package(Vulkan REQUIRED)
  set(_zerofg_vulkan_include "${Vulkan_INCLUDE_DIRS}")
endif()

set(_zerofg_shader_compiler
    "${CMAKE_CURRENT_SOURCE_DIR}/tools/compile_vulkan13_shader.py")
set(_zerofg_shader_prebuilt_dir "${CMAKE_CURRENT_SOURCE_DIR}/shaders/prebuilt/rc3")
if(_zerofg_prebuilt)
  set(_zerofg_shader_output_dir "${_zerofg_shader_prebuilt_dir}")
else()
  set(_zerofg_shader_output_dir "${CMAKE_CURRENT_BINARY_DIR}/generated/rc3")
endif()
set(_zerofg_shader_headers)


# Every shader is compiled from shaders/<subdir> with the include it shares with its engine; the compiled headers all go to one
# directory (shaders/prebuilt/rc3 when shipped; the name is historical).
function(zerofg_compile_shader_in subdir common output_name source_name symbol)
  set(_dir "${CMAKE_CURRENT_SOURCE_DIR}/shaders/${subdir}")
  set(_output "${_zerofg_shader_output_dir}/${output_name}.h")
  if(_zerofg_prebuilt)
    if(NOT EXISTS "${_output}")
      message(FATAL_ERROR "ZeroFG: ${_output} is missing; build "
              "zerofg_update_prebuilt_shaders with the shader tools")
    endif()
    set(_zerofg_shader_headers ${_zerofg_shader_headers} "${_output}"
        PARENT_SCOPE)
    return()
  endif()
  add_custom_command(
    OUTPUT "${_output}"
    COMMAND "${CMAKE_COMMAND}" -E env
            "ZEROFG_GLSLANG_VALIDATOR=${ZEROFG_GLSLANG_VALIDATOR}"
            "ZEROFG_SPIRV_OPT=${ZEROFG_SPIRV_OPT}"
            "${Python3_EXECUTABLE}" "${_zerofg_shader_compiler}"
            "${_dir}/${source_name}" "${_output}" "${symbol}" ${ARGN}
    DEPENDS "${_dir}/${source_name}" "${_dir}/${common}" "${_zerofg_shader_compiler}"
            "${ZEROFG_GLSLANG_VALIDATOR}" "${ZEROFG_SPIRV_OPT}"
    VERBATIM
    COMMENT "Compiling ZeroFG shader ${output_name} for Vulkan 1.3")
  set(_zerofg_shader_headers ${_zerofg_shader_headers} "${_output}"
      PARENT_SCOPE)
endfunction()

zerofg_compile_shader_in(rc3 crop.comp rc3_crop crop.comp zerofg_rc3_crop_spv)
# Lab (2026-12-09): ZEROFG_DF_PROP 1-3 (and ZEROFG_DF_PROP_R) add propagation starts to the quad patch search (shaders/df/df_patch_q.comp).
set(_zerofg_prop)
if(DEFINED ZEROFG_DF_PROP)
  list(APPEND _zerofg_prop "-DZFG_DF_PROP=${ZEROFG_DF_PROP}")
  if(DEFINED ZEROFG_DF_PROP_R)
    list(APPEND _zerofg_prop "-DZFG_DF_PROP_R=${ZEROFG_DF_PROP_R}")
  endif()
  foreach(_v MINREL MAXREL SKIP BIAS)
    if(DEFINED ZEROFG_DF_PROP_${_v})
      list(APPEND _zerofg_prop "-DZFG_DF_PROP_${_v}=${ZEROFG_DF_PROP_${_v}}")
    endif()
  endforeach()
endif()
# Lab (2026-12-10): ZEROFG_DF_CLIST_COUNT, the final pass counts its doubts per 8 x 8 quadrant (a byte each in the tile word) and the cleanup's list keeps a tile only where a
# 2 x 2 group of blocks its 9 x 9 windows can lie in holds 25 or more (the picture's border tiles keep the cross). Same picture, fewer tiles.
option(ZEROFG_DF_CLIST_COUNT "1.3 Clean S.C.O.U.T.: the cleanup list by packed quadrant counts (same picture, fewer tiles)" ON)
set(_zerofg_cc)
if(ZEROFG_DF_CLIST_COUNT)
  set(_zerofg_cc "-DZFG_DF_CLIST_COUNT=1")
endif()
foreach(_df down up patch_sg patch_wg patch_q dense clist cut cam halo)
  zerofg_compile_shader_in(df df_common.glsl df_${_df} df_${_df}.comp zerofg_df_${_df}_spv ${_zerofg_prop} ${_zerofg_cc})
endforeach()
# MFG: the phase forms are their own SPIR-V (ZFG_PHASE), so the middle's stays byte for byte what x2 has always run.
# Lab only (2026-12-09, the bubble): ZEROFG_DF_FLOW_OUT 1-4 makes the phase form write a motion as the picture (0.5 + v / 256 in R and G):
# 1 F01 as read at the output pixel, 2 F10, 3 the phase motion. Needs ZEROFG_PREBUILT_SHADERS=OFF.
set(ZEROFG_DF_FLOW_OUT "0" CACHE STRING "Lab: the phase form writes a motion as the picture (0 product)")
set(ZEROFG_DF_EDGE_CAND "0" CACHE STRING "Lab: the final pass's edge candidates (0 product, 1 motions 16/32/48 px away compete, 2 the same at motion edges only, ZEROFG_DF_EDGE_GATE px)")
set(_zerofg_flow_out ${_zerofg_cc})
if(NOT ZEROFG_DF_EDGE_CAND STREQUAL "0")
  list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_CAND=${ZEROFG_DF_EDGE_CAND}")
  if(DEFINED ZEROFG_DF_EDGE_SET)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_SET=${ZEROFG_DF_EDGE_SET}")
  endif()
  if(DEFINED ZEROFG_DF_ALT_STEP)
    list(APPEND _zerofg_flow_out "-DZFG_DF_ALT_STEP=${ZEROFG_DF_ALT_STEP}")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_RADII)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_RADII=${ZEROFG_DF_EDGE_RADII}")
  endif()
  if(ZEROFG_DF_EDGE_NOTEST)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_NOTEST=1")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_SUPPORT)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_SUPPORT=${ZEROFG_DF_EDGE_SUPPORT}")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_GATE)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_GATE=${ZEROFG_DF_EDGE_GATE}")
  endif()
  if(DEFINED ZEROFG_DF_ALT_SLIM)
    list(APPEND _zerofg_flow_out "-DZFG_DF_ALT_SLIM=${ZEROFG_DF_ALT_SLIM}")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_DIS)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_DIS=${ZEROFG_DF_EDGE_DIS}")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_CONFIRM)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_CONFIRM=${ZEROFG_DF_EDGE_CONFIRM}")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_WITNESS)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_WITNESS=${ZEROFG_DF_EDGE_WITNESS}")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_RATIO)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_RATIO=${ZEROFG_DF_EDGE_RATIO}")
  endif()
  if(DEFINED ZEROFG_DF_EDGE_TAPS)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_TAPS=${ZEROFG_DF_EDGE_TAPS}")
  endif()
  if(ZEROFG_DF_EDGE_NOFLOW)
    list(APPEND _zerofg_flow_out "-DZFG_DF_EDGE_NOFLOW=1")
  endif()
  if(ZEROFG_DF_ALT_PATCH)
    list(APPEND _zerofg_flow_out "-DZFG_DF_ALT_PATCH=1")
  endif()
endif()
if(DEFINED ZEROFG_DF_OCC)
  list(APPEND _zerofg_flow_out "-DZFG_DF_OCC=${ZEROFG_DF_OCC}")
  if(DEFINED ZEROFG_DF_OCC_FLOOR)
    list(APPEND _zerofg_flow_out "-DZFG_DF_OCC_FLOOR=${ZEROFG_DF_OCC_FLOOR}")
  endif()
endif()
if(NOT ZEROFG_DF_FLOW_OUT STREQUAL "0")
  list(APPEND _zerofg_flow_out "-DZFG_DF_FLOW_OUT=${ZEROFG_DF_FLOW_OUT}")
endif()
# Lab (2026-12-10, the disocclusion strip): ZEROFG_DF_SIDE_CF 1 the final pass's blend is A's warped sample alone, 2 B's alone (splats
# and the cleanup unchanged): the arms of a side oracle by true visibility on the synthetic scenes.
if(DEFINED ZEROFG_DF_SIDE_CF)
  list(APPEND _zerofg_flow_out "-DZFG_DF_SIDE_CF=${ZEROFG_DF_SIDE_CF}")
endif()
# EDGE_CAND 6: the background's alternative motion once per flow texel (shaders/df/df_alt.comp, its own pass) for the final pass's test.
if(ZEROFG_DF_EDGE_CAND STREQUAL "6")
  zerofg_compile_shader_in(df df_common.glsl df_alt df_alt.comp zerofg_df_alt_spv ${_zerofg_flow_out})
endif()
function(zerofg_compile_outputs suffix)
  set(_format -DZFG_DF_IMAGE_OUT=1 ${ARGN})
  zerofg_compile_shader_in(df df_common.glsl df_final${suffix} df_final.comp
    zerofg_df_final${suffix}_spv ${_format} ${_zerofg_flow_out})
  zerofg_compile_shader_in(df df_common.glsl df_final_phase${suffix} df_final.comp
    zerofg_df_final_phase${suffix}_spv ${_format} -DZFG_PHASE=1 ${_zerofg_flow_out})
  zerofg_compile_shader_in(df df_common.glsl df_clean_t${suffix} df_clean_t.comp
    zerofg_df_clean_t${suffix}_spv ${_format})
  set(_zerofg_shader_headers ${_zerofg_shader_headers} PARENT_SCOPE)
endfunction()
zerofg_compile_outputs("")
zerofg_compile_shader_in(df df_common.glsl df_patch_q8 df_patch_q.comp zerofg_df_patch_q8_spv -DZFG_DF_LANES=8 ${_zerofg_prop})
# The HUD layer (src/hud/hud_layer.cc), for hosts that give HUD planes: three self-contained passes around the engine.
foreach(_hud occupancy prep compose)
  zerofg_compile_shader_in(hud hud_common.glsl hud_${_hud} hud_${_hud}.comp zerofg_hud_${_hud}_spv)
endforeach()

# Maintain both shipped formats, but only build the selected ones for the library.
option(ZEROFG_DF_DIRECT_RGBA8 "ReallyZero: write storage-capable RGBA8 outputs directly (changes rounding)" OFF)
set(_zerofg_library_headers ${_zerofg_shader_headers})
if(ZEROFG_DF_DIRECT_RGBA8 OR NOT _zerofg_prebuilt)
  zerofg_compile_outputs(_rgba8 -DZFG_DF_RGBA8=1)
  if(ZEROFG_DF_DIRECT_RGBA8)
    set(_zerofg_library_headers ${_zerofg_shader_headers})
  endif()
endif()

if(NOT _zerofg_prebuilt)
  set_source_files_properties(${_zerofg_shader_headers} PROPERTIES GENERATED TRUE)
  # The maintainer's pair: copy the SPIR-V just compiled into shaders/prebuilt,
  # and fail while what is shipped there differs from it.
  add_custom_target(zerofg_update_prebuilt_shaders
    COMMAND "${CMAKE_COMMAND}" -E make_directory "${_zerofg_shader_prebuilt_dir}"
    COMMAND "${CMAKE_COMMAND}" -E copy_if_different ${_zerofg_shader_headers}
            "${_zerofg_shader_prebuilt_dir}"
    DEPENDS ${_zerofg_shader_headers}
    COMMENT "Updating ZeroFG's shipped SPIR-V in shaders/prebuilt/rc3"
    VERBATIM)
  add_custom_target(zerofg_check_prebuilt_shaders
    COMMAND "${Python3_EXECUTABLE}" "${CMAKE_CURRENT_SOURCE_DIR}/tools/check_prebuilt_shaders.py"
            "${_zerofg_shader_prebuilt_dir}" ${_zerofg_shader_headers}
    DEPENDS ${_zerofg_shader_headers}
    COMMENT "Checking ZeroFG's shipped SPIR-V against the shader sources"
    VERBATIM)
endif()

add_library(zerofg STATIC
  src/zerofg.cc
  src/df/df_context.cc
  src/hud/hud_layer.cc
  ${_zerofg_library_headers}
)
add_library(zerofg::zerofg ALIAS zerofg)
if(ZEROFG_DF_DIRECT_RGBA8)
  target_compile_definitions(zerofg PRIVATE ZFG_DF_DIRECT_RGBA8=1)
endif()
if(DEFINED ZEROFG_DF_DENSE_K)
  target_compile_definitions(zerofg PRIVATE ZFG_DF_DENSE_K=${ZEROFG_DF_DENSE_K})
endif()
if(DEFINED ZEROFG_DF_PRODUCT_DROP)
  target_compile_definitions(zerofg PRIVATE ZFG_DF_PRODUCT_DROP=${ZEROFG_DF_PRODUCT_DROP})
endif()
if(ZEROFG_DF_EDGE_CAND STREQUAL "6")
  target_compile_definitions(zerofg PRIVATE ZFG_DF_ALT_PASS=1)
  if(ZEROFG_DF_ALT_PATCH)
    target_compile_definitions(zerofg PRIVATE ZFG_DF_ALT_PATCH=1)
  endif()
  if(DEFINED ZEROFG_DF_ALT_STEP)
    target_compile_definitions(zerofg PRIVATE ZFG_DF_ALT_STEP=${ZEROFG_DF_ALT_STEP})
  endif()
endif()

target_include_directories(zerofg
  PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}/include
    ${_zerofg_vulkan_include}
  PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/src
    ${_zerofg_shader_output_dir}
)
target_compile_features(zerofg PUBLIC cxx_std_20)
