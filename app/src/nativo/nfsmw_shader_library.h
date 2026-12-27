#pragma once

#include <cstdint>
#include <filesystem>
#include <span>
#include <vector>

namespace nfsmw::native {

// The original container also identifies constants and interface. The physical
// code alone is not enough. It is looked up before the driver creates its object.
struct Shader {
  std::vector<uint8_t> original;
  std::vector<uint32_t> spirv;
  uint64_t huella = 0;
  bool vertices = false;
};

class BibliotecaShaders {
 public:
  // Transactional load: an invalid file does not replace the library.
  // Pointers returned by Buscar last until the next successful load.
  void Cargar(std::span<const uint8_t> archivo);
  void Cargar(const std::filesystem::path& archivo);
  const Shader* Buscar(std::span<const uint8_t> original) const;
  const std::vector<Shader>& shaders() const { return shaders_; }
  // For fixes applied right after loading. Words may be replaced, never added or removed: pointers returned by
  // Buscar and the sizes stay valid.
  std::vector<Shader>& shaders_editables() { return shaders_; }
  // The version it was packed with (EmpaquetarShaders), 0 in libraries from before there was one.
  uint32_t version() const { return shaders_.empty() ? 0 : shaders_[0].spirv[2] & 0xFFFF; }

 private:
  std::vector<Shader> shaders_;
};

// Versioned local format, little-endian, with integrity checks.
// It contains private data derived from the game; it is not embedded in the executable.
// `version` (16 bits: 501 for 0.5.1) goes in the SPIR-V headers, in the low half of the generator word, which is the
// generator's own version and DXC leaves at 0. A field of the file's own would make the apps up to 0.5.0 reject it.
std::vector<uint8_t> EmpaquetarShaders(std::vector<Shader> shaders, uint32_t version);

}  // namespace nfsmw::native
