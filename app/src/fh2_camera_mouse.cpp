// fh2 - the mouse turns the driving cameras and they stay where it leaves them, as in PC racing games.
//
// The game cannot do that through the right stick. Every driving camera (Camera::CCamFollow at +0x130, the cockpit,
// hood and bumper ones at +0x114, found through their RTTI) keeps the same small look state:
//   +0x00 byte   turn in steps of 45 degrees past 45 degrees, where the inside cameras go to fixed outside views
//   +0x04 float  current angle around the car, radians, 0 = forward, positive = stick to the right
//   +0x10 byte   look back button
//   +0x14 float  wanted angle
// sub_829C0850 reads the stick and writes the wanted angle as atan2(x, y): only the direction of the stick counts, not
// how far it is pushed, and a released stick is angle 0. sub_829BE430 moves the current angle towards the wanted one.
// So the mouse's movement is added up here into an angle, and that is written as the wanted one after the game's read.
// The stick, the arrow keys and the middle button give the camera back to the game.
//
// The chase camera also takes the vertical movement: after its update (sub_829C6F48) the eye (+0xD0) is raised around
// the point it looks at (+0xE0), and sub_829B9E60 keeps it above the ground, as in the game's own update.
#include <rex/cvar.h>
#include <rex/hook.h>
#include <rex/input/mnk/mnk_input_driver.h>
#include <rex/logging.h>
#include <rex/ppc/func.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <string>

REXCVAR_DEFINE_BOOL(fh2_camera_mouse, true, "Input",
                    "The mouse turns the driving cameras by angle and they stay where it leaves them; off, the mouse "
                    "is the right stick there too (app/src/fh2_camera_mouse.cpp)")
    .lifecycle(rex::cvar::Lifecycle::kHotReload);
REXCVAR_DEFINE_DOUBLE(fh2_camera_mouse_graus, 0.12, "Input",
                      "Degrees the camera turns per pixel of mouse movement, before mnk_sensitivity")
    .range(0.005, 2.0)
    .lifecycle(rex::cvar::Lifecycle::kHotReload);
REXCVAR_DEFINE_STRING(fh2_camera_mouse_teste, "", "FH2",
                      "Tests: mouse movements, \"seconds:dx:dy,...\" in seconds since the first driving camera")
    .lifecycle(rex::cvar::Lifecycle::kInitOnly);

REXCVAR_DECLARE(double, mnk_sensitivity);

REX_EXTERN(__imp__sub_829C0850);
REX_EXTERN(__imp__sub_829BE430);
REX_EXTERN(__imp__sub_829C6F48);
REX_EXTERN(sub_829B9E60);

namespace {

constexpr float kPi = 3.14159265358979f;

uint32_t LoadU32(const uint8_t* base, uint32_t address) {
  uint32_t value;
  __builtin_memcpy(&value, base + address, sizeof(value));
  return __builtin_bswap32(value);
}
float LoadF32(const uint8_t* base, uint32_t address) {
  const uint32_t bits = LoadU32(base, address);
  float value;
  __builtin_memcpy(&value, &bits, sizeof(value));
  return value;
}
void StoreF32(uint8_t* base, uint32_t address, float value) {
  uint32_t bits;
  __builtin_memcpy(&bits, &value, sizeof(bits));
  bits = __builtin_bswap32(bits);
  __builtin_memcpy(base + address, &bits, sizeof(bits));
}

constexpr uint32_t kCockpitVtable = 0x8209B4F4;  // Camera::CCamCockpit
constexpr uint32_t kDriverVtable = 0x8209B5F4;   // Camera::CCamDriver

std::atomic<bool> g_inside_car{false};  // the last driving camera updated is one of the two inside the car

// The camera of a look state, for every camera but the chase one (which has no vtable there).
bool InsideCar(const uint8_t* base, uint32_t state) {
  const uint32_t vtable = LoadU32(base, state - 0x114);
  return vtable == kCockpitVtable || vtable == kDriverVtable;
}

// The cameras run on one guest thread; only the last write below is read elsewhere.
bool g_active = false;  // the mouse has the camera
float g_yaw = 0.0f;
float g_pitch = 0.0f;
uint32_t g_written_state = 0;  // the look state that holds our angle instead of the game's own
float g_game_angle = 0.0f;     // and the game's own

void RunTest() {
  static const std::string script = REXCVAR_GET(fh2_camera_mouse_teste);
  static size_t position = 0;
  static const auto start = std::chrono::steady_clock::now();
  if (position >= script.size()) return;
  double at = 0;
  float dx = 0, dy = 0;
  int read = 0;
  if (std::sscanf(script.c_str() + position, "%lf:%f:%f%n", &at, &dx, &dy, &read) != 3) {
    position = script.size();
    return;
  }
  if (std::chrono::duration<double>(std::chrono::steady_clock::now() - start).count() < at) return;
  position += size_t(read) + 1;
  rex::input::mnk::AddMouseLook(dx, dy);
  REXLOG_INFO("[camera_mouse] test movement {} {}", dx, dy);
}

}  // namespace

