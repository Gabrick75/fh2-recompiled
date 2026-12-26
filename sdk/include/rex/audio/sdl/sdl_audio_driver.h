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

#pragma once

#include <atomic>
#include <mutex>
#include <queue>
#include <stack>
#include <thread>
#include <vector>

#include <rex/audio/audio_driver.h>
#include <rex/thread.h>

#include <SDL3/SDL.h>

namespace rex::audio::sdl {

// Whether the sound goes to Bluetooth headphones (Android's activity tells, android_audio.cpp). The output then
// uses Android's low latency path and small buffers (audio_sdl_bluetooth_rapido).
void SetBluetoothOutput(bool connected);

class SDLAudioDriver : public AudioDriver {
 public:
  SDLAudioDriver(memory::Memory* memory, rex::thread::Semaphore* semaphore);
  ~SDLAudioDriver() override;

  bool Initialize();
  void SubmitFrame(uint32_t frame_ptr) override;
  void Shutdown();

 protected:
  static void SDLCallback(void* userdata, SDL_AudioStream* stream, int additional_amount,
                          int total_amount);

  rex::thread::Semaphore* semaphore_ = nullptr;

  SDL_AudioStream* sdl_stream_ = nullptr;
  bool sdl_initialized_ = false;
  uint8_t sdl_device_channels_ = 0;

  static const uint32_t frame_frequency_ = 48000;
  static const uint32_t frame_channels_ = 6;
  static const uint32_t channel_samples_ = 256;
  static const uint32_t frame_samples_ = frame_channels_ * channel_samples_;
  static const uint32_t frame_size_ = sizeof(float) * frame_samples_;
  std::queue<float*> frames_queued_ = {};
  std::stack<float*> frames_unused_ = {};
  std::mutex frames_mutex_ = {};
  // Diagnostic audio_sdl_rafaga_tramas: already converted samples from the last burst still to be
  // delivered to SDL. Only SDL's audio thread uses them.
  std::vector<float> rafaga_ = {};
  size_t rafaga_leido_ = 0;
  // Android: persistent output limiter gain. Only the device callback uses it.
  float limitador_ganancia_ = 1.0f;
  // Requests frames at 5.333 ms intervals up to audio_sdl_bomba_cola (Android default: 12).
  // With the pump active SDL does not release the semaphore when consuming.
  void Bomba();
  std::thread bomba_ = {};
  std::atomic<bool> bomba_activa_{false};
  // Watches how much of real time the device takes and opens it again with larger buffers when it plays gaps
  // (audio_sdl_vigilar_consumo). Only the pump's thread runs these, and it is joined before the stream goes away.
  void VigilarConsumo();
  bool ReabrirSalida(int32_t tramas);
  void PrepararSalida(bool rapida, int32_t tramas);
  std::atomic<uint64_t> bloques_pedidos_{0};
  std::atomic<int64_t> ultima_llamada_ns_{0};
  std::atomic<uint64_t> hueco_ventana_ns_{0};
  uint64_t hueco_ventana_anterior_ns_ = 0;
  int32_t tramas_salida_ = 0;
  bool salida_rapida_ = false;
  bool vigilancia_agotada_ = false;
  int64_t ventana_inicio_ns_ = 0;
  uint64_t ventana_bloques_ = 0;
  int ventanas_malas_ = 0;
};

}  // namespace rex::audio::sdl
