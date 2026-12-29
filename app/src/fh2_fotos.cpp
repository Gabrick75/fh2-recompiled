// fh2 - the photo mode's photos, out of the save.
//
// The game keeps each photo in its save content "photo" (photo:\PHOTO<n>\image@<date><player>), a JPEG it encrypts, so
// no gallery can show it. When the game creates that file (the player chose where to save the photo), the picture it
// was made from is also written as a normal image: on Android a JPEG in Pictures/Forza Horizon 2, through MediaStore
// (GamePhotos.java), so the gallery shows it at once; on the PC a PNG in fotos/ next to the executable.

#include "fh2_fotos.h"

#include <rex/cvar.h>
#include <rex/filesystem.h>
#include <rex/kernel/xboxkrnl/io.h>
#include <rex/logging.h>
#include <rex/ui/presenter.h>

#include <ctime>
#include <filesystem>
#include <mutex>
#include <string>
#include <string_view>
#include <thread>
#include <utility>

#include "fh2_captura.h"

REXCVAR_DEFINE_BOOL(fh2_fotos_exportar, true, "FH2",
                    "Photos saved in the game's photo mode are also written as normal images (Android: the gallery, "
                    "Pictures/Forza Horizon 2; PC: fotos/ next to the executable)");

#if defined(__ANDROID__)
// android_photos.cpp: true if Java accepted it.
extern "C" bool fh2_android_save_photo(const uint8_t* rgba, uint32_t width, uint32_t height, const char* name);
#endif

namespace fh2::fotos {
namespace {

struct Foto {
  std::vector<uint8_t> rgba;
  uint32_t ancho = 0;
  uint32_t alto = 0;
};

std::mutex g_mutex;
Foto g_foto;  // the last one taken, not saved yet

void Exportar(Foto foto, std::string nombre) {
#if defined(__ANDROID__)
  const bool bien = fh2_android_save_photo(foto.rgba.data(), foto.ancho, foto.alto, nombre.c_str());
#else
  rex::ui::RawImage imagen;
  imagen.width = foto.ancho;
  imagen.height = foto.alto;
  imagen.stride = size_t(foto.ancho) * 4;
  imagen.data = std::move(foto.rgba);
  nombre = (rex::filesystem::GetExecutableFolder() / "fotos" / (nombre + ".png")).string();
  const bool bien = captura::EscribirPng(imagen, nombre);
#endif
  if (bien) {
    REXLOG_INFO("[fotos] exportada {} ({}x{})", nombre, foto.ancho, foto.alto);
  } else {
    REXLOG_WARN("[fotos] no se pudo exportar {}", nombre);
  }
}

// Every file the game creates, on the thread that creates it.
void FicheroCreado(std::string_view ruta) {
  if (!ruta.starts_with("photo:") || ruta.find("\\image@") == std::string_view::npos) {
    return;
  }
  Foto foto;
  {
    std::lock_guard<std::mutex> cerrojo(g_mutex);
    foto = std::exchange(g_foto, {});
  }
  if (!REXCVAR_GET(fh2_fotos_exportar)) {
    return;
  }
  if (foto.rgba.empty()) {
    REXLOG_WARN("[fotos] {}: no hay imagen de esta foto que exportar", ruta);
    return;
  }
  const std::time_t ahora = std::time(nullptr);
  std::tm local{};
#if defined(_WIN32)
  localtime_s(&local, &ahora);
#else
  localtime_r(&ahora, &local);
#endif
  char nombre[32];
  std::strftime(nombre, sizeof(nombre), "FH2_%Y%m%d_%H%M%S", &local);
  std::thread(Exportar, std::move(foto), std::string(nombre)).detach();  // compressing takes a few frames
}

const bool g_observador_puesto = [] {
  rex::kernel::xboxkrnl::SetFileCreatedObserver(&FicheroCreado);
  return true;
}();

}  // namespace

void Tomada(std::vector<uint8_t> rgba, uint32_t ancho, uint32_t alto) {
  for (size_t i = 3; i < rgba.size(); i += 4) {
    rgba[i] = 0xFF;  // the game's alpha is not a transparency
  }
  std::lock_guard<std::mutex> cerrojo(g_mutex);
  g_foto = {std::move(rgba), ancho, alto};
}

}  // namespace fh2::fotos
