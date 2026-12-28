/**
 * @file        input/mnk/mnk_input_driver.cpp
 * @brief       Keyboard/mouse input driver implementation.
 *
 * @copyright   Copyright (c) 2026 Tom Clay <tomc@tctechstuff.com>
 *              All rights reserved.
 *
 * @license     BSD 3-Clause License
 *              See LICENSE file in the project root for full license text.
 */
#include <rex/input/mnk/mnk_input_driver.h>

#include <rex/cvar.h>
#include <rex/input/input.h>
#include <rex/logging.h>
#include <rex/ui/keybinds.h>
#include <rex/ui/virtual_key.h>
#include <rex/ui/window.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <iterator>
#include <string>
#include <string_view>

REXCVAR_DEFINE_BOOL(mnk_mode, false, "Input", "Enable keyboard/mouse controller emulation");
REXCVAR_DEFINE_BOOL(mnk_mouse, false, "Input",
                    "Use the mouse for the right stick. Off means the right stick comes "
                    "from the keybind_rstick_* keys only");
REXCVAR_DEFINE_DOUBLE(mnk_sensitivity, 1.0, "Input", "Mouse sensitivity for right stick")
    .range(0.01, 10.0);
REXCVAR_DEFINE_DOUBLE(mnk_rampa, 0.15, "Input",
                      "Seconds a key takes to reach the full deflection of an axis or of a trigger "
                      "(0 = instant). A key is a digital input: without this the stick jumps to the "
                      "limit and the car turns at once")
    .range(0.0, 2.0);
REXCVAR_DEFINE_STRING(mnk_preset, "pad", "Input",
                      "Key layout of the keyboard/mouse: 'pad' (the XInput buttons, one key each) "
                      "or 'race' (a driving layout: A/D steer, W throttle, S brake, Space "
                      "handbrake, IJKL d-pad, arrows camera). It only fills the keys the player "
                      "has not changed")
    .allowed({"pad", "race"})
    .lifecycle(rex::cvar::Lifecycle::kInitOnly);

REXCVAR_DEFINE_STRING(keybind_a, "Semicolon,Space", "Input/Keybinds/Controller", "A button");
REXCVAR_DEFINE_STRING(keybind_b, "Quote,Backspace", "Input/Keybinds/Controller", "B button");
REXCVAR_DEFINE_STRING(keybind_x, "L", "Input/Keybinds/Controller", "X button");
REXCVAR_DEFINE_STRING(keybind_y, "P", "Input/Keybinds/Controller", "Y button");
REXCVAR_DEFINE_STRING(keybind_left_trigger, "Q,I", "Input/Keybinds/Controller", "Left trigger");
REXCVAR_DEFINE_STRING(keybind_right_trigger, "E,O", "Input/Keybinds/Controller", "Right trigger");
REXCVAR_DEFINE_STRING(keybind_left_shoulder, "1", "Input/Keybinds/Controller", "Left shoulder");
REXCVAR_DEFINE_STRING(keybind_right_shoulder, "3", "Input/Keybinds/Controller", "Right shoulder");
REXCVAR_DEFINE_STRING(keybind_lstick_up, "W", "Input/Keybinds/Controller", "Left stick up");
REXCVAR_DEFINE_STRING(keybind_lstick_down, "S", "Input/Keybinds/Controller", "Left stick down");
REXCVAR_DEFINE_STRING(keybind_lstick_left, "A", "Input/Keybinds/Controller", "Left stick left");
REXCVAR_DEFINE_STRING(keybind_lstick_right, "D", "Input/Keybinds/Controller", "Left stick right");
REXCVAR_DEFINE_STRING(keybind_lstick_press, "F", "Input/Keybinds/Controller", "Left stick press");
REXCVAR_DEFINE_STRING(keybind_rstick_up, "Up", "Input/Keybinds/Controller", "Right stick up");
REXCVAR_DEFINE_STRING(keybind_rstick_down, "Down", "Input/Keybinds/Controller", "Right stick down");
REXCVAR_DEFINE_STRING(keybind_rstick_left, "Left", "Input/Keybinds/Controller", "Right stick left");
REXCVAR_DEFINE_STRING(keybind_rstick_right, "Right", "Input/Keybinds/Controller",
                      "Right stick right");
