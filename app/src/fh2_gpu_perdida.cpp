#include "fh2_gpu_perdida.h"

#include <atomic>
#include <chrono>
#include <cstdlib>
#include <thread>

#include <rex/cvar.h>
#include <rex/logging.h>
#include <rex/platform.h>
#if !REX_PLATFORM_ANDROID
#include <rex/system.h>
#endif

REXCVAR_DEFINE_INT32(fh2_teste_gpu_perdida_s, 0, "FH2",
                     "Test: pretend the video driver lost the GPU this many seconds after the first submission "
                     "(0 = off), to see the notice");

#if REX_PLATFORM_ANDROID
// android_gpu_perdida.cpp: the notice in Java (GpuLoss).
extern "C" void fh2_android_gpu_lost();
#endif

namespace {

constexpr int32_t kVkErrorDeviceLost = -4;

std::atomic<bool> g_avisado{false};

bool PruebaVencida() {
  const int32_t segundos = REXCVAR_GET(fh2_teste_gpu_perdida_s);
  if (segundos <= 0) return false;
  static const auto inicio = std::chrono::steady_clock::now();
  return std::chrono::steady_clock::now() - inicio >= std::chrono::seconds(segundos);
}

}  // namespace

void Fh2AvisarGpuPerdida(const char* donde) {
  if (g_avisado.exchange(true)) return;
  REXLOG_ERROR("[fh2 nativo] GPU PERDIDA (VK_ERROR_DEVICE_LOST) en {}: el driver de video fallo; se deja de dibujar y "
               "se avisa al jugador",
               donde);
  rex::FlushLogging();
#if REX_PLATFORM_ANDROID
  fh2_android_gpu_lost();
#else
  rex::ShowSimpleMessageBox(rex::SimpleMessageBoxType::Error,
                            "The video driver stopped responding and the game cannot continue.\n\n"
                            "Update or change the video driver, or lower the graphics options, and open the game again.");
  std::_Exit(EXIT_FAILURE);
#endif
}

void Fh2ComprobarGpu(int32_t resultado_vulkan, const char* donde) {
  if (resultado_vulkan != kVkErrorDeviceLost && !PruebaVencida()) return;
  Fh2AvisarGpuPerdida(donde);
  // Stopped here on purpose: the player closes the game from the notice.
  for (;;) std::this_thread::sleep_for(std::chrono::seconds(1));
}
