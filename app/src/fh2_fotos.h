// fh2 - the photo mode's photos, out of the save ("fotos" means "photos").

#pragma once

#include <cstdint>
#include <vector>

namespace fh2::fotos {

// The picture of a photo the game has just taken, RGBA (the native renderer calls it with the read-back it writes to
// guest memory, at the render scale). Kept until the game saves the photo or takes another one.
void Tomada(std::vector<uint8_t> rgba, uint32_t ancho, uint32_t alto);

}  // namespace fh2::fotos