REXCVAR_DEFINE_STRING(keybind_rstick_press, "K", "Input/Keybinds/Controller", "Right stick press");
REXCVAR_DEFINE_STRING(keybind_dpad_up, "Shift+Up", "Input/Keybinds/Controller", "D-pad up");
REXCVAR_DEFINE_STRING(keybind_dpad_down, "Shift+Down", "Input/Keybinds/Controller", "D-pad down");
REXCVAR_DEFINE_STRING(keybind_dpad_left, "Shift+Left", "Input/Keybinds/Controller", "D-pad left");
REXCVAR_DEFINE_STRING(keybind_dpad_right, "Shift+Right", "Input/Keybinds/Controller",
                      "D-pad right");
REXCVAR_DEFINE_STRING(keybind_back, "Z,Tab", "Input/Keybinds/Controller", "Back button");
REXCVAR_DEFINE_STRING(keybind_start, "X,Return", "Input/Keybinds/Controller", "Start button");
REXCVAR_DEFINE_STRING(keybind_guide, "", "Input/Keybinds/Controller", "Guide button");

namespace rex::input::mnk {

namespace {

// A single device, so its handle is a constant.
constexpr rex::input::DeviceId kMnkDevice = static_cast<rex::input::DeviceId>(0x4D4E4B00);

// ---- Key layouts (mnk_preset) ------------------------------------------------------------------------------
//
// A key name is one ParseVirtualKey understands (see keybinds.cpp): a letter, a digit, a named
// key, or one of them with a modifier prefix ("Shift+Up"). A bind may list several keys,
// separated by commas; the first one that is down wins.

struct PresetBind {
  const char* cvar;   // the keybind_* cvar that holds the key
  const char* value;  // the key (or keys) of the layout
};

// 'pad': the compiled-in default, one key per XInput button, the way a pad is mapped.
constexpr PresetBind kPadPreset[] = {
    {"keybind_a", "Semicolon,Space"},
    {"keybind_b", "Quote,Backspace"},
    {"keybind_x", "L"},
    {"keybind_y", "P"},
    {"keybind_left_trigger", "Q,I"},
    {"keybind_right_trigger", "E,O"},
    {"keybind_left_shoulder", "1"},
    {"keybind_right_shoulder", "3"},
    {"keybind_lstick_up", "W"},
    {"keybind_lstick_down", "S"},
    {"keybind_lstick_left", "A"},
    {"keybind_lstick_right", "D"},
    {"keybind_lstick_press", "F"},
    {"keybind_rstick_up", "Up"},
    {"keybind_rstick_down", "Down"},
    {"keybind_rstick_left", "Left"},
    {"keybind_rstick_right", "Right"},
    {"keybind_rstick_press", "K"},
    {"keybind_dpad_up", "Shift+Up"},
    {"keybind_dpad_down", "Shift+Down"},
    {"keybind_dpad_left", "Shift+Left"},
    {"keybind_dpad_right", "Shift+Right"},
    {"keybind_back", "Z,Tab"},
    {"keybind_start", "X,Return"},
    {"keybind_guide", ""},
};

// 'race': a driving layout, for a game where the car is steered with the left stick and driven
// with the triggers: A/D steer, W throttle, S brake, Space handbrake, the arrows camera (the
// mouse does that too), IJKL d-pad for the menus, Return start and Escape back.
constexpr PresetBind kRacePreset[] = {
    {"keybind_a", "Space"},
    {"keybind_b", "C"},
    {"keybind_x", "X"},
    {"keybind_y", "Z"},
    {"keybind_left_trigger", "S"},
    {"keybind_right_trigger", "W"},
    {"keybind_left_shoulder", "Q"},
    {"keybind_right_shoulder", "E"},
    {"keybind_lstick_up", ""},
    {"keybind_lstick_down", ""},
    {"keybind_lstick_left", "A"},
    {"keybind_lstick_right", "D"},
    {"keybind_lstick_press", "N"},
    {"keybind_rstick_up", "Up"},
    {"keybind_rstick_down", "Down"},
    {"keybind_rstick_left", "Left"},
    {"keybind_rstick_right", "Right"},
    {"keybind_rstick_press", "M"},
    {"keybind_dpad_up", "I"},
    {"keybind_dpad_down", "K"},
    {"keybind_dpad_left", "J"},
    {"keybind_dpad_right", "L"},
    {"keybind_back", "Escape,Tab"},
    {"keybind_start", "Return"},
    {"keybind_guide", ""},
};

// Fills the keys the player has not chosen: a bind still at its compiled-in default takes the
// layout's value, and the registry's default follows, so that the in-game "Reset" brings the
// layout back and not the compiled-in one.
void ApplyPreset() {
  const std::string preset = REXCVAR_GET(mnk_preset);
  const PresetBind* binds = preset == "race" ? kRacePreset : kPadPreset;
  const size_t count = preset == "race" ? std::size(kRacePreset) : std::size(kPadPreset);
  int applied = 0;
  for (size_t i = 0; i < count; i++) {
    if (rex::cvar::GetFlagSource(binds[i].cvar) != rex::cvar::Source::kDefault) {
      continue;  // the player (a file, the command line) chose this one: the layout leaves it alone
    }
    rex::cvar::SetFlagByName(binds[i].cvar, binds[i].value);
    for (auto& entry : rex::cvar::GetRegistry()) {
      if (entry.name == binds[i].cvar) {
        entry.default_value = binds[i].value;
        break;
      }
    }
    applied++;
  }
  REXLOG_INFO("Keyboard/mouse: layout '{}' applied to {} key(s).", preset, applied);
}

// Bind values are a comma-separated list of alternatives, each optionally
// carrying modifier prefixes: "Q,I" or "Shift+W". Modifier matching is exact,
// so "Up" stays silent while Shift is held and "Shift+Up" stays silent without
// it. That is what lets the D-pad share the arrow keys. A consequence is
// that binding a bare modifier name ("Shift") can never fire, since holding it
// makes the live mask non-zero while the bind wants zero.
constexpr uint8_t kModShift = 1u << 0;
constexpr uint8_t kModCtrl = 1u << 1;
constexpr uint8_t kModAlt = 1u << 2;

uint8_t LiveModifiers(const bool (&key_down)[256]) {
  uint8_t mods = 0;
  if (key_down[static_cast<uint16_t>(rex::ui::VirtualKey::kShift)])
    mods |= kModShift;
  if (key_down[static_cast<uint16_t>(rex::ui::VirtualKey::kControl)])
    mods |= kModCtrl;
  if (key_down[static_cast<uint16_t>(rex::ui::VirtualKey::kMenu)])
    mods |= kModAlt;
  return mods;
}

// Strips leading modifier prefixes off 'token', advancing it to the bare key
// name and returning the mask they require.
uint8_t TakeModifiers(std::string_view& token) {
  uint8_t mods = 0;
  for (;;) {
    size_t plus = token.find('+');
    if (plus == std::string_view::npos || plus == 0) {
      break;
    }
    std::string_view head = token.substr(0, plus);
    uint8_t bit = 0;
    if (head == "Shift") {
      bit = kModShift;
    } else if (head == "Ctrl" || head == "Control") {
      bit = kModCtrl;
    } else if (head == "Alt") {
      bit = kModAlt;
    } else {
      break;
    }
    mods |= bit;
    token.remove_prefix(plus + 1);
  }
  return mods;
}

std::string_view TrimSpaces(std::string_view s) {
  while (!s.empty() && s.front() == ' ') {
    s.remove_prefix(1);
  }
  while (!s.empty() && s.back() == ' ') {
    s.remove_suffix(1);
  }
  return s;
}

bool TokenPressed(const bool (&key_down)[256], std::string_view token, uint8_t live_mods) {
  uint8_t want = TakeModifiers(token);
  if (want != live_mods) {
    return false;
  }
  rex::ui::VirtualKey vk = rex::ui::ParseVirtualKey(token);
  if (vk == rex::ui::VirtualKey::kNone) {
    return false;
  }
  uint16_t idx = static_cast<uint16_t>(vk);
  return idx < 256 && key_down[idx];
}

std::atomic<bool> mouse_look_active{true};

// The camera that takes the mouse itself (TakeMouseLook).
constexpr int64_t kLookOwnerMs = 250;
std::mutex look_mutex;
MouseLook look;
std::atomic<int64_t> look_taken_ms{INT64_MIN / 2};

int64_t NowMs() {
  return std::chrono::duration_cast<std::chrono::milliseconds>(
             std::chrono::steady_clock::now().time_since_epoch())
      .count();
}

bool CameraOwnsMouse() {
  return NowMs() - look_taken_ms.load(std::memory_order_relaxed) < kLookOwnerMs;
}

}  // namespace

void SetMouseLookActive(bool active) {
  mouse_look_active.store(active, std::memory_order_relaxed);
}

bool IsMouseLookActive() {
  return mouse_look_active.load(std::memory_order_relaxed);
}

MouseLook TakeMouseLook() {
  // Movement from before a pause is not the camera's.
  const bool stale = !CameraOwnsMouse();
  look_taken_ms.store(NowMs(), std::memory_order_relaxed);
  std::lock_guard lock(look_mutex);
  MouseLook taken = look;
  look = MouseLook{};
  if (stale || !REXCVAR_GET(mnk_mouse) || !IsMouseLookActive()) {
    return MouseLook{};
  }
  return taken;
}

void AddMouseLook(float dx, float dy) {
  std::lock_guard lock(look_mutex);
  look.dx += dx;
  look.dy += dy;
}

using rex::ui::VirtualKey;

MnkInputDriver::MnkInputDriver(rex::ui::Window* window, size_t window_z_order)
    : InputDriver(window, window_z_order) {}

MnkInputDriver::~MnkInputDriver() {
  // Detach handled by OnClosing; if window outlives the driver, clean up here.
  DetachFromWindow();
}

X_STATUS MnkInputDriver::Setup() {
  // The layout is chosen before the game asks for the first state, so the keys are already in
  // place when the first frame is drawn.
  ApplyPreset();
  return X_STATUS_SUCCESS;
}

void MnkInputDriver::OnWindowAvailable(rex::ui::Window* window) {
  if (window) {
    {
      std::lock_guard lock(state_mutex_);
      attached_window_ = window;
    }
    window->AddInputListener(this, window_z_order());
    window->AddListener(this);
  }
}

void MnkInputDriver::OnClosing(rex::ui::UIEvent&) {
  DetachFromWindow();
}

void MnkInputDriver::DetachFromWindow() {
  rex::ui::Window* window = attached_window_;
  if (!window) {
    return;
  }
  window->app_context().CallInUIThreadSynchronous([this, window] {
    // Detach first so nothing new is queued, then run out what already was.
    {
      std::lock_guard lock(state_mutex_);
      attached_window_ = nullptr;
    }
    if (mouse_capture_update_queued_.load(std::memory_order_relaxed)) {
      window->app_context().ExecutePendingFunctionsFromUIThread();
    }
    ReleaseMouseCaptureFromUIThread(window);
    window->RemoveInputListener(this);
    window->RemoveListener(this);
  });
}

bool MnkInputDriver::IsEnabled() const {
  return REXCVAR_GET(mnk_mode);
}

static bool IsBindPressed(const bool (&key_down)[256], const std::string& cvar_val) {
  const uint8_t live_mods = LiveModifiers(key_down);
  std::string_view rest(cvar_val);
  while (!rest.empty()) {
    size_t comma = rest.find(',');
    std::string_view token = rest.substr(0, comma);
    if (comma == std::string_view::npos) {
      rest = std::string_view();
    } else {
      rest.remove_prefix(comma + 1);
    }
    token = TrimSpaces(token);
    if (!token.empty() && TokenPressed(key_down, token, live_mods)) {
      return true;
    }
  }
  return false;
}

void MnkInputDriver::EnumerateDevices(std::vector<DeviceInfo>& out) {
  // Disabled means no device at all, so it never occupies a guest user slot.
  if (!IsEnabled()) {
    return;
  }
  DeviceInfo info;
  info.id = kMnkDevice;
  info.name = "Keyboard and Mouse";
  info.synthetic = true;
  out.push_back(info);
}

X_RESULT MnkInputDriver::GetDeviceCapabilities(DeviceId id, uint32_t flags,
                                               X_INPUT_CAPABILITIES* out_caps) {
  if (!IsEnabled() || id != kMnkDevice) {
    return X_ERROR_DEVICE_NOT_CONNECTED;
  }
  if (out_caps) {
    std::memset(out_caps, 0, sizeof(*out_caps));
    out_caps->type = 0x01;
    out_caps->sub_type = 0x01;
    out_caps->flags = 0;
    out_caps->gamepad.buttons = 0xFFFF;
    out_caps->gamepad.left_trigger = 0xFF;
    out_caps->gamepad.right_trigger = 0xFF;
    out_caps->gamepad.thumb_lx = static_cast<int16_t>(0x7FFF);
    out_caps->gamepad.thumb_ly = static_cast<int16_t>(0x7FFF);
    out_caps->gamepad.thumb_rx = static_cast<int16_t>(0x7FFF);
    out_caps->gamepad.thumb_ry = static_cast<int16_t>(0x7FFF);
    out_caps->vibration.left_motor_speed = 0xFFFF;
    out_caps->vibration.right_motor_speed = 0xFFFF;
  }
  return X_ERROR_SUCCESS;
}

X_RESULT MnkInputDriver::GetDeviceState(DeviceId id, X_INPUT_STATE* out_state) {
  if (!IsEnabled() || id != kMnkDevice) {
    return X_ERROR_DEVICE_NOT_CONNECTED;
  }

  // Mouse look is opt in. Without this gate, keyboard input alone would hide
  // and lock the cursor, breaking the ImGui overlays.
  QueueMouseCaptureUpdate(IsEnabled() && REXCVAR_GET(mnk_mouse) && mouse_seen_ &&
                          IsMouseLookActive() && has_focus_ && is_active());

  if (!is_active() || !has_focus_) {
    const X_INPUT_GAMEPAD neutral = {};
    if (std::memcmp(&last_gamepad_, &neutral, sizeof(last_gamepad_)) != 0) {
      last_gamepad_ = neutral;
      packet_number_++;
    }
    if (out_state) {
      std::memset(out_state, 0, sizeof(*out_state));
      out_state->packet_number = packet_number_;
    }
    // The game sees a centered stick, so the ramp starts from the center too.
    ramp_lx_ = Ramp{};
    ramp_ly_ = Ramp{};
    ramp_rx_ = Ramp{};
    ramp_ry_ = Ramp{};
    ramp_lt_ = Ramp{};
    ramp_rt_ = Ramp{};
    return X_ERROR_SUCCESS;
  }

  std::lock_guard lock(state_mutex_);

  uint16_t buttons = 0;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_a)))
    buttons |= X_INPUT_GAMEPAD_A;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_b)))
    buttons |= X_INPUT_GAMEPAD_B;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_x)))
    buttons |= X_INPUT_GAMEPAD_X;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_y)))
    buttons |= X_INPUT_GAMEPAD_Y;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_left_shoulder)))
    buttons |= X_INPUT_GAMEPAD_LEFT_SHOULDER;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_right_shoulder)))
    buttons |= X_INPUT_GAMEPAD_RIGHT_SHOULDER;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_lstick_press)))
    buttons |= X_INPUT_GAMEPAD_LEFT_THUMB;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_rstick_press)))
    buttons |= X_INPUT_GAMEPAD_RIGHT_THUMB;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_back)))
    buttons |= X_INPUT_GAMEPAD_BACK;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_start)))
    buttons |= X_INPUT_GAMEPAD_START;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_guide)))
    buttons |= X_INPUT_GAMEPAD_GUIDE;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_dpad_up)))
    buttons |= X_INPUT_GAMEPAD_DPAD_UP;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_dpad_down)))
    buttons |= X_INPUT_GAMEPAD_DPAD_DOWN;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_dpad_left)))
    buttons |= X_INPUT_GAMEPAD_DPAD_LEFT;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_dpad_right)))
    buttons |= X_INPUT_GAMEPAD_DPAD_RIGHT;

  uint8_t lt = IsBindPressed(key_down_, REXCVAR_GET(keybind_left_trigger)) ? 0xFF : 0;
  uint8_t rt = IsBindPressed(key_down_, REXCVAR_GET(keybind_right_trigger)) ? 0xFF : 0;

  int32_t lx = 0;
  int32_t ly = 0;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_lstick_left)))
    lx -= INT16_MAX;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_lstick_right)))
    lx += INT16_MAX;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_lstick_up)))
    ly += INT16_MAX;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_lstick_down)))
    ly -= INT16_MAX;

  int32_t rx = 0;
  int32_t ry = 0;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_rstick_left)))
    rx -= INT16_MAX;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_rstick_right)))
    rx += INT16_MAX;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_rstick_up)))
    ry += INT16_MAX;
  if (IsBindPressed(key_down_, REXCVAR_GET(keybind_rstick_down)))
    ry -= INT16_MAX;

  // The keys are digital: the values walk to what they ask for, so the car turns
  // with the key instead of snapping to the lock.
  const double ramp_seconds = REXCVAR_GET(mnk_rampa);
  const float lx_value = RampValue(ramp_lx_, static_cast<float>(lx), ramp_seconds);
  const float ly_value = RampValue(ramp_ly_, static_cast<float>(ly), ramp_seconds);
  float rx_value = RampValue(ramp_rx_, static_cast<float>(rx), ramp_seconds);
  float ry_value = RampValue(ramp_ry_, static_cast<float>(ry), ramp_seconds);
  const float lt_value = RampValue(ramp_lt_, static_cast<float>(lt), ramp_seconds);
  const float rt_value = RampValue(ramp_rt_, static_cast<float>(rt), ramp_seconds);

  if (REXCVAR_GET(mnk_mouse) && IsMouseLookActive()) {
    // The mouse moves the camera. It is a movement and not a position, so it joins
    // the value the game sees and not the target: the ramp would take it back. The
    // value carries it, so a game that reads the state more than once a frame does
    // not lose the movement, and the ramp brings the camera back to the middle.
    double sensitivity = REXCVAR_GET(mnk_sensitivity);
    constexpr double kBaseScale = 200.0;
    const float dx = static_cast<float>(double(mouse_dx_) * sensitivity * kBaseScale);
    const float dy = static_cast<float>(double(-mouse_dy_) * sensitivity * kBaseScale);
    ramp_rx_.value += dx;
    ramp_rx_.from += dx;
    ramp_ry_.value += dy;
    ramp_ry_.from += dy;
    rx_value = ramp_rx_.value;
    ry_value = ramp_ry_.value;
  }
  // Drained unconditionally: deltas keep accumulating in OnMouseMove while the
  // mouse is off, and toggling it on would otherwise dump the whole backlog
  // into one frame as a camera snap.
  mouse_dx_ = 0.0f;
  mouse_dy_ = 0.0f;

  auto clamp16 = [](float v) -> int16_t {
    return static_cast<int16_t>(std::clamp(v, (float)INT16_MIN, (float)INT16_MAX));
  };

  X_INPUT_GAMEPAD gamepad = {};
  gamepad.buttons = buttons;
  gamepad.left_trigger = static_cast<uint8_t>(std::clamp(lt_value, 0.0f, 255.0f));
  gamepad.right_trigger = static_cast<uint8_t>(std::clamp(rt_value, 0.0f, 255.0f));
  gamepad.thumb_lx = clamp16(lx_value);
  gamepad.thumb_ly = clamp16(ly_value);
  gamepad.thumb_rx = clamp16(rx_value);
  gamepad.thumb_ry = clamp16(ry_value);
  if (std::memcmp(&gamepad, &last_gamepad_, sizeof(gamepad)) != 0) {
    last_gamepad_ = gamepad;
    packet_number_++;
  }

  if (out_state) {
    out_state->packet_number = packet_number_;
    out_state->gamepad = gamepad;
  }
  return X_ERROR_SUCCESS;
}

