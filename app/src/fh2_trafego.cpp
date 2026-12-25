// fh2 - how many traffic cars there are ("trafego" means "traffic").
//
//   --fh2_mundo_trafego=<0 to 16>    times the Xbox 360's; 1 = as it, 0 = none
//
// The game keeps traffic near a target: the road's density (AIOpenWorld.xml, by road type) within a range that moves
// with the time of day, 8 cars at night to 16 by day (GlobalRegistry.xml, AI/Spawning/Density). sub_82CD14A0 gives
// that range's value, and both the target and its ceiling come from it, so scaling it scales all of it once.
// sub_82CD9390 adds a car when there are fewer than the target, after a wait of 1 to 30 s that no longer shrinks from
// 16 up: above 1x its clock runs faster too, or 2x and 4x would fill the road alike.
//
// The engine has room for 14 traffic cars and no more: the cars in the world take an index from 0 to 21 (sub_82496BF0,
// traffic from 8 on) into tables of 22 all over it. So above 4x, where the 14 are always out, they are kept closer
// instead: the game puts them 330 m from the player and takes them away at 370 m (sub_82CD44D8), and 8x and 16x bring
// both nearer, 0.71 and 0.5 times. The festival's cars, which can be raced, are left alone.
//
// More was tried and crashes the game with a single car over: the tables sit inside its objects, and the entry of a
// 23rd car (index 22) is on top of the pointers that follow (sub_82487658). Indices 6 and 7 are free in the open
// world, but 0 to 7 are the full cars (the player, rivals) and a traffic car has not all that the game calls on them.
//
// The festival's roads (type 8 in AIOpenWorld.xml) and the "empty" ones (type 1) around it have no traffic, density 0,
// which no factor changes. At 16x they get a density and a speed in the game's own table, where the choice of a place
// for a car also looks (sub_82CD5D58): changing only what sub_82CD3460 answers made the game want cars and refuse
// every place. In the open world only: races keep their roads clear.

#include <rex/cvar.h>
#include <rex/hook.h>
#include <rex/logging.h>
#include <rex/ppc/func.h>

#include <bit>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <utility>

REXCVAR_DEFINE_DOUBLE(fh2_mundo_trafego, 1.0, "FH2",
                      "World detail: how many traffic cars, 0 (none) to 16 times the Xbox 360's")
    .range(0.0, 16.0)
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);

namespace {

constexpr uint32_t kTraffic = 2;  // the game's car types: 1 festival, 2 traffic
constexpr uint32_t kEmptyRoad = 1, kFreeway = 4, kFestivalRoad = 8;
constexpr double kEmptyDensity = 0.15, kFestivalDensity = 0.3;  // the game's roads go from 0.1 (dirt) to 3 (freeway) by day
constexpr double kSlowSpeed = 8.9;  // m/s (20 mph); the game's other roads have 30 to 60 mph
uint32_t g_roads = 0;                     // the types of road around since the last [traffic] line, a bit each

double Factor() {
  static const double factor = REXCVAR_GET(fh2_mundo_trafego);
  return factor;
}

// The game's table of road types, an entry each from type 1 on, the numbers as big-endian floats.
constexpr uint32_t kRoadEntry = 0x28;
constexpr uint32_t kRoadMin = 0, kRoadMax = 4, kRoadSpeed = 8;

// How far from the player traffic lives, times the game's distances.
double Reach() {
  static const double reach = Factor() > 4 ? std::sqrt(4 / Factor()) : 1;
  return reach;
}

uint32_t LoadU32(const uint8_t* p) {
  uint32_t bits;
  std::memcpy(&bits, p, sizeof(bits));
  return __builtin_bswap32(bits);
}

float LoadF32(const uint8_t* p) { return std::bit_cast<float>(LoadU32(p)); }

void StoreF32(uint8_t* p, double value) {
  const uint32_t bits = __builtin_bswap32(std::bit_cast<uint32_t>(float(value)));
  std::memcpy(p, &bits, sizeof(bits));
}

void ScaleF32(uint8_t* p, double by) { StoreF32(p, LoadF32(p) * by); }

// Traffic for the roads that have none, in the table of `settings` (the object sub_82CD3460 gets).
void FillEmptyRoads(uint8_t* base, uint32_t settings) {
  const uint32_t lists = LoadU32(base + settings + 4) + kTraffic * 16;
  const uint32_t first = LoadU32(base + lists + 4), end = LoadU32(base + lists + 8);
  if (!first || end < first + kFestivalRoad * kRoadEntry) {
    return;
  }
  const auto entry = [&](uint32_t road) { return base + first + (road - 1) * kRoadEntry; };
  // The race's table has one density for day and night, the open world's two.
  if (LoadF32(entry(kFreeway) + kRoadMin) == LoadF32(entry(kFreeway) + kRoadMax)) {
    return;
  }
  for (const auto& [road, density] : {std::pair{kEmptyRoad, kEmptyDensity}, {kFestivalRoad, kFestivalDensity}}) {
    uint8_t* e = entry(road);
    if (LoadF32(e + kRoadMax) > 0) {
      continue;
    }
    StoreF32(e + kRoadMin, density);
    StoreF32(e + kRoadMax, density);
    if (LoadF32(e + kRoadSpeed) <= 0) {
      StoreF32(e + kRoadSpeed, kSlowSpeed);
    }
    REXLOG_INFO("[traffic] cars on roads of type {}", road);
  }
}

}  // namespace

