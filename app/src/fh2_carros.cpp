// fh2 - new cars ("carros" means "cars"): a car mod's files served over the game's, which stays untouched.
//
//   --fh2_carros_pasta=<folder>     a folder with the mod's media/ (or the media folder itself); empty = off
//   --fh2_carros_banco=<file>       the mod's gamedb.slt repaired (CarPack.java, tools/car_pack_fix.py), used instead
//
// Car mods for the Xbox 360 game (Forza Horizon 2 XE, or the pack tools/car_pack_ff.py makes from Fast & Furious)
// are a media/ folder to copy over the extracted game: a new media/db/gamedb.slt with the cars' rows, their models
// in media/cars and media/wheels, and names in media/stringtables. Here nothing is copied: the folder is mounted
// read-only and each of its files answers for the one at the same path (VirtualFileSystem::RegisterFileOverride),
// or for a path the game does not have. It works over an extracted game and over the disc image, and with the
// option off the game reads its own files again.
//
// Left out: everything outside media/ (a mod's default.xex: the code is the recompiled one), media/shaders (the
// renderers' shaders are translated from the game's own), empty files and .psd sources.
//
// The game checks the signature of some files (its database, the string tables, zipmanifest.xml...) against a table in
// default.xex, by name. XE's default.xex differs from the USA one in two of those names only, changed so that nothing
// matches them. The same is done here, in memory, to the names of the files the pack replaces.
//
// media/zipmanifest.xml lists every zip with the offset, size and entry count of its directory. The lines of the
// pack's zips are rewritten or added, in <cache or user folder>/fh2_carros/zipmanifest.xml.
//
// A folder listing of the game's own media/cars does not show the pack's files: the game opens cars by the name in
// the database. A folder only the pack has is served, and listed, whole.

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <memory>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

#include <rex/cvar.h>
#include <rex/filesystem.h>
#include <rex/filesystem/devices/host_path_device.h>
#include <rex/filesystem/vfs.h>
#include <rex/logging.h>
#include <rex/runtime.h>
#include <rex/string.h>
#include <rex/system/xmemory.h>

#include "fh2_arquivos.h"

REXCVAR_DEFINE_STRING(fh2_carros_pasta, "", "FH2",
                      "New cars: folder of a car mod (the one with its media folder), served over the game's files")
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);
REXCVAR_DEFINE_STRING(fh2_carros_banco, "", "FH2",
                      "New cars: a repaired gamedb.slt served instead of the one in fh2_carros_pasta")
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);

