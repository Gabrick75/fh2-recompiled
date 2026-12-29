// fh2 - dirt that shows on the cars and stays ("sujeira" means "dirt").
//
//   --fh2_sujeira=true
//
// The Xbox 360's game adds up dirt but never shows it. Each full car (0 to 7) has it at +0x3C5C, 0 to 1: sub_825357F8
// adds to it with the distance driven above 20 mph, full after 10 miles (GlobalCarAttribs.xml), and takes from it while
// rewinding. sub_82F4B828 sends it to the car's drawing, where sub_82F1E0F8 stores it, cut to 0.4, for the shaders'
// alphaDirtAmount.y. The paint shaders then only lose some shine by it, in the places of a mask (the car's lower sides).
//
// With the option on it is added here instead, while the wheels throw dust up: on dirt roads, by how fast each one goes
// over the ground or spins on it, 3 times the game's rate (full after 3.3 miles, sooner with wheelspin), at any speed.
// Grass adds half of that and asphalt nothing. Each wheel has the ground under it, an index into Physics\SurfaceTypes.xml's list, 0 (asphalt)
// in the air too.
//
// With the option on, what is stored is 2 plus the dirt from 0 to 1. The shaders of our library take 2 or more as the
// order to draw mud with that same mask (AddDirt in tools/xenos/recomp/nfsmw_hlsl.cpp), and draw as before below it.
//
// The game cleans the car whenever it is made again: each start, race and change of car. So the player's dirt is kept
// here by car model, in fh2_sujeira.txt with the saves, and given back when the game's is 0. With the option off the
// file is deleted: that is how the cars are washed.

#include <rex/cvar.h>
#include <rex/hook.h>
#include <rex/logging.h>
#include <rex/ppc/func.h>
#include <rex/runtime.h>

#include <algorithm>
#include <bit>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <map>
#include <string>

REXCVAR_DEFINE_BOOL(fh2_sujeira, false, "FH2",
                    "Cars get visibly dirty and stay so between races and sessions; off, the cars are washed")
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);
REXCVAR_DEFINE_DOUBLE(fh2_sujeira_teste, -1.0, "FH2", "Tests: the player's car always this dirty, 0 to 1; below 0, off")
    .range(-1.0, 1.0)
    .lifecycle(rex::cvar::Lifecycle::kInitOnly);

REXCVAR_DECLARE(std::string, nfsmw_renderizador);

namespace nfsmw::nativo {
bool Fh2LibraryHasDirt();  // nativo/nfsmw_nativo_shaders.cpp
}
using nfsmw::nativo::Fh2LibraryHasDirt;

REX_EXTERN(__imp__sub_825357F8);
REX_EXTERN(__imp__sub_82F1E0F8);
REX_EXTERN(sub_82F4B828);

namespace {

constexpr uint32_t kCarPhysics = 0x2D90, kCarPresentation = 0x2D94, kCarKind = 0x2DD0, kCarModel = 0x2E50, kCarDirt = 0x3C5C;
constexpr uint32_t kPlayer = 0;                  // of kCarKind
constexpr uint32_t kMaxDirtApplied = 0x833F8980;  // GlobalCarAttribs.xml's MaxDirtApplied, 0.4 without one

constexpr uint32_t kPhysicsTable = 0x82003CFC;   // the full physics', the one with these wheels
constexpr uint32_t kWheelGround = 0x10B1, kWheelSize = 0x410;
constexpr uint32_t kPhysicsSpeed = 0xC38;  // m/s
constexpr uint32_t kWheelSpin = 0xF6C;     // rad/s, first wheel
constexpr uint32_t kDirtMiles = 0x833F8978;  // GlobalCarAttribs.xml's DistanceForFullDirtInMiles, 10
constexpr float kWheelRadius = 0.33f;  // m, near enough for every car
constexpr float kDustSpeed = 3.0f, kMostSpin = 60.0f;  // m/s: no dust below the first

uint32_t LoadU32(const uint8_t* p) {
  uint32_t bits;
  std::memcpy(&bits, p, sizeof(bits));
  return __builtin_bswap32(bits);
}

float LoadF32(const uint8_t* p) { return std::bit_cast<float>(LoadU32(p)); }

void StoreF32(uint8_t* p, float value) {
  const uint32_t bits = __builtin_bswap32(std::bit_cast<uint32_t>(value));
  std::memcpy(p, &bits, sizeof(bits));
}

bool Native() {
  static const bool native = std::string(REXCVAR_GET(nfsmw_renderizador)) == "nativo";
  return native;
}

// Only our shaders know what 2 or more means: the game's own would paint with it.
bool Enabled() {
  static const bool enabled = REXCVAR_GET(fh2_sujeira) && Native();
  return enabled;
}

// How much dirt each of SurfaceTypes.xml's grounds gives, times the game's rate.
float GroundRate(uint8_t ground) {
  switch (ground) {
    case 1: case 23: case 24: case 27: case 55: case 69: case 70: case 71:
      return 3.0f;  // Dirt, Gravel, Sand, Quicksand, GravelBits, Dirt2, Dirt3 and RallyGravel
    case 2: case 25: case 68:
      return 1.5f;  // Grass, SlowGrass and RallyGrass
    default:
      return 0.0f;
  }
}

// The dirt a car gathers in some seconds, from the dust its wheels throw up.
float DirtFromDust(const uint8_t* base, uint32_t car, float seconds) {
  const uint32_t physics = LoadU32(base + car + kCarPhysics);
  if (!physics || LoadU32(base + physics) != kPhysicsTable) {
    return 0.0f;
  }
  const float speed = std::fabs(LoadF32(base + physics + kPhysicsSpeed));
  float metres = 0.0f;
  for (uint32_t i = 0; i < 4; ++i) {
    const float rate = GroundRate(base[physics + kWheelGround + i * kWheelSize]);
    if (rate == 0) {
      continue;
    }
    const float spin = std::fabs(LoadF32(base + physics + kWheelSpin + i * kWheelSize)) * kWheelRadius;
    const float dust = std::max(speed, std::min(spin, kMostSpin));
    if (dust > kDustSpeed) {  // false for a NaN too
      metres += rate * dust * seconds / 4.0f;
    }
  }
  const float miles = LoadF32(base + kDirtMiles);
  return metres / (1609.34f * (miles > 0 ? miles : 10.0f));
}

// The player's dirt by car model. Only the game's simulation thread comes here.
class Garage {
 public:
  Garage() {
    if (const auto* runtime = rex::Runtime::instance()) {
      file_ = runtime->user_data_root() / "fh2_sujeira.txt";
    }
    std::error_code ec;
    if (!Enabled()) {
      if (Native() && !file_.empty() && std::filesystem::remove(file_, ec)) {
        REXLOG_INFO("[dirt] off: the cars were washed");
      }
      return;
    }
    std::ifstream in(file_);
    uint32_t model;
    float dirt;
    while (in >> model >> dirt) {
      if (dirt > 0) {
        dirt_[model] = std::min(dirt, 1.0f);
      }
    }
    REXLOG_INFO("[dirt] on: {} dirty car(s) kept", dirt_.size());
    if (!Fh2LibraryHasDirt()) {
      REXLOG_WARN("[dirt] the shader library is older than the dirt: it is kept but not seen");
    }
  }

