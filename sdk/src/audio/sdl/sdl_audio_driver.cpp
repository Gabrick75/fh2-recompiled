/**
 ******************************************************************************
 * Xenia : Xbox 360 Emulator Research Project                                 *
 ******************************************************************************
 * Copyright 2020 Ben Vanik. All rights reserved.                             *
 * Released under the BSD license - see LICENSE in the root for more details. *
 ******************************************************************************
 *
 * @modified    Tom Clay, 2026 - Adapted for ReXGlue runtime
 */

#include <algorithm>
#include <array>
#include <chrono>
#include <cmath>
#include <cstring>
#include <fstream>
#include <thread>
#include <string>
#include <vector>

#include <rex/assert.h>
#include <rex/audio/conversion.h>
#include <rex/audio/downmix.h>
#include <rex/audio/flags.h>
#include <rex/audio/output_limiter.h>
#include <rex/audio/sdl/sdl_audio_driver.h>
#include <rex/cvar.h>
#include <rex/dbg.h>
#include <rex/filesystem.h>
#include <rex/logging.h>
#include <rex/perf/counter.h>
#include <rex/platform.h>
#include <SDL3/SDL.h>

#if REX_PLATFORM_ANDROID || REX_PLATFORM_GNU_LINUX
#include <pthread.h>
#endif

REXCVAR_DEFINE_BOOL(audio_mute, false, "Audio", "Mute audio output");
REXCVAR_DEFINE_INT32(audio_ganancia_pct, 100, "Audio",
                     "Volumen general de la salida en porcentaje (100 = sin cambio). Por encima de 100 puede "
                     "saturar en los momentos mas fuertes")
    .range(25, 300);
REXCVAR_DEFINE_INT32(audio_sdl_rafaga_tramas, 0, "Audio",
                     "Diagnostico: el driver SDL saca las tramas del juego de N en N, con N "
                     "liberaciones seguidas, como el driver de la Switch con buferes de 4 tramas; "
                     "0 o 1 = una a una, como siempre");
REXCVAR_DEFINE_BOOL(audio_sdl_bomba, REX_PLATFORM_ANDROID != 0, "Audio",
                    "Pedir audio a ritmo constante cada 5,333 ms, independiente de las rafagas del "
                    "dispositivo (por defecto en Android)");
// Android 32 (170 ms): the Moto G9 Play's output stops taking frames for a while and then takes them all at once,
// more than 12 (64 ms) in a burst: the pump stopped at a full reserve during the pause and the burst came out as
// silence, ~5 % of the blocks in a ~40 s cycle. The queue only fills after such a pause; otherwise it stays low,
// since the output takes slightly more than 187.5 frames per second.
REXCVAR_DEFINE_INT32(audio_sdl_bomba_cola, REX_PLATFORM_ANDROID ? 32 : 6, "Audio",
                     "Tramas de reserva de la bomba SDL (32 = 170 ms; necesita audio_sdl_bomba)")
    .range(2, 32);
// Android 2048 (42.7 ms). SDL's default is 20 ms, and its ring between its own thread and AAudio's callback holds
// two of those: a late SDL thread longer than ~20 ms already plays a gap. On the Moto G9 Play the SDL callbacks,
// 20 ms apart, had a 62-117 ms gap in every 10 s while the game's frames were all there.
REXCVAR_DEFINE_INT32(audio_sdl_tramas_dispositivo, REX_PLATFORM_ANDROID ? 2048 : 0, "Audio",
                     "Tramas por buffer del dispositivo SDL (SDL_HINT_AUDIO_DEVICE_SAMPLE_FRAMES); 0 = lo que "
                     "elija SDL (en Android 20 ms)")
    .range(0, 8192);
// Bluetooth on some phones takes the sound in bursts longer than SDL's ring (three device buffers, 128 ms): an
// Honor with an Adreno 830 asked for ~180 ms at a time, SDL had 128 and filled the rest with silence itself, so
// 20 % of the sound was gaps while the game's blocks were all there. The device then takes less than real time.
REXCVAR_DEFINE_BOOL(audio_sdl_vigilar_consumo, REX_PLATFORM_ANDROID != 0, "Audio",
                    "Reabrir la salida SDL con buferes mayores cuando toma menos audio que el tiempo real, "
                    "como con algunos auriculares Bluetooth (necesita audio_sdl_bomba)");
// S23 with Bluetooth headphones: Android's normal path holds ~297 ms of sound and SDL's three buffers up to 128 ms
// more; a game cannot delay its image to match, as a video player does. The low latency path to the same headphones
// is much shorter. Only for Bluetooth: on the phone's speaker it sounds poor on some devices.
REXCVAR_DEFINE_BOOL(audio_sdl_bluetooth_rapido, REX_PLATFORM_ANDROID != 0, "Audio",
                    "Con auriculares Bluetooth, usar la salida de baja latencia de Android y buferes pequenos");
