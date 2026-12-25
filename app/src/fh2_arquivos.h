// fh2 - reading a whole file of the game through the VFS (a folder, the disc image or an override alike).

#pragma once

#include <cstdint>
#include <span>
#include <string>

#include <rex/filesystem/vfs.h>

namespace fh2 {

// The last `limit` bytes of the entry (all of it by default). False when it cannot be read or is empty.
inline bool ReadGuestEntry(rex::filesystem::Entry* entry, std::string& out, size_t limit = SIZE_MAX) {
  rex::filesystem::File* file = nullptr;
  if (!entry || XFAILED(entry->Open(rex::filesystem::FileAccess::kFileReadData, &file)) || !file) {
    return false;
  }
  const size_t length = entry->size() < limit ? entry->size() : limit;
  out.resize(length);
  size_t read = 0;
  const rex::X_STATUS status = file->ReadSync(
      std::span<uint8_t>(reinterpret_cast<uint8_t*>(out.data()), out.size()), entry->size() - length, &read);
  file->Destroy();
  out.resize(read);
  return XSUCCEEDED(status) && read > 0;
}

}  // namespace fh2
