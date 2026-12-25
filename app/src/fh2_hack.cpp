// fh2 - the game's hack (cvar fh2_hack, the launcher's Game and saves page): endless credits.
//
//   --fh2_hack=true
//
// Credits. The profile keeps the balance in its Main/Credits field. sub_82545528(profile) reads it and
// sub_82550C68(profile, value) sets it: clamped to 999,999,999, the balance's listeners told and the field marked for
// the next save. Every purchase and prize is one read and one set. sub_82594C00(&profile) is a second reader, which
// some screens use. With the hack on, a set always stores the maximum and a read of less than that sets it first, so
// the balance is really the profile's, whoever reads it, and it is saved: turning the hack off keeps the credits.
// Nothing is set before the profile has loaded (its byte +44, the one the game's own accessor sub_825451D0 checks).

#include <cstdint>
#include <cstring>

#include <rex/cvar.h>
#include <rex/hook.h>
#include <rex/logging.h>
#include <rex/ppc/func.h>

REXCVAR_DEFINE_BOOL(fh2_hack, false, "FH2",
                    "Endless credits: 999,999,999, kept in the save")
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);

REX_EXTERN(__imp__sub_82545528);
REX_EXTERN(__imp__sub_82550C68);
REX_EXTERN(__imp__sub_82594C00);

namespace {

constexpr uint32_t kMaxCredits = 999'999'999;  // the game's own limit (sub_82550C68)
constexpr uint32_t kProfileLoaded = 44;

uint32_t LoadGuestU32(const uint8_t* base, uint32_t address) {
  uint32_t value;
  std::memcpy(&value, base + address, sizeof(value));
  return __builtin_bswap32(value);
}

// The balance read as `credits`, raised to the maximum if it is less. Returns what the reader must get.
uint32_t RaiseCredits(PPCContext& ctx, uint8_t* base, uint32_t profile, uint32_t credits) {
  // The set tells the balance's listeners, which may read it again.
  static thread_local bool raising = false;
  if (credits >= kMaxCredits || raising || profile == 0 || base[profile + kProfileLoaded] == 0) {
    return credits;
  }
  raising = true;
  ctx.r3.u64 = profile;
  ctx.r4.u64 = kMaxCredits;
  __imp__sub_82550C68(ctx, base);
  raising = false;
  REXLOG_INFO("[hack] credits {} -> {}", credits, kMaxCredits);
  return kMaxCredits;
}

}  // namespace

REX_HOOK_RAW(sub_82545528) {
  const uint32_t profile = ctx.r3.u32;
  __imp__sub_82545528(ctx, base);
  if (REXCVAR_GET(fh2_hack)) {
    ctx.r3.u64 = RaiseCredits(ctx, base, profile, ctx.r3.u32);
  }
}

REX_HOOK_RAW(sub_82594C00) {
  const uint32_t holder = ctx.r3.u32;
  __imp__sub_82594C00(ctx, base);
  if (REXCVAR_GET(fh2_hack)) {
    ctx.r3.u64 = RaiseCredits(ctx, base, LoadGuestU32(base, holder), ctx.r3.u32);
  }
}

REX_HOOK_RAW(sub_82550C68) {
  if (REXCVAR_GET(fh2_hack)) {
    ctx.r4.u64 = kMaxCredits;
  }
  __imp__sub_82550C68(ctx, base);
}