// The value the game sees: the one the keys ask for, reached over mnk_rampa seconds.
// The time is what drives it, and not the number of reads: the game asks for the
// state several times a frame, and a ramp counted per read would run that many
// times too fast.
float MnkInputDriver::RampValue(Ramp& ramp, float target, double ramp_seconds) {
  const auto now = std::chrono::steady_clock::now();
  if (target != ramp.target) {
    ramp.from = ramp.value;
    ramp.target = target;
    ramp.changed_at = now;
  }
  if (ramp_seconds <= 0.0) {
    ramp.value = target;
    return ramp.value;
  }
  const double elapsed = std::chrono::duration<double>(now - ramp.changed_at).count();
  const double t = std::clamp(elapsed / ramp_seconds, 0.0, 1.0);
  ramp.value = ramp.from + (ramp.target - ramp.from) * static_cast<float>(t);
  return ramp.value;
}

X_RESULT MnkInputDriver::SetDeviceVibration(DeviceId id, X_INPUT_VIBRATION* vibration) {
  if (!IsEnabled() || id != kMnkDevice) {
    return X_ERROR_DEVICE_NOT_CONNECTED;
  }
  return X_ERROR_SUCCESS;
}

X_RESULT MnkInputDriver::GetDeviceKeystroke(DeviceId id, uint32_t flags,
                                            X_INPUT_KEYSTROKE* out_keystroke) {
  if (!IsEnabled() || id != kMnkDevice) {
    return X_ERROR_DEVICE_NOT_CONNECTED;
  }
  std::lock_guard lock(state_mutex_);
  if (keystroke_queue_.empty()) {
    return X_ERROR_EMPTY;
  }
  if (out_keystroke) {
    *out_keystroke = keystroke_queue_.front();
  }
  keystroke_queue_.pop();
  return X_ERROR_SUCCESS;
}

