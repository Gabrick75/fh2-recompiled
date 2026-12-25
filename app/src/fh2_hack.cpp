// fh2 - the game's hack (cvar fh2_hack, the launcher's Game and saves page): endless credits and every car for sale.
//
//   --fh2_hack=true
//
// Credits. The profile keeps the balance in its Main/Credits field. sub_82545528(profile) reads it and
// sub_82550C68(profile, value) sets it: clamped to 999,999,999, the balance's listeners told and the field marked for
// the next save. Every purchase and prize is one read and one set. sub_82594C00(&profile) is a second reader, which
// some screens use. With the hack on, a set always stores the maximum and a read of less than that sets it first, so
// the balance is really the profile's, whoever reads it, and it is saved: turning the hack off keeps the credits.
// Nothing is set before the profile has loaded (its byte +44, the one the game's own accessor sub_825451D0 checks).
//
// Cars. The showroom (sub_8280B0E8) sells every selectable car in gamedb.slt but the 10 barn finds and the 4 event
// prizes, which its two queries leave out. The query text is made by sub_824FDA28 (a sprintf into 1024 bytes); with
// the hack on, those two lists become empty in the text it made. The barn finds and the prizes are still there to be
// won. The 15 cars the game marks as not selectable stay out: traffic cars (a van, a truck, a bus) and leftovers.

#include <atomic>
#include <cstdint>
#include <cstring>

#include <rex/cvar.h>
#include <rex/hook.h>
#include <rex/logging.h>
#include <rex/ppc/func.h>

REXCVAR_DEFINE_BOOL(fh2_hack, false, "FH2",
                    "Endless credits (999,999,999, kept in the save) and every car for sale in the showroom, barn "
                    "finds and event prizes included")
    .lifecycle(rex::cvar::Lifecycle::kRequiresRestart);

REX_EXTERN(__imp__sub_82545528);
REX_EXTERN(__imp__sub_82550C68);
REX_EXTERN(__imp__sub_82594C00);
REX_EXTERN(__imp__sub_824FDA28);

namespace {

constexpr uint32_t kMaxCredits = 999'999'999;  // the game's own limit (sub_82550C68)
constexpr uint32_t kProfileLoaded = 44;
constexpr uint32_t kShowroomQuery = 0x820666A8;
constexpr uint32_t kShowroomAffordableQuery = 0x82066948;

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

// `list` in the text becomes "0", padded with spaces: no car has that id.
bool EmptyList(char* text, const char* list) {
  char* at = std::strstr(text, list);
  if (!at) {
    return false;
  }
  std::memset(at, ' ', std::strlen(list));
  *at = '0';
  return true;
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

REX_HOOK_RAW(sub_824FDA28) {
  const uint32_t text = ctx.r3.u32;
  const uint32_t format = ctx.r4.u32;
  __imp__sub_824FDA28(ctx, base);
  if ((format != kShowroomQuery && format != kShowroomAffordableQuery) || !REXCVAR_GET(fh2_hack)) {
    return;
  }
  char* query = reinterpret_cast<char*>(base + text);
  const bool barn_finds = EmptyList(query, "SELECT Ordinal FROM BarnfindCars");
  const bool prizes = EmptyList(query, "SELECT CarId FROM Rewards_EventCars");
  static std::atomic<bool> logged{false};
  if (!logged.exchange(true)) {
    REXLOG_INFO("[hack] showroom: barn finds {}, event prizes {}", barn_finds ? "for sale" : "not found in the query",
                prizes ? "for sale" : "not found in the query");
  }
}