namespace {

using rex::filesystem::Entry;

// Neither may be the start of the other: the VFS picks the device by prefix.
constexpr const char* kPackMount = "\\Device\\Fh2PacoteCarros";
constexpr const char* kManifestMount = "\\Device\\Fh2ManifestoCarros";
constexpr const char* kManifestName = "zipmanifest.xml";
constexpr const char* kGameManifest = "game:\\media\\zipmanifest.xml";
constexpr const char* kDatabaseMount = "\\Device\\Fh2BancoCarros";
constexpr const char* kGameDatabase = "game:\\media\\db\\gamedb.slt";
constexpr std::string_view kMediaPrefix = "game:\\media\\";

// default.xex's table of signed files: a signature and a name (relative to media, lower case, ends in 0) each.
constexpr uint32_t kSignedFiles = 0x83660000;
constexpr uint32_t kSignedFilesEnd = 0x8366E000;

struct PackZip {
  std::string path;  // game:\media\..., lower case
  Entry* entry;
};

struct Pack {
  rex::filesystem::VirtualFileSystem* vfs;
  size_t replaced = 0;
  size_t added = 0;
  size_t skipped = 0;
  std::vector<PackZip> zips;
  std::vector<std::string> replaced_names;  // relative to media, lower case
};

bool IsFolder(const Entry* entry) { return entry->attributes() & rex::filesystem::kFileAttributeDirectory; }

// `folder` of the pack answers for `path` of the game. In a folder only the pack has, everything is new.
void Overlay(Pack& pack, Entry* folder, const std::string& path) {
  for (const auto& child : folder->children()) {
    const std::string name = rex::string::utf8_lower_ascii(child->name());
    const std::string target = path + "\\" + name;
    if (IsFolder(child.get())) {
      if (target == "game:\\media\\shaders") {
        ++pack.skipped;
        continue;
      }
      if (!pack.vfs->ResolvePath(target)) {
        pack.vfs->RegisterFileOverride(target, child->absolute_path());
      }
      Overlay(pack, child.get(), target);
      continue;
    }
    if (child->size() == 0 || name.ends_with(".psd")) {
      ++pack.skipped;
      continue;
    }
    if (pack.vfs->ResolvePath(target)) {
      ++pack.replaced;
      pack.replaced_names.push_back(target.substr(kMediaPrefix.size()));
    } else {
      ++pack.added;
    }
    pack.vfs->RegisterFileOverride(target, child->absolute_path());
    if (name.ends_with(".zip")) {
      pack.zips.push_back({target, child.get()});
    }
  }
}

struct ZipDirectory {
  uint32_t start;
  uint32_t size;
  uint32_t entries;
};

// From the zip's end record, which is at the very end or before a comment of up to 64 KiB.
std::optional<ZipDirectory> ReadZipDirectory(Entry* entry) {
  constexpr size_t kEndRecord = 22;
  std::string tail;
  if (!fh2::ReadGuestEntry(entry, tail, kEndRecord + 0xFFFF)) {
    return std::nullopt;
  }
  const size_t at = tail.rfind("PK\x05\x06");
  if (at == std::string::npos || at + kEndRecord > tail.size()) {
    return std::nullopt;
  }
  const auto byte = [&](size_t offset) { return uint32_t(uint8_t(tail[at + offset])); };
  const auto word = [&](size_t offset) {
    return byte(offset) | byte(offset + 1) << 8 | byte(offset + 2) << 16 | byte(offset + 3) << 24;
  };
  return ZipDirectory{word(16), word(12), byte(10) | byte(11) << 8};
}

// The manifest with the line of each of the pack's zips rewritten, or added at the end.
size_t UpdateManifest(std::string& xml, const std::vector<PackZip>& zips) {
  size_t updated = 0;
  for (const PackZip& zip : zips) {
    const std::optional<ZipDirectory> directory = ReadZipDirectory(zip.entry);
    if (!directory) {
      REXLOG_WARN("[cars] {} is not a readable zip", zip.path);
      continue;
    }
    const std::string lower = rex::string::utf8_lower_ascii(xml);
    const size_t name = lower.find("path=\"" + zip.path + "\"");
    size_t begin = std::string::npos;
    size_t end = std::string::npos;
    std::string priority = "80";  // the game's cars and wheels
    if (name != std::string::npos) {
      begin = lower.rfind('<', name);
      end = lower.find("/>", name);
      if (begin == std::string::npos || end == std::string::npos) {
        continue;
      }
      end += 2;
      constexpr const char* kPriority = "priority=\"";
      const size_t value = lower.find(kPriority, begin);
      if (value < end) {
        const size_t digits = value + std::strlen(kPriority);
        priority = xml.substr(digits, xml.find('"', digits) - digits);
      }
    } else {
      begin = end = lower.rfind("</zipfiles>");
      if (begin == std::string::npos) {
        return updated;
      }
    }
    std::string line = "<Zip version=\"1\" path=\"" + zip.path + "\" priority=\"" + priority + "\" dirstart=\"" +
                       std::to_string(directory->start) + "\" dirsize=\"" + std::to_string(directory->size) +
                       "\" direntries=\"" + std::to_string(directory->entries) + "\" />";
    if (begin == end) {
      line += "\r\n";
    }
    xml.replace(begin, end - begin, line);
    ++updated;
  }
  return updated;
}

bool ServeManifest(rex::Runtime* runtime, const Pack& pack) {
  std::string xml;
  if (!fh2::ReadGuestEntry(pack.vfs->ResolvePath(kGameManifest), xml)) {
    REXLOG_ERROR("[cars] {} could not be read", kGameManifest);
    return false;
  }
  const size_t updated = UpdateManifest(xml, pack.zips);

  const std::filesystem::path base = !runtime->cache_root().empty() ? runtime->cache_root() : runtime->user_data_root();
  const std::filesystem::path folder = base / "fh2_carros";
  std::error_code ec;
  std::filesystem::create_directories(folder, ec);
  {
    std::ofstream out(folder / kManifestName, std::ios::binary | std::ios::trunc);
    out.write(xml.data(), std::streamsize(xml.size()));
    out.close();
    if (!out) {
      REXLOG_ERROR("[cars] {} could not be written", (folder / kManifestName).string());
      return false;
    }
  }
  auto device = std::make_unique<rex::filesystem::HostPathDevice>(kManifestMount, folder, true);
  if (!device->Initialize() || !pack.vfs->RegisterDevice(std::move(device))) {
    return false;
  }
  pack.vfs->RegisterFileOverride(kGameManifest, std::string(kManifestMount) + "\\" + kManifestName);
  REXLOG_INFO("[cars] {} of {} zips in the zip manifest", updated, pack.zips.size());
  return true;
}

// The names of the replaced files taken out of the table of signed files. The last letter moves to the next one, which
// no file has and keeps the table's order.
void SkipSignatures(rex::Runtime* runtime, const std::vector<std::string>& names) {
  rex::memory::Memory* memory = runtime->memory();
  rex::memory::BaseHeap* heap = memory->LookupHeap(kSignedFiles);
  uint32_t protection = 0;
  if (!heap || !heap->QueryProtect(kSignedFiles, &protection) ||
      !heap->Protect(kSignedFiles, kSignedFilesEnd - kSignedFiles,
                     rex::memory::kMemoryProtectRead | rex::memory::kMemoryProtectWrite)) {
    REXLOG_ERROR("[cars] the table of signed files cannot be written: the game may refuse the pack's files");
    return;
  }
  char* table = memory->TranslateVirtual<char*>(kSignedFiles);
  const std::string_view text(table, kSignedFilesEnd - kSignedFiles);
  size_t skipped = 0;
  for (const std::string& name : names) {
    const size_t at = text.find(std::string_view(name.c_str(), name.size() + 1));
    if (at != std::string_view::npos) {
      ++table[at + name.size() - 1];
      ++skipped;
      REXLOG_INFO("[cars] signature of {} not checked", name);
    }
  }
  heap->Protect(kSignedFiles, kSignedFilesEnd - kSignedFiles, protection);
  if (skipped == 0) {
    REXLOG_ERROR("[cars] no replaced file in the table of signed files: is default.xex the USA one?");
  }
}

// fh2_carros_banco over the pack's own database.
void ServeRepairedDatabase(const Pack& pack) {
  const std::string setting = REXCVAR_GET(fh2_carros_banco);
  if (setting.empty()) {
    return;
  }
  const std::filesystem::path file = rex::to_path(setting);
  auto device = std::make_unique<rex::filesystem::HostPathDevice>(kDatabaseMount, file.parent_path(), true);
  const std::string path = std::string(kDatabaseMount) + "\\" + rex::path_to_utf8(file.filename());
  if (!device->Initialize() || !pack.vfs->RegisterDevice(std::move(device)) || !pack.vfs->ResolvePath(path)) {
    REXLOG_ERROR("[cars] {} not found: the mod's own database is used", setting);
    return;
  }
  pack.vfs->RegisterFileOverride(kGameDatabase, path);
  REXLOG_INFO("[cars] database from {}", setting);
}

// The mod's media folder: `folder` itself, its media/, or the media/ of its only level of subfolders (an archive
// extracted into a folder of its own).
std::filesystem::path FindMedia(const std::filesystem::path& folder) {
  const auto named_media = [](const std::filesystem::path& path) {
    return rex::string::utf8_lower_ascii(rex::path_to_utf8(path.filename())) == "media";
  };
  const auto child_media = [&](const std::filesystem::path& parent) -> std::filesystem::path {
    std::error_code ec;
    for (const auto& item : std::filesystem::directory_iterator(parent, ec)) {
      std::error_code ignored;
      if (named_media(item.path()) && item.is_directory(ignored)) {
        return item.path();
      }
    }
    return {};
  };
  std::error_code ec;
  if (named_media(folder) && std::filesystem::is_directory(folder, ec)) {
    return folder;
  }
  std::filesystem::path media = child_media(folder);
  if (!media.empty()) {
    return media;
  }
  for (const auto& item : std::filesystem::directory_iterator(folder, ec)) {
    std::error_code ignored;
    if (item.is_directory(ignored) && !(media = child_media(item.path())).empty()) {
      return media;
    }
  }
  return {};
}

}  // namespace