void MnkInputDriver::EnqueueKeystroke(uint16_t vk_pad, bool down) {
  X_INPUT_KEYSTROKE ks = {};
  ks.virtual_key = vk_pad;
  ks.unicode = 0;
  ks.flags = down ? X_INPUT_KEYSTROKE_KEYDOWN : X_INPUT_KEYSTROKE_KEYUP;
  // InputSystem stamps the guest user this device is assigned to.
  ks.user_index = 0;
  ks.hid_code = 0;
  keystroke_queue_.push(ks);
}

void MnkInputDriver::QueueMouseCaptureUpdate(bool should_capture) {
  mouse_capture_requested_.store(should_capture, std::memory_order_relaxed);
  bool already_queued = false;
  if (!mouse_capture_update_queued_.compare_exchange_strong(already_queued, true)) {
    return;
  }
  std::lock_guard lock(state_mutex_);
  if (!attached_window_) {
    mouse_capture_update_queued_.store(false, std::memory_order_relaxed);
    return;
  }
  // Deferred, not CallInUIThread: running inline would re-enter state_mutex_.
  attached_window_->app_context().CallInUIThreadDeferred([this] {
    mouse_capture_update_queued_.store(false, std::memory_order_relaxed);
    ApplyMouseCaptureFromUIThread();
  });
}

