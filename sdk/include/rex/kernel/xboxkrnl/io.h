#pragma once

#include <string_view>

namespace rex::kernel::xboxkrnl {

// Called when the title creates a file through NtCreateFile (new, replaced or overwritten, not merely opened), with the
// guest path, on the title's thread. nullptr removes it.
using FileCreatedObserver = void (*)(std::string_view guest_path);
void SetFileCreatedObserver(FileCreatedObserver observer);

}  // namespace rex::kernel::xboxkrnl
