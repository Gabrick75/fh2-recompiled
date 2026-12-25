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
// The roads of the festival (type 8 in AIOpenWorld.xml) have no traffic at all, density 0, which no factor changes:
// above 1x they get the density of a quiet road, and a speed, which is 0 for them too.
// The "empty" roads (type 1), which are what lies around the festival, are the same and get theirs at 16x only.

#include <rex/cvar.h>
#include <rex/hook.h>
#include <rex/logging.h>
#include <rex/ppc/func.h>

#include <bit>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstring>

REXCVAR_DEFINE_DOUBLE(fh2_mundo_trafego, 1.0, "FH2",
                      "World detail: how many traffic cars, 0 (none) to 16 times the Xbox 360's")
    .range(0.0, 16.0)
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);

namespace {

constexpr uint32_t kTraffic = 2;  // the game's car types: 1 festival, 2 traffic
constexpr uint32_t kEmptyRoad = 1, kFestivalRoad = 8;
constexpr double kEmptyDensity = 0.15, kFestivalDensity = 0.3;  // the game's roads go from 0.1 (dirt) to 3 (freeway) by day
constexpr double kSlowSpeed = 8.9;  // m/s (20 mph); the game's other roads have 30 to 60 mph
uint32_t g_roads = 0;                     // the types of road around since the last [traffic] line, a bit each

double Factor() {
  static const double factor = REXCVAR_GET(fh2_mundo_trafego);
  return factor;
}

// The density given to the roads of a type the game leaves without traffic, 0 = as the game.
double AddedDensity(uint32_t road) {
  if (road == kFestivalRoad && Factor() > 1) return kFestivalDensity;
  if (road == kEmptyRoad && Factor() >= 16) return kEmptyDensity;
  return 0;
}

// How far from the player traffic lives, times the game's distances.
double Reach() {
  static const double reach = Factor() > 4 ? std::sqrt(4 / Factor()) : 1;
  return reach;
}

void ScaleF32(uint8_t* p, double by) {
  uint32_t bits;
  std::memcpy(&bits, p, sizeof(bits));
  bits = __builtin_bswap32(std::bit_cast<uint32_t>(float(std::bit_cast<float>(__builtin_bswap32(bits)) * by)));
  std::memcpy(p, &bits, sizeof(bits));
}

}  // namespace

REX_EXTERN(__imp__sub_82CD14A0);
REX_EXTERN(__imp__sub_82CD3460);
REX_EXTERN(__imp__sub_82CD3540);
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

// f1 = the density of cars of type r4 on roads of type r5.
REX_HOOK_RAW(sub_82CD3460) {
  const bool traffic = ctx.r4.u32 == kTraffic;
  const uint32_t road = ctx.r5.u32;
  __imp__sub_82CD3460(ctx, base);
  if (traffic) {
    g_roads |= road < 32 ? 1u << road : 0;
    if (const double added = AddedDensity(road); ctx.f1.f64 < added) {
      ctx.f1.f64 = added;
    }
  }
}

// f1 = the speed of cars of type r4 on roads of type r5.
REX_HOOK_RAW(sub_82CD3540) {
  const bool added = ctx.r4.u32 == kTraffic && AddedDensity(ctx.r5.u32) > 0;
  __imp__sub_82CD3540(ctx, base);
  if (added && ctx.f1.f64 <= 0) {
    ctx.f1.f64 = kSlowSpeed;
  }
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
      uint32_t target;
      std::memcpy(&target, base + ctx.r3.u32 + 0xC0, sizeof(target));
      REXLOG_INFO("[traffic] {}x: {} cars, target {:.1f}, on {}, roads {:X}", factor, count.r3.u32,
                  std::bit_cast<float>(__builtin_bswap32(target)), base[ctx.r3.u32 + 7], g_roads);
      g_roads = 0;
    }
  }
  if (factor > 1) {
    ctx.f1.f64 *= factor;
  }
  __imp__sub_82CD9390(ctx, base);
}