void MnkInputDriver::ApplyMouseCaptureFromUIThread() {
  rex::ui::Window* window = attached_window_;
  if (!window) {
    return;
  }
  bool should_capture = mouse_capture_requested_.load(std::memory_order_relaxed);
  if (should_capture == mouse_captured_) {
    return;
  }
  if (!should_capture) {
    ReleaseMouseCaptureFromUIThread(window);
    return;
  }
  mouse_captured_ = true;
  precapture_cursor_visibility_ = window->GetCursorVisibility();
  window->SetCursorVisibility(rex::ui::Window::CursorVisibility::kHidden);
  window->CaptureMouse();
  relative_mouse_mode_ = window->SetRelativeMouseMode(true);
  if (!relative_mouse_mode_) {
    // Without the pointer locked the mouse moves the camera by the distance it
    // travels, and the cursor has to be kept away from the edge of the screen.
    // Android cannot warp the cursor, so the camera stops when the pointer does.
    REXLOG_WARN("Pointer lock unavailable, mouse look falls back to recentering the cursor");
  }
  // Reset deltas to avoid a spike on capture start
  std::lock_guard lock(state_mutex_);
  mouse_dx_ = 0.0f;
  mouse_dy_ = 0.0f;
}

void MnkInputDriver::ReleaseMouseCaptureFromUIThread(rex::ui::Window* window) {
  if (!mouse_captured_) {
    return;
  }
  mouse_captured_ = false;
  window->SetCursorVisibility(precapture_cursor_visibility_);
  window->SetRelativeMouseMode(false);
  relative_mouse_mode_ = false;
  window->ReleaseMouse();
}