REXCVAR_DEFINE_INT32(audio_sdl_tramas_bluetooth, 480, "Audio",
                     "Tramas por buffer del dispositivo SDL con Bluetooth (480 = 10 ms)")
    .range(96, 8192);
REXCVAR_DEFINE_INT32(audio_volcado_salida_s, 0, "Audio",
                     "Diagnostico: segundos de lo que el driver SDL entrega al dispositivo (con los "
                     "silencios por falta de tramas) que se guardan en audio_salida.wav; 0 = nada");
REXCVAR_DEFINE_INT32(audio_volcado_salida_desde_s, 0, "Audio",
                     "Diagnostico: segundos de salida SDL que se saltan antes del volcado");

namespace rex::audio::sdl {

namespace {

std::atomic<bool> g_salida_bluetooth{false};
// Blocks waiting for the device, sampled by the pump at each release: the reserve's part of the latency.
std::atomic<uint32_t> g_cola_min{UINT32_MAX};
std::atomic<uint64_t> g_cola_max{0};

// Diagnostic audio_volcado_salida_s and the silence report: only SDL's audio thread uses them.
struct VolcadoSalida {
  std::vector<float> muestras;
  uint64_t saltadas = 0;  // samples per channel skipped before starting
  bool escrito = false;
};
VolcadoSalida volcado_salida;
uint64_t tramas_con_datos = 0;
uint64_t tramas_de_silencio = 0;
// The output's pace: SDL callbacks, the longest time between two and the most frames one asked for.
uint64_t llamadas_sdl = 0;
uint64_t hueco_sdl_max_ns = 0;
int pedido_max_tramas = 0;
std::chrono::steady_clock::time_point llamada_sdl_anterior{};
std::chrono::steady_clock::time_point ultimo_informe_salida{};

void GrabarSalida(const float* datos, int bytes, uint32_t canales) {
  const int32_t segundos = REXCVAR_GET(audio_volcado_salida_s);
  if (segundos <= 0 || volcado_salida.escrito || !canales || bytes <= 0) {
    return;
  }
  const size_t muestras = size_t(bytes) / sizeof(float);
  const uint64_t saltar = uint64_t(std::max(REXCVAR_GET(audio_volcado_salida_desde_s), 0)) * 48000;
  if (volcado_salida.saltadas < saltar) {
    volcado_salida.saltadas += muestras / canales;
    return;
  }
  volcado_salida.muestras.insert(volcado_salida.muestras.end(), datos, datos + muestras);
  if (volcado_salida.muestras.size() < size_t(segundos) * 48000 * canales) {
    return;
  }
  volcado_salida.escrito = true;
  const auto ruta = rex::filesystem::GetExecutableFolder() / "audio_salida.wav";
  std::ofstream fichero(ruta, std::ios::binary | std::ios::trunc);
  if (fichero) {
    const uint32_t bytes_datos = uint32_t(volcado_salida.muestras.size() * sizeof(float));
    const auto u32 = [&](uint32_t v) { fichero.write(reinterpret_cast<const char*>(&v), 4); };
    const auto u16 = [&](uint16_t v) { fichero.write(reinterpret_cast<const char*>(&v), 2); };
    fichero.write("RIFF", 4);
    u32(36 + bytes_datos);
    fichero.write("WAVEfmt ", 8);
    u32(16);
    u16(3);  // flotante IEEE
    u16(uint16_t(canales));
    u32(48000);
    u32(48000 * canales * 4);
    u16(uint16_t(canales * 4));
    u16(32);
    fichero.write("data", 4);
    u32(bytes_datos);
    fichero.write(reinterpret_cast<const char*>(volcado_salida.muestras.data()), bytes_datos);
    REXAPU_INFO("[audio] volcado de la salida SDL: {} muestras por canal, {} canales, en {}",
                volcado_salida.muestras.size() / canales, canales, ruta.string());
  }
  volcado_salida.muestras = std::vector<float>();
}

void ContarTrama(bool silencio) {
  ++(silencio ? tramas_de_silencio : tramas_con_datos);
  const auto ahora = std::chrono::steady_clock::now();
  if (ahora - ultimo_informe_salida < std::chrono::seconds(10)) {
    return;
  }
  auto& medida = g_medida_produccion_audio;
  const uint32_t liberadas = medida.liberadas.exchange(0, std::memory_order_relaxed);
  const uint32_t rechazadas = medida.rechazadas.exchange(0, std::memory_order_relaxed);
  const uint64_t retraso_max = medida.retraso_max_ns.exchange(0, std::memory_order_relaxed);
  const uint32_t callbacks = medida.callbacks.exchange(0, std::memory_order_relaxed);
  const uint64_t callback_ns = medida.callback_ns.exchange(0, std::memory_order_relaxed);
  const uint64_t callback_max = medida.callback_max_ns.exchange(0, std::memory_order_relaxed);
  const uint32_t entregadas = medida.entregadas.exchange(0, std::memory_order_relaxed);
  const uint64_t hueco_max = medida.hueco_max_ns.exchange(0, std::memory_order_relaxed);
  if (ultimo_informe_salida.time_since_epoch().count() != 0) {
    REXAPU_INFO("[audio] SDL en 10 s: {} tramas con datos y {} de silencio por falta de tramas; {} llamadas "
                "(hueco maximo {:.1f} ms, hasta {} tramas de una vez)",
                tramas_con_datos, tramas_de_silencio, llamadas_sdl, double(hueco_sdl_max_ns) / 1e6,
                pedido_max_tramas);
    // The chain that feeds it: pump -> semaphore -> Audio Worker -> game callback -> SubmitFrame.
    REXAPU_INFO("[audio] produccion en 10 s: bomba {} liberaciones ({} rechazadas, semaforo lleno; retraso "
                "maximo {:.2f} ms), {} callbacks del juego ({:.1f} ms, maximo {:.2f} ms), {} tramas "
                "entregadas (hueco maximo {:.1f} ms)",
                liberadas, rechazadas, double(retraso_max) / 1e6, callbacks, double(callback_ns) / 1e6,
                double(callback_max) / 1e6, entregadas, double(hueco_max) / 1e6);
    const uint32_t cola_min = g_cola_min.exchange(UINT32_MAX, std::memory_order_relaxed);
    const uint64_t cola_max = g_cola_max.exchange(0, std::memory_order_relaxed);
    if (cola_min != UINT32_MAX) {
      REXAPU_INFO("[audio] reserva en 10 s: de {} a {} tramas ({:.0f} a {:.0f} ms)", cola_min, cola_max,
                  cola_min * 256 / 48.0, cola_max * 256 / 48.0);
    }
  }
  tramas_con_datos = 0;
  tramas_de_silencio = 0;
  llamadas_sdl = 0;
  hueco_sdl_max_ns = 0;
  pedido_max_tramas = 0;
  ultimo_informe_salida = ahora;
}

}  // namespace

void SetBluetoothOutput(bool connected) {
  g_salida_bluetooth.store(connected, std::memory_order_relaxed);
}

SDLAudioDriver::SDLAudioDriver(memory::Memory* memory, rex::thread::Semaphore* semaphore)
    : AudioDriver(memory), semaphore_(semaphore) {}

SDLAudioDriver::~SDLAudioDriver() {
  if (bomba_.joinable()) {
    bomba_activa_ = false;
    bomba_.join();
  }
  assert_true(frames_queued_.empty());
  assert_true(frames_unused_.empty());
}

bool SDLAudioDriver::Initialize() {
  // Set audio category for proper OS audio handling
  SDL_SetHint(SDL_HINT_AUDIO_CATEGORY, "playback");

  const bool rapida = g_salida_bluetooth.load(std::memory_order_relaxed) && REXCVAR_GET(audio_sdl_bluetooth_rapido);
  PrepararSalida(rapida,
                 rapida ? REXCVAR_GET(audio_sdl_tramas_bluetooth) : REXCVAR_GET(audio_sdl_tramas_dispositivo));

  // Set app name for audio device identification
  SDL_SetAppMetadataProperty(SDL_PROP_APP_METADATA_NAME_STRING, "rexglue");

  if (!SDL_InitSubSystem(SDL_INIT_AUDIO)) {
    REXAPU_ERROR("SDL_InitSubSystem(SDL_INIT_AUDIO) failed: {}", SDL_GetError());
    return false;
  }
  sdl_initialized_ = true;

  SDL_AudioSpec desired_spec = {};
  SDL_AudioSpec obtained_spec = {};
  desired_spec.freq = frame_frequency_;
  desired_spec.format = SDL_AUDIO_F32LE;
  desired_spec.channels = frame_channels_;
  sdl_device_channels_ = frame_channels_;
  sdl_stream_ = SDL_OpenAudioDeviceStream(SDL_AUDIO_DEVICE_DEFAULT_PLAYBACK, &desired_spec,
                                          SDLCallback, this);
  if (!sdl_stream_) {
    REXAPU_ERROR("SDL_OpenAudioDeviceStream() failed: {}", SDL_GetError());
    return false;
  }

  SDL_AudioDeviceID sdl_device = SDL_GetAudioStreamDevice(sdl_stream_);
  if (!sdl_device) {
    REXAPU_ERROR("SDL_GetAudioStreamDevice() failed: {}", SDL_GetError());
    return false;
  }

  if (!SDL_GetAudioDeviceFormat(sdl_device, &obtained_spec, NULL)) {
    REXAPU_WARN("SDL_GetAudioDeviceFormat() failed: {}", SDL_GetError());
    obtained_spec = desired_spec;
  }

  // A 1-channel device gets the stereo fold too, then SDL collapses to mono.
  // Handing it a 6ch stream instead would use SDL's own downmix.
  //
  // Android always gets the stereo fold. AAudio accepts a 6ch stream even on a phone with two speakers, and
  // then SDL's 5.1 to stereo matrix does the fold with very low weights (front 0.29, centre 0.21, LFE 0.09):
  // the whole game comes out about 10 dB down and the engines, which live in the centre and the LFE, far more.
  bool plegar = obtained_spec.channels <= 2;
#if REX_PLATFORM_ANDROID
  plegar = true;
  {
    // Small speakers: the LFE goes into the fold too (it carries the engines' low end), with the usual
    // -3 dB normalisation instead of the worst-case one. The limiter handles peaks after the fold.
    StereoFold fold;
    fold.lfe = 0.5f;
    fold.scale = 0.70710678f;
    SetStereoFold(fold);
  }
#endif
  SetOutputGain(float(REXCVAR_GET(audio_ganancia_pct)) / 100.0f);
  if (plegar) {
    SDL_DestroyAudioStream(sdl_stream_);
    sdl_stream_ = nullptr;
    desired_spec.channels = 2;
    sdl_device_channels_ = 2;
    sdl_stream_ = SDL_OpenAudioDeviceStream(SDL_AUDIO_DEVICE_DEFAULT_PLAYBACK, &desired_spec,
                                            SDLCallback, this);
    if (!sdl_stream_) {
      REXAPU_ERROR("SDL_OpenAudioDeviceStream() stereo fallback failed: {}", SDL_GetError());
      return false;
    }
    sdl_device = SDL_GetAudioStreamDevice(sdl_stream_);
    if (!sdl_device) {
      REXAPU_ERROR("SDL_GetAudioStreamDevice() failed after stereo fallback: {}", SDL_GetError());
      return false;
    }
  }

  // The endpoint layout decides which mix the callback runs, and it is the
  // first thing worth knowing when a report says the balance is wrong on one
  // speaker setup and right on another.
  const char* device_name = SDL_GetAudioDeviceName(sdl_device);
  int tramas_dispositivo = 0;
  SDL_GetAudioDeviceFormat(sdl_device, nullptr, &tramas_dispositivo);
  REXAPU_INFO("audio endpoint '{}': {} ch, {} Hz, format 0x{:04X}; submitting {} ch; {} frames per device buffer",
              device_name ? device_name : "?", obtained_spec.channels, obtained_spec.freq,
              static_cast<uint32_t>(obtained_spec.format), static_cast<int>(sdl_device_channels_),
              tramas_dispositivo);

  if (REXCVAR_GET(audio_sdl_bomba)) {
    bomba_activa_ = true;
    bomba_ = std::thread([this]() { Bomba(); });
    REXAPU_INFO("audio: bomba a 187,5 Hz activa, reserva de {} tramas",
                REXCVAR_GET(audio_sdl_bomba_cola));
  }

  if (!SDL_ResumeAudioDevice(sdl_device)) {
    REXAPU_ERROR("SDL_ResumeAudioDevice() failed: {}", SDL_GetError());
    return false;
  }

  return true;
}

void SDLAudioDriver::PrepararSalida(bool rapida, int32_t tramas) {
  // AAudio's low-latency mode can sound poor on some Android devices. The game
  // mixes in 5.33 ms blocks and benefits more from clean, steady playback than
  // the smallest possible output latency, except with Bluetooth headphones.
  SDL_SetHint(SDL_HINT_ANDROID_LOW_LATENCY_AUDIO, rapida ? "1" : "0");
  if (tramas > 0) {
    SDL_SetHint(SDL_HINT_AUDIO_DEVICE_SAMPLE_FRAMES, std::to_string(tramas).c_str());
  }
  salida_rapida_ = rapida;
  tramas_salida_ = tramas;
}

bool SDLAudioDriver::ReabrirSalida(int32_t tramas) {
  // Closing first: SDL only reads the hint when it opens the physical device, which closes with its last stream.
  SDL_DestroyAudioStream(sdl_stream_);
  sdl_stream_ = nullptr;
  PrepararSalida(salida_rapida_, tramas);
  SDL_AudioSpec spec = {};
  spec.freq = frame_frequency_;
  spec.format = SDL_AUDIO_F32LE;
  spec.channels = sdl_device_channels_;
  sdl_stream_ = SDL_OpenAudioDeviceStream(SDL_AUDIO_DEVICE_DEFAULT_PLAYBACK, &spec, SDLCallback, this);
  if (!sdl_stream_ || !SDL_ResumeAudioStreamDevice(sdl_stream_)) {
    REXAPU_ERROR("[audio] no se pudo reabrir la salida con {} tramas: {}", tramas, SDL_GetError());
    return false;
  }
  return true;
}

void SDLAudioDriver::VigilarConsumo() {
  constexpr int64_t kVentanaNs = 3'000'000'000;
  constexpr int64_t kPausaNs = 400'000'000;
  constexpr int32_t kTramasMax = 8192;
  // The headphones came or went: the other path, from its own buffer size.
  const bool rapida = g_salida_bluetooth.load(std::memory_order_relaxed) && REXCVAR_GET(audio_sdl_bluetooth_rapido);
  if (rapida != salida_rapida_) {
    salida_rapida_ = rapida;
    vigilancia_agotada_ = false;
    ventana_inicio_ns_ = 0;
    ventanas_malas_ = 0;
    const int32_t tramas =
        rapida ? REXCVAR_GET(audio_sdl_tramas_bluetooth) : REXCVAR_GET(audio_sdl_tramas_dispositivo);
    REXAPU_INFO("[audio] salida {}: buferes de {} tramas", rapida ? "Bluetooth, baja latencia" : "normal", tramas);
    ReabrirSalida(tramas);
    return;
  }
  if (!sdl_stream_ || vigilancia_agotada_ || tramas_salida_ <= 0 || tramas_salida_ >= kTramasMax) {
    return;
  }
  const int64_t ahora = std::chrono::steady_clock::now().time_since_epoch().count();
  const uint64_t bloques = bloques_pedidos_.load(std::memory_order_relaxed);
  const int64_t ultima = ultima_llamada_ns_.load(std::memory_order_relaxed);
  // Not started yet, the app in the background or the output changing device: nothing to judge.
  if (!ultima || ahora - ultima > kPausaNs) {
    ventana_inicio_ns_ = 0;
    ventanas_malas_ = 0;
    return;
  }
  if (!ventana_inicio_ns_) {
    ventana_inicio_ns_ = ahora;
    ventana_bloques_ = bloques;
    hueco_ventana_ns_.store(0, std::memory_order_relaxed);
    return;
  }
  const int64_t duracion = ahora - ventana_inicio_ns_;
  if (duracion < kVentanaNs) {
    return;
  }
  const double tomado = double(bloques - ventana_bloques_) * double(channel_samples_) * 1e9 /
                        (double(frame_frequency_) * double(duracion));
  ventana_inicio_ns_ = ahora;
  ventana_bloques_ = bloques;
  // The device's own wait shows in both windows; a stall while loading, in one.
  const uint64_t hueco_ns = hueco_ventana_ns_.exchange(0, std::memory_order_relaxed);
  const uint64_t hueco_comun_ns = std::min(hueco_ns, hueco_ventana_anterior_ns_);
  hueco_ventana_anterior_ns_ = hueco_ns;
  // Two windows in a row: a device that asks for ~180 ms at a time moves a single one by ~6 %, never two, and a
  // stall of the game or the phone only spoils one.
  if (tomado >= 0.96) {
    ventanas_malas_ = 0;
    return;
  }
  if (++ventanas_malas_ < 2) {
    return;
  }
  ventanas_malas_ = 0;
  ventana_inicio_ns_ = 0;
  const int32_t antes = tramas_salida_;
  // SDL holds three: with half of the longest wait in each there is half a wait to spare.
  const int32_t medio_hueco = int32_t(hueco_comun_ns * 48 / 2'000'000);
  const int32_t nuevas = std::min(std::max(antes * 2, medio_hueco), kTramasMax);
  REXAPU_WARN("[audio] la salida solo toma el {:.1f} % del tiempo real (huecos en el sonido): buferes de {} a {} "
              "tramas",
              tomado * 100.0, antes, nuevas);
  if (!ReabrirSalida(nuevas)) {
    ReabrirSalida(antes);
    vigilancia_agotada_ = true;
  }
}

void SDLAudioDriver::Bomba() {
#if REX_PLATFORM_ANDROID || REX_PLATFORM_GNU_LINUX
  // Its own name, so Android's thread pinning (android_rendimiento.cpp) can tell it is an audio thread.
  pthread_setname_np(pthread_self(), "Audio bomba");
#endif
  PrioridadDeAudio("Audio bomba");
  using Reloj = std::chrono::steady_clock;
  const auto intervalo =
      std::chrono::nanoseconds(1'000'000'000ll * channel_samples_ / frame_frequency_);
  auto plazo = Reloj::now() + intervalo;
  const bool vigilar = REXCVAR_GET(audio_sdl_vigilar_consumo);
  // Low latency: blocks left over from a stall would delay the sound for good, since the device takes exactly what
  // is made. Not asking for as many as were never needed in the last second brings it back without losing any.
  uint32_t cola_minima = UINT32_MAX;
  size_t retener = 0;
  auto fin_minima = Reloj::now() + std::chrono::seconds(1);
  while (bomba_activa_.load(std::memory_order_relaxed)) {
    if (vigilar) {
      VigilarConsumo();
    }
    const auto ahora = Reloj::now();
    if (ahora < plazo) {
#if REX_PLATFORM_ANDROID
      // Busy-yielding here competes with the audio server on mobile CPUs.
      std::this_thread::sleep_until(plazo);
#else
      std::this_thread::yield();  // no sleep: on Windows it can overshoot by several ms
#endif
      continue;
    }
    // Every 5.333 ms block that went by since the last wake-up is owed to the game. Releasing one per
    // wake-up and dropping the rest when late, as before, made the game mix fewer blocks than real time
    // whenever this thread woke up late: on a POCO X7 Pro with the threads squeezed onto two cores, ~1,355
    // blocks per 10 s instead of 1,875, and the sound came out slow and robotic. The reserve still caps
    // it, and more than a reserve behind (a pause, a long stall) is not caught up.
    // With larger device buffers SDL asks for that much more at once: room for its three.
    const size_t reserva = std::max(size_t(REXCVAR_GET(audio_sdl_bomba_cola)),
                                    tramas_salida_ > 2048 ? size_t(tramas_salida_) * 3 / channel_samples_ : 0);
    const size_t debidas = std::min<size_t>(1 + size_t((ahora - plazo) / intervalo), reserva);
    size_t en_cola;
    {
      std::unique_lock<std::mutex> guard(frames_mutex_);
      en_cola = frames_queued_.size();
    }
    MaximoAtomico(g_cola_max, uint64_t(en_cola));
    if (uint32_t(en_cola) < g_cola_min.load(std::memory_order_relaxed)) {
      g_cola_min.store(uint32_t(en_cola), std::memory_order_relaxed);
    }
    cola_minima = std::min(cola_minima, uint32_t(en_cola));
    if (ahora >= fin_minima) {
      constexpr uint32_t kMargen = 3;
      retener = salida_rapida_ && cola_minima > kMargen ? cola_minima - kMargen : 0;
      cola_minima = UINT32_MAX;
      fin_minima = ahora + std::chrono::seconds(1);
    }
    size_t liberar = en_cola < reserva ? std::min(debidas, reserva - en_cola) : 0;
    if (en_cola < 2) {
      liberar = std::max<size_t>(liberar, 2);
      retener = 0;
    }
    const size_t retenidas = std::min(retener, liberar);
    retener -= retenidas;
    liberar -= retenidas;
    // One at a time: a release past the semaphore's maximum fails whole, and the game may still hold some.
    size_t hechas = 0;
    while (hechas < liberar && semaphore_->Release(1, nullptr)) {
      ++hechas;
    }
    auto& medida = g_medida_produccion_audio;
    medida.liberadas.fetch_add(uint32_t(hechas), std::memory_order_relaxed);
    medida.rechazadas.fetch_add(uint32_t(liberar - hechas), std::memory_order_relaxed);
    MaximoAtomico(medida.retraso_max_ns,
                  uint64_t(std::chrono::duration_cast<std::chrono::nanoseconds>(ahora - plazo).count()));
    plazo += intervalo * debidas;
    if (ahora >= plazo) {
      plazo = ahora + intervalo;
    }
  }
}

void SDLAudioDriver::SubmitFrame(uint32_t frame_ptr) {
  const auto input_frame = memory_->TranslateVirtual<float*>(frame_ptr);
  float* output_frame;
  {
    std::unique_lock<std::mutex> guard(frames_mutex_);
    if (frames_unused_.empty()) {
      output_frame = new float[frame_samples_];
    } else {
      output_frame = frames_unused_.top();
      frames_unused_.pop();
    }
  }

  std::memcpy(output_frame, input_frame, frame_samples_ * sizeof(float));

  {
    // The game submits from its audio callback, on the Audio Worker; a race here would only skew the report.
    static std::chrono::steady_clock::time_point anterior{};
    const auto ahora = std::chrono::steady_clock::now();
    auto& medida = g_medida_produccion_audio;
    medida.entregadas.fetch_add(1, std::memory_order_relaxed);
    if (anterior.time_since_epoch().count() != 0) {
      MaximoAtomico(medida.hueco_max_ns,
                    uint64_t(std::chrono::duration_cast<std::chrono::nanoseconds>(ahora - anterior).count()));
    }
    anterior = ahora;
  }

  {
    std::unique_lock<std::mutex> guard(frames_mutex_);
    frames_queued_.push(output_frame);
    static uint32_t sdl_submit_count = 0;
    if (sdl_submit_count < 10) {
      REXAPU_DEBUG("SDLAudioDriver::SubmitFrame: frame_ptr={:08X} queued_count={}", frame_ptr,
                   frames_queued_.size());
      sdl_submit_count++;
    }
    PROFILE_BUFFER_QUEUE_DEPTH(static_cast<int64_t>(frames_queued_.size()));
  }
}

void SDLAudioDriver::Shutdown() {
  if (bomba_.joinable()) {
    bomba_activa_ = false;
    bomba_.join();
  }
  if (sdl_stream_) {
    SDL_DestroyAudioStream(sdl_stream_);
    sdl_stream_ = nullptr;
  }
  if (sdl_initialized_) {
    SDL_QuitSubSystem(SDL_INIT_AUDIO);
    sdl_initialized_ = false;
  }
  std::unique_lock<std::mutex> guard(frames_mutex_);
  while (!frames_unused_.empty()) {
    delete[] frames_unused_.top();
    frames_unused_.pop();
  }
  while (!frames_queued_.empty()) {
    delete[] frames_queued_.front();
    frames_queued_.pop();
  }
}

void SDLAudioDriver::SDLCallback(void* userdata, SDL_AudioStream* stream, int additional_amount,
                                 [[maybe_unused]] int total_amount) {
  SCOPE_profile_cpu_f("apu");
  if (!userdata || !stream) {
    REXAPU_ERROR("SDLAudioDriver::SDLCallback called with nullptr.");
    return;
  }
  const auto driver = static_cast<SDLAudioDriver*>(userdata);
  const int sample_count =
      static_cast<int>(channel_samples_ * std::max<uint8_t>(driver->sdl_device_channels_, 1));
  const int len = static_cast<int>(sizeof(float) * sample_count);
  float* data = SDL_stack_alloc(float, sample_count);
  if (!data) {
    REXAPU_ERROR("SDLAudioDriver::SDLCallback failed to allocate {} samples", sample_count);
    return;
  }
  // Snapshot once. A change mid-callback would split the frame across two mixes.
  const StereoFold fold = GetStereoFold();
  const SurroundMix mix = GetSurroundMix();
  const float gain = GetOutputGain();
  const bool mute = REXCVAR_GET(audio_mute) || IsGameOutputSuppressed();
  // Android limits after folding, before any hard clipping. Other outputs retain their clamp.
  constexpr bool clamp_fold = REX_PLATFORM_ANDROID == 0;
  {
    const auto ahora = std::chrono::steady_clock::now();
    if (llamada_sdl_anterior.time_since_epoch().count() != 0) {
      MaximoAtomico(driver->hueco_ventana_ns_,
                    uint64_t(std::chrono::duration_cast<std::chrono::nanoseconds>(ahora - llamada_sdl_anterior).count()));
      hueco_sdl_max_ns = std::max<uint64_t>(
          hueco_sdl_max_ns,
          uint64_t(std::chrono::duration_cast<std::chrono::nanoseconds>(ahora - llamada_sdl_anterior).count()));
    }
    llamada_sdl_anterior = ahora;
    driver->ultima_llamada_ns_.store(ahora.time_since_epoch().count(), std::memory_order_relaxed);
    driver->bloques_pedidos_.fetch_add(uint64_t(std::max((additional_amount + len - 1) / len, 0)),
                                       std::memory_order_relaxed);
    ++llamadas_sdl;
    pedido_max_tramas = std::max(pedido_max_tramas, (additional_amount + len - 1) / len);
  }
  const int32_t rafaga = REXCVAR_GET(audio_sdl_rafaga_tramas);
  if (rafaga > 1) {
    // Diagnostic: up to N frames at once, each with its release, into a private buffer SDL feeds from.
    // The game then gets the calls in bursts, as on the Switch.
    while (additional_amount > 0) {
      if (driver->rafaga_leido_ >= driver->rafaga_.size()) {
        driver->rafaga_.clear();
        driver->rafaga_leido_ = 0;
        std::unique_lock<std::mutex> guard(driver->frames_mutex_);
        for (int32_t k = 0; k < rafaga && !driver->frames_queued_.empty(); ++k) {
          float* buffer = driver->frames_queued_.front();
          driver->frames_queued_.pop();
          const size_t inicio = driver->rafaga_.size();
          driver->rafaga_.resize(inicio + size_t(sample_count));
          if (mute) {
            std::fill(driver->rafaga_.begin() + inicio, driver->rafaga_.end(), 0.0f);
          } else if (driver->sdl_device_channels_ == 2) {
            conversion::sequential_6_BE_to_interleaved_2_LE(driver->rafaga_.data() + inicio, buffer,
                                                            channel_samples_, fold, gain, clamp_fold);
          } else {
            conversion::sequential_6_BE_to_interleaved_6_LE(driver->rafaga_.data() + inicio, buffer,
                                                            channel_samples_, mix, gain);
          }
#if REX_PLATFORM_ANDROID
          LimitOutput(driver->rafaga_.data() + inicio, channel_samples_, driver->sdl_device_channels_,
                      frame_frequency_, driver->limitador_ganancia_);
#endif
          driver->frames_unused_.push(buffer);
          if (!driver->bomba_activa_.load(std::memory_order_relaxed)) {
            auto ret = driver->semaphore_->Release(1, nullptr);
            assert_true(ret);
          }
        }
      }
      if (driver->rafaga_leido_ >= driver->rafaga_.size()) {
        // Nothing queued: silence without a release, as in the normal path.
        std::memset(data, 0, len);
        if (!SDL_PutAudioStreamData(stream, data, len)) {
          break;
        }
        GrabarSalida(data, len, driver->sdl_device_channels_);
        ContarTrama(true);
        additional_amount -= len;
        continue;
      }
      if (mute) std::memset(data, 0, len);
      const float* burst_data = mute ? data : driver->rafaga_.data() + driver->rafaga_leido_;
      if (!SDL_PutAudioStreamData(stream, burst_data, len)) {
        break;
      }
      GrabarSalida(burst_data, len, driver->sdl_device_channels_);
      ContarTrama(false);
      driver->rafaga_leido_ += size_t(sample_count);
      additional_amount -= len;
    }
    SDL_stack_free(data);
    return;
  }
  while (additional_amount > 0) {
    static uint32_t sdl_callback_count = 0;
    float* buffer = nullptr;
    {
      std::unique_lock<std::mutex> guard(driver->frames_mutex_);
      if (!driver->frames_queued_.empty()) {
        buffer = driver->frames_queued_.front();
        driver->frames_queued_.pop();
      }
    }
    // Conversion, SDL submission and diagnostics must leave the producer free to refill the queue.
    if (!buffer) {
      if (sdl_callback_count < 10) {
        REXAPU_DEBUG("SDLCallback: no frames queued (silence)");
        sdl_callback_count++;
      }
      std::memset(data, 0, len);
      if (!SDL_PutAudioStreamData(stream, data, len)) {
        REXAPU_ERROR("SDL_PutAudioStreamData() failed while filling silence: {}", SDL_GetError());
        break;
      }
      GrabarSalida(data, len, driver->sdl_device_channels_);
      ContarTrama(true);
      additional_amount -= len;
    } else {
      if (mute) {
        std::memset(data, 0, len);
      } else {
        switch (driver->sdl_device_channels_) {
          case 2:
            conversion::sequential_6_BE_to_interleaved_2_LE(data, buffer, channel_samples_, fold,
                                                            gain, clamp_fold);
            break;
          case 6:
            conversion::sequential_6_BE_to_interleaved_6_LE(data, buffer, channel_samples_, mix,
                                                            gain);
            break;
          default:
            assert_unhandled_case(driver->sdl_device_channels_);
            break;
        }
#if REX_PLATFORM_ANDROID
        LimitOutput(data, channel_samples_, driver->sdl_device_channels_, frame_frequency_,
                    driver->limitador_ganancia_);
#endif
      }
      if (!SDL_PutAudioStreamData(stream, data, len)) {
        REXAPU_ERROR("SDL_PutAudioStreamData() failed: {}", SDL_GetError());
        std::unique_lock<std::mutex> guard(driver->frames_mutex_);
        driver->frames_unused_.push(buffer);
        break;
      }
      GrabarSalida(data, len, driver->sdl_device_channels_);
      ContarTrama(false);
      {
        std::unique_lock<std::mutex> guard(driver->frames_mutex_);
        driver->frames_unused_.push(buffer);
      }

      if (!driver->bomba_activa_.load(std::memory_order_relaxed)) {
        auto ret = driver->semaphore_->Release(1, nullptr);
        assert_true(ret);
      }
      additional_amount -= len;
    }
  }
  SDL_stack_free(data);
}

}  // namespace rex::audio::sdl