  float Get(uint32_t model) const {
    const auto it = dirt_.find(model);
    return it == dirt_.end() ? 0.0f : it->second;
  }

  void Set(uint32_t model, float dirt) {
    dirt_[model] = std::clamp(dirt, 0.0f, 1.0f);
    const auto now = std::chrono::steady_clock::now();
    if (now >= next_ && std::fabs(dirt_[model] - saved_[model]) >= 0.002f) {
      next_ = now + std::chrono::seconds(5);
      Save();
    }
  }

 private:
  void Save() {
    if (file_.empty()) {
      return;
    }
    // Written aside and renamed, so that closing the game in the middle cannot leave half a file.
    auto fresh = file_;
    fresh += ".new";
    {
      std::ofstream out(fresh, std::ios::trunc);
      for (const auto& [model, dirt] : dirt_) {
        out << model << ' ' << dirt << '\n';
      }
      if (!out.flush()) {
        REXLOG_WARN("[dirt] {} could not be written", fresh.string());
        return;
      }
    }
    std::error_code ec;
    std::filesystem::rename(fresh, file_, ec);
    if (!ec) {
      saved_ = dirt_;
    }
  }

  std::filesystem::path file_;
  std::map<uint32_t, float> dirt_, saved_;
  std::chrono::steady_clock::time_point next_{};
};

// Sends the dirt to the car's drawing: the game does it only above 20 mph.
void Show(PPCContext& ctx, uint8_t* base, uint32_t car, float dirt) {
  const uint32_t presentation = LoadU32(base + car + kCarPresentation);
  if (!presentation) {
    return;
  }
  PPCContext call = ctx;
  call.r1.u64 -= 0x200;  // its own stack, below the caller's
  call.r3.u64 = presentation;
  call.f1.f64 = dirt;
  sub_82F4B828(call, base);
}

}  // namespace

// A full car's update: r3 = car, f1 = seconds, below 0 while rewinding.
REX_HOOK_RAW(sub_825357F8) {
  static Garage garage;
  const uint32_t car = ctx.r3.u32;
  uint8_t* dirt = base + car + kCarDirt;
  const float before = LoadF32(dirt), seconds = float(ctx.f1.f64);
  __imp__sub_825357F8(ctx, base);
  if (!Enabled()) {
    return;
  }
  // In place of what the game added, or took while rewinding.
  const float gathered = std::clamp(before + DirtFromDust(base, car, seconds), 0.0f, 1.0f);
  StoreF32(dirt, std::isfinite(gathered) ? gathered : before);
  if (LoadU32(base + car + kCarKind) != kPlayer) {
    return;
  }
  if (const double test = REXCVAR_GET(fh2_sujeira_teste); test >= 0) {
    Show(ctx, base, car, float(test));
    return;
  }
  const uint32_t model = LoadU32(base + car + kCarModel);
  const float now = LoadF32(dirt), kept = garage.Get(model);
  if (now == 0 && kept > 0) {
    StoreF32(dirt, kept);
    Show(ctx, base, car, kept);
    REXLOG_INFO("[dirt] car {}: {:.3f} given back", model, kept);
  } else if (now != kept) {
    garage.Set(model, now);
    // The game shows it only above 20 mph; the wheels can spin below.
    static float shown = 0.0f;
    if (std::fabs(now - shown) >= 0.002f) {
      shown = now;
      Show(ctx, base, car, now);
    }
  }
}

// Stores a car's dirt for the shaders: r3 = the car's drawing, f1 = dirt, 0 to MaxDirtApplied.
REX_HOOK_RAW(sub_82F1E0F8) {
  if (Enabled() && Fh2LibraryHasDirt()) {
    const float most = LoadF32(base + kMaxDirtApplied);
    ctx.f1.f64 = 2.0 + std::clamp(ctx.f1.f64 / (most > 0 ? most : 1.0), 0.0, 1.0);
  }
  __imp__sub_82F1E0F8(ctx, base);
}
