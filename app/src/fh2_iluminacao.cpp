// fh2 - lighting mod ("iluminacao" means "lighting"): its files served over the open world's, which stay untouched.
//
//   --fh2_iluminacao_pasta=<folder>     the folder that has the mod's Anthem/; empty = off
//
// FH2 Xbox One Lighting is an Anthem folder to copy over media/tracks: the sun, sky, fog and exposure through the day
// (Ribbon_00/TimeOfDay*.xml), the post-processing zones and TrackSettings.xml. Here the folder is mounted read-only and
// each file answers for the game's at the same path, over an extracted game and over the disc image. The world detail
// options (fh2_mundo.cpp) come after and change the mod's TrackSettings.xml.

#include <filesystem>
#include <memory>
#include <string>

#include <rex/cvar.h>
#include <rex/filesystem.h>
#include <rex/filesystem/devices/host_path_device.h>
#include <rex/filesystem/vfs.h>
#include <rex/logging.h>
#include <rex/runtime.h>

REXCVAR_DEFINE_STRING(fh2_iluminacao_pasta, "", "FH2",
                      "Lighting mod: the folder with its Anthem folder, served over the game's media/tracks/Anthem")
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);

namespace {

constexpr const char* kMount = "\\Device\\Fh2Iluminacao";

// Only files the game has: it would not open another. Returns how many are served.
size_t Overlay(rex::filesystem::VirtualFileSystem* vfs, rex::filesystem::Entry* folder, const std::string& path) {
  size_t served = 0;
  for (const auto& child : folder->children()) {
    const std::string target = path + "\\" + child->name();
    if (child->attributes() & rex::filesystem::kFileAttributeDirectory) {
      served += Overlay(vfs, child.get(), target);
    } else if (child->size() == 0 || !vfs->ResolvePath(target)) {
      REXLOG_WARN("[lighting] {} left out", target);
    } else {
      vfs->RegisterFileOverride(target, child->absolute_path());
      ++served;
    }
  }
  return served;
}

}  // namespace

// Called from OnPostSetup (fh2_app.h), before Fh2MundoAplicar.
void Fh2IluminacaoAplicar(rex::Runtime* runtime) {
  const std::string setting = REXCVAR_GET(fh2_iluminacao_pasta);
  if (!runtime || !runtime->file_system() || setting.empty()) {
    return;
  }
  rex::filesystem::VirtualFileSystem* vfs = runtime->file_system();
  auto device = std::make_unique<rex::filesystem::HostPathDevice>(kMount, rex::to_path(setting), true);
  rex::filesystem::Entry* anthem = nullptr;
  if (device->Initialize() && vfs->RegisterDevice(std::move(device))) {
    anthem = vfs->ResolvePath(std::string(kMount) + "\\Anthem");
  }
  if (!anthem) {
    REXLOG_ERROR("[lighting] no Anthem folder in {}: the game keeps its own lighting", setting);
    return;
  }
  REXLOG_INFO("[lighting] {} files from {}", Overlay(vfs, anthem, "game:\\media\\tracks\\Anthem"), setting);
}
