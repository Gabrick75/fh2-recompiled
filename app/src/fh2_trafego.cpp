// fh2 - how many traffic cars there are ("trafego" means "traffic").
//
//   --fh2_mundo_trafego=<0 to 4>     times the Xbox 360's; 1 = as it, 0 = none
//
// The game keeps traffic near a target: the road's density (AIOpenWorld.xml, by road type) within a range that moves
// with the time of day, 8 cars at night to 16 by day (GlobalRegistry.xml, AI/Spawning/Density). sub_82CD14A0 gives
// that range's value, and both the target and its ceiling come from it, so scaling it scales all of it once.
// sub_82CD9390 adds a car when there are fewer than the target, after a wait of 1 to 30 s that no longer shrinks from
// 16 up: above 1x its clock runs faster too, or 2x and 4x would fill the road alike.
//
// The game has 14 places for traffic, whatever the target. Standing on a road near Castelletto by day (PC, 110 s):
// 0x none, 1x 1 to 3 cars, 2x and 4x up to 14. The festival's cars, which can be raced, are left alone.

#include <rex/cvar.h>
#include <rex/hook.h>
#include <rex/logging.h>
#include <rex/ppc/func.h>

#include <chrono>
#include <cstdint>

REXCVAR_DEFINE_DOUBLE(fh2_mundo_trafego, 1.0, "FH2",
                      "World detail: how many traffic cars, 0 (none) to 4 times the Xbox 360's")
    .range(0.0, 4.0)
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);

namespace {

constexpr uint32_t kTraffic = 2;  // the game's car types: 1 festival, 2 traffic

double Factor() {
  static const double factor = REXCVAR_GET(fh2_mundo_trafego);
  return factor;
}

}  // namespace

REX_EXTERN(__imp__sub_82CD14A0);
REX_EXTERN(__imp__sub_82CD40E8);
REX_EXTERN(__imp__sub_82CD9390);

// f1 = how many cars of type r4 the time of day allows.
REX_HOOK_RAW(sub_82CD14A0) {
  const bool traffic = ctx.r4.u32 == kTraffic;
  __imp__sub_82CD14A0(ctx, base);
  if (traffic) {
    ctx.f1.f64 *= Factor();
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
