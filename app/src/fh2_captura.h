// fh2 - captures of the game image for unattended PC tests (from nfsmw-android). With
// fh2_captura_cada_s > 0 it saves a PNG every N seconds in capturas/ next
// to the executable, to see what the game draws
// without looking at the screen.

#pragma once

#include <filesystem>
#include <functional>

namespace rex::ui {
class Presenter;
struct RawImage;
}

namespace fh2::captura {

// Starts the capture thread if the cvar asks for it. The presenter is requested
// on every capture: it may not exist yet at startup.
void Arrancar(std::function<rex::ui::Presenter*()> obtener_presentador);

// Stops the thread (idempotent).
void Parar();

// Writes the image as a PNG, creating its folder.
bool EscribirPng(const rex::ui::RawImage& imagen, const std::filesystem::path& ruta);

}  // namespace fh2::captura
