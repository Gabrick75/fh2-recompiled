/**
 * @file    nfsmw_hlsl.cpp
 * @brief   Minimal Xbox 360 shader translator to HLSL, for NFS Most Wanted
 *
 * Why XenosRecomp's main.cpp is not used
 *
 * The original does three things: translate to HLSL, compile to DXIL/SPIR-V with the
 * DXC API, and package the result with smol-v and zstd. Of those three, only the
 * first is needed here:
 *
 *  - smol-v and zstd are submodules that are not checked out, and they only compress
 *    the output.
 *  - The DXC API requires the library (dxcompiler), but the Vulkan SDK ships the
 *    dxc.exe executable, which does exactly the same from the command line.
 *
 * So this translates to HLSL and nothing more. dxc.exe does the step to SPIR-V.
 *
 * The other difference, and the important one
 *
 * XenosRecomp assumes the shader container carries the signature 0x102A1100, which is
 * Sonic Unleashed's (2008). NFS Most Wanted is from 2005 and uses 0x102A0E00: an
 * earlier version of Microsoft's shader compiler. nfsmw_contenedor.h normalizes the
 * 2005 tables and validates the control flow.
 *
 * Input
 *
 * Original containers extracted from ZZDATA0.BIN with nfsmw_buscar_contenedores. Old
 * console dumps lack the correct physical part; they are kept for regression and
 * rejected.
 *
 * Usage
 *   nfsmw_hlsl <input folder> <output folder> <shader_common.h>
 */

#include "XenosRecomp/shader_recompiler.h"
#include "nfsmw_contenedor.h"

#include <cstdio>
#include <filesystem>
#include <string>
#include <string_view>
#include <vector>
#include <cstring>

namespace {

std::vector<uint8_t> LeerTodo(const std::filesystem::path& ruta) {
  std::vector<uint8_t> datos;
  FILE* f = std::fopen(ruta.string().c_str(), "rb");
  if (!f) {
    return datos;
  }
  std::fseek(f, 0, SEEK_END);
  const long n = std::ftell(f);
  std::fseek(f, 0, SEEK_SET);
  if (n > 0) {
    datos.resize(static_cast<size_t>(n));
    if (std::fread(datos.data(), 1, datos.size(), f) != datos.size()) {
      datos.clear();
    }
  }
  std::fclose(f);
  return datos;
}

/*
 * The two known signatures: the 2008 one XenosRecomp expects and the 2005 one Most
 * Wanted uses. They are compared without the low byte, which belongs to the tool itself.
 */
bool FirmaValida(uint32_t flags_be) {
  const uint32_t flags = __builtin_bswap32(flags_be);
  const uint32_t v = flags & 0xFFFFFF00u;
  return v == 0x102A1100u || v == 0x102A0E00u;
}


}  // namespace

