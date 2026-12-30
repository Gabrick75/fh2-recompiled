#pragma once

#include <cstdint>

// The GPU lost by its driver (VK_ERROR_DEVICE_LOST). Nothing drawn afterwards reaches the screen, and going on
// only fills the memory until the system kills the game (S23, 2026-12-29: 2.8 -> 0.8 GB free in 18 s).

// Checks the result of a submission or a fence wait on the native renderer's thread. If the GPU was lost, tells the
// player once and does not return: the game cannot go on. Any other result returns at once.
void Fh2ComprobarGpu(int32_t resultado_vulkan, const char* donde);

// The same notice from a thread that must keep running (the presenter's callback): it returns.
void Fh2AvisarGpuPerdida(const char* donde);