void MnkInputDriver::RecenterCursorFromUIThread(int32_t x, int32_t y) {
  rex::ui::Window* window = attached_window_;
  if (!window || mouse_warp_unavailable_) {
    return;
  }
  int32_t width = int32_t(window->GetActualPhysicalWidth());
  int32_t height = int32_t(window->GetActualPhysicalHeight());
  if (width <= 0 || height <= 0) {
    return;
  }
  // Only once the pointer has drifted well off the middle, to keep warps rare.
  if (std::abs(x - width / 2) < width / 4 && std::abs(y - height / 2) < height / 4) {
    return;
  }
  int32_t center_x = 0;
  int32_t center_y = 0;
  if (window->WarpMouseToCenter(center_x, center_y)) {
    prev_mouse_x_ = center_x;
    prev_mouse_y_ = center_y;
  } else if (!mouse_warp_warned_) {
    // Android cannot move the system cursor, so the camera stops when the pointer
    // reaches the edge of the screen. Only worth saying once.
    mouse_warp_warned_ = true;
    mouse_warp_unavailable_ = true;
    REXLOG_WARN("The cursor cannot be moved to the center: the mouse look stops at the edge "
               "of the screen");
  }
}

void MnkInputDriver::SetKeyState(uint16_t vk, bool down) {
  if (vk < 256) {
    key_down_[vk] = down;
  }
}