// For the full motion blur (fh2_nativo_desfoque_total, nfsmw_nativo_destinos.cpp), read by the renderer's thread.
bool Fh2CameraInsideCar() {
  return g_inside_car.load(std::memory_order_relaxed);
}

// The stick's read: r3 = look state.
REX_HOOK_RAW(sub_829C0850) {
  const uint32_t state = ctx.r3.u32;
  g_inside_car.store(InsideCar(base, state), std::memory_order_relaxed);
  if (state == g_written_state) {
    StoreF32(base, state + 0x14, g_game_angle);  // the game compares with what it wrote itself
    g_written_state = 0;
  }
  __imp__sub_829C0850(ctx, base);
  if (!REXCVAR_GET(fh2_camera_mouse)) {
    g_active = false;
    return;
  }
  RunTest();
  const auto look = rex::input::mnk::TakeMouseLook();
  const float game_angle = LoadF32(base, state + 0x14);
  if (look.recenter || game_angle != 0.0f || base[state + 0x10] != 0) {
    if (g_active) REXLOG_DEBUG("[camera_mouse] back to the game");
    g_active = false;
    g_yaw = g_pitch = 0.0f;
    return;
  }
  if (look.dx != 0.0f || look.dy != 0.0f) {
    const float scale =
        float(REXCVAR_GET(fh2_camera_mouse_graus) * REXCVAR_GET(mnk_sensitivity)) * kPi / 180.0f;
    g_active = true;
    g_yaw = std::remainder(g_yaw + look.dx * scale, 2.0f * kPi);
    g_pitch = std::clamp(g_pitch + look.dy * scale, -0.35f, 1.1f);
  }
  if (!g_active) return;
  g_game_angle = game_angle;
  g_written_state = state;
  StoreF32(base, state + 0x14, g_yaw);
}

// The current angle follows the wanted one: r3 = look state, r5 = snap to it. Without the steps of 45 degrees, which
// would make the mouse jump between fixed views. The two cameras inside the car have a whole cabin to look at. The hood
// and bumper ones do not: looking back they showed the car hollow and without its roof (PC, 2026-12-28), so past 110
// degrees they keep the game's own views from outside.
REX_HOOK_RAW(sub_829BE430) {
  constexpr float kOutsideLimit = 110.0f * kPi / 180.0f;
  const uint32_t state = ctx.r3.u32;
  bool free = g_active && state == g_written_state && base[state] != 0;
  if (free && std::fabs(g_yaw) > kOutsideLimit) {
    free = InsideCar(base, state);
  }
  if (!free) {
    __imp__sub_829BE430(ctx, base);
    return;
  }
  const uint8_t steps = base[state];
  base[state] = 0;
  __imp__sub_829BE430(ctx, base);
  base[state] = steps;
}

// The chase camera's update: r3 = camera.
REX_HOOK_RAW(sub_829C6F48) {
  const uint32_t camera = ctx.r3.u32;
  __imp__sub_829C6F48(ctx, base);
  if (!g_active || g_pitch == 0.0f || g_written_state != camera + 0x130) return;
  const float x = LoadF32(base, camera + 0xD0) - LoadF32(base, camera + 0xE0);
  const float y = LoadF32(base, camera + 0xD4) - LoadF32(base, camera + 0xE4);
  const float z = LoadF32(base, camera + 0xD8) - LoadF32(base, camera + 0xE8);
  const float flat = std::sqrt(x * x + z * z);
  const float radius = std::sqrt(flat * flat + y * y);
  if (!(flat > 0.01f) || !(radius < 1000.0f)) return;
  const float elevation = std::clamp(std::atan2(y, flat) + g_pitch, -0.2f, 1.3f);
  const float out = radius * std::cos(elevation) / flat;
  StoreF32(base, camera + 0xD0, LoadF32(base, camera + 0xE0) + x * out);
  StoreF32(base, camera + 0xD4, LoadF32(base, camera + 0xE4) + radius * std::sin(elevation));
  StoreF32(base, camera + 0xD8, LoadF32(base, camera + 0xE8) + z * out);
  ctx.r3.u64 = camera;
  sub_829B9E60(ctx, base);
}