// Called from OnPostSetup (fh2_app.h): the VFS is mounted and the game has not started.
void Fh2CarrosAplicar(rex::Runtime* runtime) {
  const std::string setting = REXCVAR_GET(fh2_carros_pasta);
  if (!runtime || !runtime->file_system() || setting.empty()) {
    return;
  }
  const std::filesystem::path media = FindMedia(rex::to_path(setting));
  if (media.empty()) {
    REXLOG_ERROR("[cars] no media folder in {}: the game keeps its own cars", setting);
    return;
  }
  Pack pack{runtime->file_system()};
  auto device = std::make_unique<rex::filesystem::HostPathDevice>(kPackMount, media, true);
  if (!device->Initialize() || !pack.vfs->RegisterDevice(std::move(device))) {
    REXLOG_ERROR("[cars] {} could not be mounted: the game keeps its own cars", rex::path_to_utf8(media));
    return;
  }
  Entry* root = pack.vfs->ResolvePath(kPackMount);
  // Without a database there is no new car, and the wrong folder may have been picked (the game's own has one too).
  if (!root || !root->ResolvePath("db\\gamedb.slt")) {
    REXLOG_ERROR("[cars] {} has no db/gamedb.slt: the game keeps its own cars", rex::path_to_utf8(media));
    return;
  }
  Overlay(pack, root, "game:\\media");
  ServeRepairedDatabase(pack);
  if (!pack.zips.empty() && ServeManifest(runtime, pack)) {
    pack.replaced_names.push_back(kManifestName);
  }
  SkipSignatures(runtime, pack.replaced_names);
  REXLOG_INFO("[cars] {}: {} files replaced, {} added, {} left out", rex::path_to_utf8(media), pack.replaced,
              pack.added, pack.skipped);
}