void MnkInputDriver::OnKeyDown(rex::ui::KeyEvent& e) {
  if (!IsEnabled() || !has_focus_)
    return;
  std::lock_guard lock(state_mutex_);
  uint16_t vk = static_cast<uint16_t>(e.virtual_key());
  SetKeyState(vk, true);
}

void MnkInputDriver::OnKeyUp(rex::ui::KeyEvent& e) {
  if (!IsEnabled())
    return;
  std::lock_guard lock(state_mutex_);
  uint16_t vk = static_cast<uint16_t>(e.virtual_key());
  SetKeyState(vk, false);
}

void MnkInputDriver::OnMouseDown(rex::ui::MouseEvent& e) {
  if (!IsEnabled() || !has_focus_)
    return;
  if (!mouse_seen_.exchange(true)) {
    prev_mouse_x_ = e.x();
    prev_mouse_y_ = e.y();
  }
  std::lock_guard lock(state_mutex_);
  switch (e.button()) {
    case rex::ui::MouseEvent::Button::kLeft:
      SetKeyState(static_cast<uint16_t>(VirtualKey::kLButton), true);
      break;
    case rex::ui::MouseEvent::Button::kRight:
      SetKeyState(static_cast<uint16_t>(VirtualKey::kRButton), true);
      break;
    case rex::ui::MouseEvent::Button::kMiddle:
      SetKeyState(static_cast<uint16_t>(VirtualKey::kMButton), true);
      if (CameraOwnsMouse()) {
        std::lock_guard look_lock(look_mutex);
        look.recenter = true;
      }
      break;
    default:
      break;
  }
}

