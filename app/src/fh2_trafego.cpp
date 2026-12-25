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

double Factor() {
  static const double factor = REXCVAR_GET(fh2_mundo_trafego);
  return factor;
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
      REXLOG_INFO("[traffic] {}x: {} cars", factor, count.r3.u32);
    }
  }
  if (factor > 1) {
    ctx.f1.f64 *= factor;
  }
  __imp__sub_82CD9390(ctx, base);
}