#if defined(FH2_RECOMP)
// Dirt on the cars (app/src/fh2_sujeira.cpp). The paint shaders read a mask of where dirt gathers and the amount,
// alphaDirtAmount.y, but on the Xbox 360 they barely show it. With 2 or more in it (2 + dirt from 0 to 1) they get a
// layer of mud here, over the finished colour; below 2 they draw as before. The renderer knows a library with the
// layer by fh2Hash's 0.1031 (kFh2MarcaBarro in nfsmw_nativo_shaders.cpp). Returns whether the shader is one of them.
// Some cars join their two sides in a narrow band down the middle of the bumpers, where the coordinates run through half
// the texture: mask and noise become stripes there. The band is known by coordinates that change far more in one
// direction of the screen than in the other, and gets one even value for its height on the car, without noise:
// between the mask's mean and its least there, as the wheel arches, the dirtiest part, are far from the band.
// The game takes shine away by the same mask, so it is corrected where it is read.
constexpr const char* kDirtFunctions = R"(
float fh2DirtLevel(float y) { return y >= 2.0 ? y - 2.0 : y; }
float fh2Hash(float2 p) { p = frac(p * float2(0.1031, 0.1030)); p += dot(p, p.yx + 33.33); return frac((p.x + p.y) * p.x); }
float fh2Noise(float2 p)
{
	float2 i = floor(p), f = p - i;
	f = f * f * (3.0 - 2.0 * f);
	return lerp(lerp(fh2Hash(i), fh2Hash(i + float2(1, 0)), f.x), lerp(fh2Hash(i + float2(0, 1)), fh2Hash(i + 1.0), f.x), f.y);
}
float fh2MaskSeam(float2 uv, inout float mask)
{
	float2 dx = ddx(uv * float2(4.0, 1.0)), dy = ddy(uv * float2(4.0, 1.0));
	float stretch = (dot(dx, dx) + dot(dy, dy)) / max(abs(dx.x * dy.y - dx.y * dy.x), 1e-12);
	float seam = smoothstep(10.0, 25.0, stretch);
	[branch] if (seam > 0.0)
	{
		Texture2D<float4> image = g_Texture2DDescriptorHeap[DirtMaskSampler_Texture2DDescriptorIndex];
		float mean = 0.0, least = 1.0;
		for (int i = 0; i < 8; ++i)
		{
			float value = image.SampleLevel(g_SamplerDescriptorHeap[DirtMaskSampler_SamplerDescriptorIndex], float2((i + 0.5) / 8.0, uv.y), 3.0).x;
			mean += value / 8.0;
			least = min(least, value);
		}
		mask = lerp(mask, (mean + least) * 0.5 * DirtMaskSampler_ExpAjuste, seam);
	}
	return seam;
}
)";
// The output is the square root of the light. The mud takes the light already on the car and the sun as the paint gets it,
// by TEXCOORD2.w and the shadow mask (fh2Shade), or it would shine in tunnels. Without the sun it takes some of the light
// around, TEXCOORD5, or a black car's mud would not be seen in the shade. The mask's texture is four times wider than
// tall on the car.
// The mask alone leaves the bonnet and most of the doors clean. Its vertical coordinate is the height on the car, 0.25 at
// the roof, 0.5 at the bonnet, 0.75 at the sills, and TEXCOORD1 the surface's direction in the world: below the roof,
// what looks up gets a layer, and what looks to the side gets one that grows downwards.
constexpr const char* kDirtLayer = R"(
	[branch] if (alphaDirtAmount.y >= 2.0)
	{
		float3 fh2Lin = oC0.xyz * oC0.xyz;
		float fh2Luma = dot(fh2Lin, float3(0.299, 0.587, 0.114));
		float2 fh2P = fh2DirtUv * float2(4.0, 1.0);
		float fh2N = lerp(fh2Noise(fh2P * 38.0) * 0.55 + fh2Noise(fh2P * 150.0) * 0.45, 0.5, fh2Seam);
		float fh2Up = smoothstep(0.45, 0.85, iTexCoord1.y * rsqrt(max(dot(iTexCoord1.xyz, iTexCoord1.xyz), 1e-12)));
		float fh2Body = lerp(lerp(0.40, 0.80, smoothstep(0.40, 0.75, fh2DirtUv.y)), 0.75, fh2Up) * smoothstep(0.28, 0.42, fh2DirtUv.y)
			* lerp(0.55 + 0.9 * fh2Noise(fh2P * 9.0), 1.0, fh2Seam);
		float fh2Cover = saturate(fh2DirtMask * 1.35 + 0.12 + fh2Body) * saturate(alphaDirtAmount.y - 2.0);
		float fh2Dirt = saturate(fh2Cover * (0.35 + 1.3 * fh2N)) * 0.94;
		float3 fh2Mud = float3(0.40, 0.30, 0.19) * (0.75 + 0.5 * fh2N) * (lerp(FH2_AMBIENT * 0.25, FH2_SUN * 0.17, fh2Shade) + fh2Luma * 0.75);
		oC0.xyz = sqrt(lerp(fh2Lin, fh2Mud, fh2Dirt));
	}
	)";