void MnkInputDriver::OnMouseUp(rex::ui::MouseEvent& e) {
  if (!IsEnabled())
    return;
  std::lock_guard lock(state_mutex_);
  switch (e.button()) {
    case rex::ui::MouseEvent::Button::kLeft:
      SetKeyState(static_cast<uint16_t>(VirtualKey::kLButton), false);
      break;
    case rex::ui::MouseEvent::Button::kRight:
      SetKeyState(static_cast<uint16_t>(VirtualKey::kRButton), false);
      break;
    case rex::ui::MouseEvent::Button::kMiddle:
      SetKeyState(static_cast<uint16_t>(VirtualKey::kMButton), false);
      break;
    default:
      break;
  }
}

void MnkInputDriver::OnMouseMove(rex::ui::MouseEvent& e) {
  if (!IsEnabled() || !has_focus_)
    return;
  int32_t x = e.x();
  int32_t y = e.y();
  if (!mouse_seen_.exchange(true)) {
    // The first event of the mouse: there is no earlier position to measure from yet, and
    // the next read of the state asks for the pointer.
    prev_mouse_x_ = x;
    prev_mouse_y_ = y;
    return;
  }
  {
    std::lock_guard lock(state_mutex_);
    // With the pointer locked the absolute position no longer moves.
    const float dx = relative_mouse_mode_ ? e.dx() : float(x - prev_mouse_x_);
    const float dy = relative_mouse_mode_ ? e.dy() : float(y - prev_mouse_y_);
    if (CameraOwnsMouse()) {
      AddMouseLook(dx, dy);
    } else {
      mouse_dx_ += dx;
      mouse_dy_ += dy;
    }
  }
  prev_mouse_x_ = x;
  prev_mouse_y_ = y;
  // Without a pointer lock the cursor still has to be kept off the edges.
  if (mouse_captured_ && !relative_mouse_mode_) {
    RecenterCursorFromUIThread(x, y);
  }
}

void MnkInputDriver::OnLostFocus(rex::ui::UISetupEvent&) {
  has_focus_ = false;
  // Withdraw the request too, or an update queued before the focus loss grabs
  // the cursor straight back.
  mouse_capture_requested_.store(false, std::memory_order_relaxed);
  {
    std::lock_guard lock(state_mutex_);
    std::memset(key_down_, 0, sizeof(key_down_));
    mouse_dx_ = 0.0f;
    mouse_dy_ = 0.0f;
  }
  if (attached_window_) {
    ReleaseMouseCaptureFromUIThread(attached_window_);
  }
}

void MnkInputDriver::OnGotFocus(rex::ui::UISetupEvent&) {
  has_focus_ = true;
}

}  // namespace rex::input::mnk