REX_EXTERN(__imp__sub_82CD14A0);
REX_EXTERN(__imp__sub_82CD3460);
REX_EXTERN(__imp__sub_82CD40E8);
REX_EXTERN(__imp__sub_82CD44D8);
REX_EXTERN(__imp__sub_82CD9390);

// f1 = how many cars of type r4 the time of day allows.
REX_HOOK_RAW(sub_82CD14A0) {
  const bool traffic = ctx.r4.u32 == kTraffic;
  __imp__sub_82CD14A0(ctx, base);
  if (traffic) {
    ctx.f1.f64 *= Factor();
  }
}

// f1 = the density of cars of type r4 on roads of type r5, asked before any car is placed.
REX_HOOK_RAW(sub_82CD3460) {
  if (ctx.r4.u32 == kTraffic) {
    g_roads |= ctx.r5.u32 < 32 ? 1u << ctx.r5.u32 : 0;
    if (Factor() >= 16) {
      FillEmptyRoads(base, ctx.r3.u32);
    }
  }
  __imp__sub_82CD3460(ctx, base);
}

// The distances at which cars of type r4 come (*r5) and go (*r6).
REX_HOOK_RAW(sub_82CD44D8) {
  const bool traffic = ctx.r4.u32 == kTraffic;
  const uint32_t in = ctx.r5.u32, out = ctx.r6.u32;
  __imp__sub_82CD44D8(ctx, base);
  if (traffic && Reach() != 1) {
    ScaleF32(base + in, Reach());
    ScaleF32(base + out, Reach());
  }
}

// The spawner's traffic step: r3 the spawner, f1 the seconds since the last one.
REX_HOOK_RAW(sub_82CD9390) {
  const double factor = Factor();
  if (factor != 1) {
    static std::chrono::steady_clock::time_point next;
    if (const auto now = std::chrono::steady_clock::now(); now >= next) {
      next = now + std::chrono::seconds(20);
      PPCContext count = ctx;
      count.r1.u64 -= 0x200;  // its own stack, below the caller's
      count.r4.u64 = kTraffic;
      __imp__sub_82CD40E8(count, base);
      // +7: the game lets traffic in; +0xC0: how many it wants
      REXLOG_INFO("[traffic] {}x: {} cars, target {:.1f}, on {}, roads {:X}", factor, count.r3.u32,
                  LoadF32(base + ctx.r3.u32 + 0xC0), base[ctx.r3.u32 + 7], g_roads);
      g_roads = 0;
    }
  }
  if (factor > 1) {
    ctx.f1.f64 *= factor;
  }
  __imp__sub_82CD9390(ctx, base);
}