bool AddDirt(std::string& hlsl) {
  constexpr std::string_view kAmount = "alphaDirtAmount.y", kFetch = " = (tfetch2D(DirtMaskSampler_",
                             kSampler = "DirtMaskSampler_SamplerDescriptorIndex, ",
                             kEnd = "[branch] if (g_SpecConstants() & SPEC_CONSTANT_ALPHA_TEST)";
  const size_t main = hlsl.find("void main(");
  if (main == std::string::npos || hlsl.find(kAmount, main) == std::string::npos) {
    return false;
  }
  std::string body = hlsl.substr(main);
  // "<indent>r6.xyzw = (tfetch2D(ShadowMaskSamp_...).zwyx;": the shadow is the texture's x.
  bool shadow = false;
  if (const size_t mask = body.find(" = (tfetch2D(ShadowMaskSamp_"); mask != std::string::npos) {
    const size_t mask_end = body.find('\n', mask), dot = body.rfind('.', mask), name = body.rfind('\t', mask) + 1;
    const size_t swizzle = body.rfind('.', mask_end) + 1, x = body.find('x', swizzle);
    if (x < mask_end && dot > name && dot + 1 + x - swizzle < mask) {
      body.insert(mask_end + 1, "\tfh2Shade = saturate(iTexCoord2.w) * saturate(" + body.substr(name, dot - name) + "." +
                                    body[dot + 1 + x - swizzle] + ");\n");
      shadow = true;
    }
  }
  const size_t fetch = body.find(kFetch), open = body.find('{'), end = body.rfind(kEnd);
  if (fetch == std::string::npos || open == std::string::npos || end == std::string::npos) {
    return false;
  }
  // "<indent>r1.w = (tfetch2D(DirtMaskSampler_..., DirtMaskSampler_SamplerDescriptorIndex, r0.zw, ...).x;"
  const size_t line = body.rfind('\n', fetch) + 1, line_end = body.find('\n', fetch) + 1;
  const size_t first = body.find_first_not_of('\t', line), uv = body.find(kSampler, fetch) + kSampler.size();
  const std::string indent = body.substr(line, first - line), target = body.substr(first, fetch - first),
                    coordinates = body.substr(uv, body.find(',', uv) - uv);
  // From the end to the start, so that the positions stay good.
  body.insert(end, std::string_view(kDirtLayer).substr(1));
  body.insert(line_end, indent + "fh2DirtMask = " + target + ";\n" + indent +
                            "[branch] if (alphaDirtAmount.y >= 2.0) { fh2Seam = fh2MaskSeam(fh2DirtUv, fh2DirtMask); " + target +
                            " = fh2DirtMask; }\n");
  body.insert(line, indent + "fh2DirtUv = " + coordinates + ";\n");
  body.insert(open + 1, "\n\tfloat fh2DirtMask = 0.0, fh2Seam = 0.0, fh2Shade = 0.0;\n\tfloat2 fh2DirtUv = 0.0;");
  for (size_t at = open; (at = body.find(kAmount, at)) != std::string::npos;) {
    if (body.compare(at + kAmount.size(), 5, " >= 2") == 0 || body.compare(at + kAmount.size(), 6, " - 2.0") == 0) {
      at += kAmount.size();  // the layer's own
      continue;
    }
    const std::string level = "fh2DirtLevel(" + std::string(kAmount) + ")";
    body.replace(at, kAmount.size(), level);
    at += level.size();
  }
  const bool sun = shadow && hlsl.find("#define shDirectionalColour ") != std::string::npos;
  // Three of them have a direction in TEXCOORD5 instead.
  const bool ambient = hlsl.find("float4 r5 = iTexCoord5;", main) == std::string::npos;
  hlsl = hlsl.substr(0, main) + "#define FH2_SUN " + (sun ? "shDirectionalColour.xyz" : "0.0") + "\n#define FH2_AMBIENT " +
         (ambient ? "max(iTexCoord5.xyz, 0.0)" : "fh2Luma") + kDirtFunctions + body;
  return true;
}
#endif

int main(int argc, char** argv) try {
  if (argc < 4) {
    std::printf("uso: nfsmw_hlsl <entrada> <salida> <shader_common.h>\n");
    return 1;
  }
  const std::filesystem::path entrada = argv[1];
  const std::filesystem::path salida = argv[2];

  const std::vector<uint8_t> comun = LeerTodo(argv[3]);
  if (comun.empty()) {
    std::printf("no pude leer %s\n", argv[3]);
    return 1;
  }
  const std::string_view include(reinterpret_cast<const char*>(comun.data()), comun.size());

  std::error_code ec;
  if (std::filesystem::exists(salida) && !std::filesystem::is_empty(salida)) {
    std::fprintf(stderr, "la salida debe estar vacia para no mezclar resultados anteriores\n");
    return 1;
  }
  std::filesystem::create_directories(salida, ec);
  if (ec) throw std::runtime_error("no se pudo crear la carpeta de salida");

  size_t total = 0, ok = 0, saltados = 0;
#if defined(FH2_RECOMP)
  size_t con_barro = 0;
#endif
  for (const auto& e : std::filesystem::directory_iterator(entrada)) {
    if (!e.is_regular_file() || e.path().extension() != ".bin") {
      continue;
    }
    const std::vector<uint8_t> datos = LeerTodo(e.path());
    ++total;
    if (datos.size() < 24) {
      std::printf("  %s: archivo ilegible o cabecera truncada\n", e.path().filename().string().c_str());
      ++saltados;
      continue;
    }

    uint32_t flags_be = 0;
    std::memcpy(&flags_be, datos.data(), 4);
    if (!FirmaValida(flags_be)) {
      std::printf("  %-20s firma desconocida 0x%08X\n", e.path().filename().string().c_str(),
                  __builtin_bswap32(flags_be));
      ++saltados;
      continue;
    }

    /* The 2005 one is converted to the 2008 form before translating. */
    const bool es2005 = (__builtin_bswap32(flags_be) & 0xFFFFFF00u) == 0x102A0E00u;
    nfsmw::Flujo flujo;
    std::vector<uint8_t> conv;
    try {
      conv = es2005 ? nfsmw::Convertir2005(datos, flujo) : datos;
    } catch (const std::exception& error) {
      std::printf("  %s: %s\n", e.path().filename().string().c_str(), error.what());
      ++saltados;
      continue;
    }
    if (conv.empty()) {
      std::printf("  %-20s no pude convertir el contenedor\n", e.path().filename().string().c_str());
      ++saltados;
      continue;
    }

    std::printf("  %s: CF %u bytes, %u instrucciones\n", e.path().filename().string().c_str(), flujo.bytes, flujo.instrucciones);
    std::fflush(stdout);
    ShaderRecompiler recompilador;
    try {
      recompilador.recompile(conv.data(), include);
    } catch (const std::exception& error) {
      std::printf("  %s: traduccion rechazada: %s\n", e.path().filename().string().c_str(), error.what());
      ++saltados;
      continue;
    }
    if (recompilador.out.empty()) {
      std::printf("  %-20s no produjo nada\n", e.path().filename().string().c_str());
      ++saltados;
      continue;
    }

#if defined(FH2_RECOMP)
    con_barro += AddDirt(recompilador.out);
#endif

    auto destino = salida / e.path().filename();
    destino.replace_extension(".hlsl");
    FILE* f = std::fopen(destino.string().c_str(), "wb");
    if (f) {
      const bool completo = std::fwrite(recompilador.out.data(), 1, recompilador.out.size(), f) == recompilador.out.size();
      const bool cerrado = std::fclose(f) == 0;
      if (completo && cerrado) ++ok;
      else ++saltados;
    } else {
      ++saltados;
    }
  }

  std::printf("\n%zu shaders: %zu traducidos, %zu saltados\n", total, ok, saltados);
#if defined(FH2_RECOMP)
  std::printf("%zu with the dirt layer\n", con_barro);
#endif
  return total > 0 && ok == total ? 0 : 2;
} catch (const std::exception& error) {
  std::fprintf(stderr, "error: %s\n", error.what());
  return 1;
}
