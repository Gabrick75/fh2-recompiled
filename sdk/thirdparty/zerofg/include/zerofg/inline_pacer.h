#pragma once

// ZeroFG inline pacer: pacing for hosts that generate inside the game's own present and put the generated frames on the game's
// swapchain (the LSFG-style scheme), instead of running the Independent Presenter.
//
// Presenting the generated frames and the real one back to back in FIFO, with no time, breaks wherever N x the game's rate meets
// the refresh: the queue fills, the present blocks the game, and motion jumps (a 60 fps game at x2 on 60 Hz is halved). This
// class only plans; the host records, acquires and presents. For every real frame B it returns the outputs to present for the
// pair (A, B), in order: each generated frame with the phase to generate at and a desired present time on the vsync grid
// (VK_GOOGLE_display_timing's desiredPresentTime, or VK_EXT_present_timing's target time), and then B on a vsync of its own.
//
// What it keeps from the Independent Presenter:
//   - B is shown at the first vsync at or after issue + L, L being the latency the pairs need (kNeedPercentile of the last 64
//     pairs' need, capped at kLatencyCapNs): Better D's idea;
//   - the generated frames spread over the vsyncs between A's and B's display, each with the phase its own vsync asks for (the
//     display-to-content offset sliding from A's to B's), so an irregular game does not judder (any phase);
//   - B's vsync is reserved, and the generated frames never take more images than the host can acquire without waiting, so the
//     game never waits for a generated frame; N x the game's rate never exceeds the refresh (capacity).
// Validated in the lab's inline_sim.py (testbed/tools/pacing_sim) against FIFO back to back, 2026-11-30, and in ARMSX2 on the
// Adreno 840 (Resident Evil 4, x2, 120 Hz, 2026-12-01): every generated frame shown, smooth, real age ~64 ms against ~50 ms
// for FIFO back to back (which judders 8.3 / 25 ms) and 55-60 ms for the Independent Presenter.
//
// It is the lesser option. The Independent Presenter paces from a device of its own and keeps pacing while the game's GPU is
// saturated; this pacer lives in the game's present, so when the GPU is the limit its readiness grows and the pair's latency
// grows with it (up to kLatencyCapNs), and a generated frame that misses its own vsync takes the first free one it is ready for.
// Only past the cap are generated frames skipped (Plan::skipped). Use it where the presenter cannot be integrated.
//
// A game frame that arrives a refresh early (the next one late) leaves no vsync for the pair's generated frame; B is then held
// one vsync (Plan::held) and the late frame gives it back. DroidDeck at 60 fps on 120 Hz logged ~13 such frames per 10 s, each a
// skipped generated frame before 2026-12-03.
//
// The cap was 60 ms until 2026-12-03. DroidDeck on the Adreno 840 (Resident Evil 4 demo, x2, 60 Hz, hot): readiness ~55 ms and
// a 45 ms source interval need ~80 ms, so every pair hit the 60 ms cap, the generated frame's vsync came before it was ready,
// and the pacer showed 0.4 generated frames a second against 22 real. The same scene with the pacer off showed all of them at a
// real age of 65-80 ms anyway: the cap was trading every generated frame for latency the host did not get back.
// host/inline/README.md has the integration notes.
//
// Besides the planner, two small helpers a host needs: InlineReadiness (when a pair's outputs can make a vsync, from the measured
// GPU completion plus the compositor's lead) and RefreshMeter (the refresh the panel really runs at).
//
// Times are in ns on the clock the presentation engine reports (CLOCK_MONOTONIC on Android). Header-only, no Vulkan.

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>

namespace zerofg {

class InlinePacer {
 public:
  static constexpr uint32_t kMaxOutputs = 4;
  static constexpr uint64_t kLatencyCapNs = 100000000ull;
  static constexpr uint64_t kNeedMarginNs = 1000000ull;
  static constexpr size_t kNeedWindow = 64;
  // The latency is this percentile of the last kNeedWindow pairs' need (95 until 2026-12-03: DroidDeck hot, 80 gives ~1 ms back;
  // a pair above it shows its generated frame on the first vsync it is ready for, or skips it if none is left before B).
  static constexpr uint32_t kNeedPercentile = 80;

  struct Output {
    // 0: present as soon as possible (no vsync grid known yet).
    uint64_t present_ns = 0;
    // Where to generate between A (0) and B (1); 1 for B itself.
    float phase = 1.0f;
    bool real = true;
  };

  struct Plan {
    uint32_t count = 0;
    std::array<Output, kMaxOutputs> outputs = {};
    // The latency the plan aimed at (issue to B's vsync), for the host's overlay or log.
    uint64_t latency_ns = 0;
    // Generated frames the pair wanted and did not get (capacity, images, readiness).
    uint32_t skipped = 0;
    // B was held one vsync for an early frame, so the pair keeps its generated frames.
    bool held = false;
  };

  void SetMultiplier(uint32_t n) {
    n = std::clamp<uint32_t>(n, 1, kMaxOutputs);
    if (n != multiplier_) {
      multiplier_ = n;
      Reset();
    }
  }

  // The refresh and any instant that is a vsync (an actualPresentTime). Call whenever either is known or changes.
  void ObserveVsync(uint64_t period_ns, uint64_t vsync_ns) {
    if (period_ns) period_ns_ = period_ns;
    if (vsync_ns) anchor_ns_ = vsync_ns;
  }

  // A break in the game's frames (pause, menu, a blank frame): the next real frame starts a new history.
  void Reset() {
    have_previous_ = false;
    need_count_ = 0;
    need_next_ = 0;
    typical_interval_ns_ = 0;
  }

  // B was planned for planned_ns and the panel showed it at actual_ns: a later actual moves the next pair's start after it.
  void ObserveRealShown(uint64_t planned_ns, uint64_t actual_ns) {
    ObserveVsync(0, actual_ns);
    if (have_previous_ && planned_ns == previous_display_ns_ && actual_ns > previous_display_ns_) {
      previous_display_ns_ = actual_ns;
    }
  }

  // The real frame B reached the host's present at issue_ns. Its pair's outputs can be on screen no earlier than ready_ns (the
  // generation and copy finished); free_images is how many swapchain images the host can acquire right now without waiting,
  // B's own included.
  Plan PlanPair(uint64_t issue_ns, uint64_t ready_ns, uint32_t free_images) {
    Plan plan;
    ready_ns = std::max(ready_ns, issue_ns);
    const bool first = !have_previous_ || issue_ns <= previous_issue_ns_;
    if (first || multiplier_ < 2) {
      plan.outputs[0] = {period_ns_ ? VsyncAtOrAfter(ready_ns) : 0, 1.0f, true};
      plan.count = 1;
      Remember(issue_ns, plan.outputs[0].present_ns ? plan.outputs[0].present_ns : ready_ns);
      return plan;
    }
    const uint64_t interval = issue_ns - previous_issue_ns_;
    const uint64_t typical = typical_interval_ns_ ? typical_interval_ns_ : interval;
    typical_interval_ns_ = uint64_t(int64_t(typical) + (int64_t(interval) - int64_t(typical)) / 8);
    if (!period_ns_ || !anchor_ns_) {
      // No vsync grid yet: FIFO with phases k / N, the scheme this class replaces, until the host reports one.
      for (uint32_t k = 1; k < multiplier_ && plan.count + 1 < free_images; ++k) {
        plan.outputs[plan.count++] = {0, float(k) / float(multiplier_), false};
      }
      plan.skipped = (multiplier_ - 1) - plan.count;
      plan.outputs[plan.count++] = {0, 1.0f, true};
      Remember(issue_ns, ready_ns);
      return plan;
    }

    // The latency this pair needs: its first generated frame one quantum after A's display, ready in time.
    const double need = double(interval) * (1.0 - 1.0 / double(multiplier_)) + double(ready_ns - issue_ns) +
                        double(kNeedMarginNs);
    needs_[need_next_] = uint64_t(need);
    need_next_ = (need_next_ + 1) % kNeedWindow;
    need_count_ = std::min(need_count_ + 1, kNeedWindow);
    const uint64_t latency = std::min(kLatencyCapNs, NeedPercentile());
    plan.latency_ns = latency;

    uint64_t b_vsync = VsyncAtOrAfter(std::max(issue_ns + latency, ready_ns));
    if (b_vsync <= previous_display_ns_) {
      b_vsync = previous_display_ns_ + period_ns_;
      b_vsync = VsyncAtOrAfter(b_vsync - period_ns_ / 2);
    }
    const auto free_before = [&](uint64_t b) {
      return int64_t(std::llround(double(b - previous_display_ns_) / double(period_ns_))) - 1;
    };
    uint32_t wanted = multiplier_ - 1;
    // An early frame (a refresh or more ahead of the game's cadence; the next one comes late) leaves no vsync between A's
    // display and B's. Hold B one vsync, within the cap, instead of skipping the generated frame: the late frame after it gives
    // the vsync back. A source that is simply faster than the capacity is not early (its typical interval is short too), so its
    // latency never creeps.
    if (free_before(b_vsync) < int64_t(wanted) && interval + period_ns_ / 2 < typical &&
        b_vsync + period_ns_ <= issue_ns + kLatencyCapNs && free_images > 1) {
      b_vsync += period_ns_;
      plan.held = true;
    }
    const uint64_t span = b_vsync - previous_display_ns_;
    const int64_t free_vsyncs = free_before(b_vsync);
    uint32_t n_s = wanted;
    n_s = uint32_t(std::min<int64_t>(n_s, std::max<int64_t>(free_vsyncs, 0)));
    n_s = std::min<uint32_t>(n_s, free_images > 0 ? free_images - 1 : 0);

    const double off_a = double(previous_display_ns_) - double(previous_issue_ns_);
    const double off_b = double(b_vsync) - double(issue_ns);
    for (uint32_t k = 1; k <= n_s; ++k) {
      const double step = double(k) * double(span) / double(n_s + 1);
      uint64_t v = previous_display_ns_ + uint64_t(std::llround(step / double(period_ns_))) * period_ns_;
      // Not ready for its own vsync: the first vsync it is ready for, if that is still before B. Shown a little late with the
      // phase of the vsync it lands on, instead of not at all.
      if (v < ready_ns) v = VsyncAtOrAfter(ready_ns);
      const uint64_t taken = plan.count ? plan.outputs[plan.count - 1].present_ns : previous_display_ns_;
      if (v <= taken) v = taken + period_ns_;
      if (v >= b_vsync) {
        continue;
      }
      // The display-to-content offset slides from A's to B's, so motion keeps one latency across the pair.
      const double off = off_a + double(v - previous_display_ns_) / double(span) * (off_b - off_a);
      double phase = (double(v) - off - double(previous_issue_ns_)) / double(interval);
      phase = std::clamp(phase, 0.0, 1.0);
      plan.outputs[plan.count++] = {v, float(phase), false};
    }
    plan.skipped = wanted - plan.count;
    plan.outputs[plan.count++] = {b_vsync, 1.0f, true};
    Remember(issue_ns, b_vsync);
    return plan;
  }

  uint32_t multiplier() const { return multiplier_; }
  uint64_t period_ns() const { return period_ns_; }

 private:
  uint64_t VsyncAtOrAfter(uint64_t t) const {
    if (!period_ns_ || !anchor_ns_) return t;
    if (t <= anchor_ns_) {
      return anchor_ns_ - (anchor_ns_ - t) / period_ns_ * period_ns_;
    }
    return anchor_ns_ + (t - anchor_ns_ + period_ns_ - 1) / period_ns_ * period_ns_;
  }

  uint64_t NeedPercentile() const {
    std::array<uint64_t, kNeedWindow> sorted = {};
    std::copy(needs_.begin(), needs_.begin() + need_count_, sorted.begin());
    std::sort(sorted.begin(), sorted.begin() + need_count_);
    const size_t rank = (need_count_ * kNeedPercentile + 99) / 100;
    return sorted[std::min(need_count_ - 1, rank ? rank - 1 : 0)];
  }

  void Remember(uint64_t issue_ns, uint64_t display_ns) {
    previous_issue_ns_ = issue_ns;
    previous_display_ns_ = display_ns;
    have_previous_ = true;
  }

  uint32_t multiplier_ = 2;
  uint64_t period_ns_ = 0;
  uint64_t anchor_ns_ = 0;
  bool have_previous_ = false;
  uint64_t previous_issue_ns_ = 0;
  uint64_t previous_display_ns_ = 0;
  // Moving average (1/8) of the source interval, to tell an early frame from a fast source.
  uint64_t typical_interval_ns_ = 0;
  std::array<uint64_t, kNeedWindow> needs_ = {};
  size_t need_count_ = 0;
  size_t need_next_ = 0;
};

// When a pair's outputs can be on screen, as PlanPair's ready_ns = issue_ns + MarginNs(period).
//
// A fixed guess or one learned from late presents does not work: in ARMSX2 the margin learned from lateness climbed to its cap
// and the pacer dropped generated frames it had time for. What works is measuring: the host's present thread waits for each
// pair's fence anyway (host/inline), and the time from the real frame's issue to that fence is how long the game's GPU tail,
// the generation and the copy took. The margin is that time's kCompletionPercentile over the last 64 pairs, plus the lead the
// compositor needs to latch a buffer for a vsync (one refresh, plus kLatchSlackNs): a buffer queued just before a vsync misses
// it. 90 until 2026-12-03; 85 gives ~2 ms back on DroidDeck hot for a few more generated frames shown one vsync late.
class InlineReadiness {
 public:
  static constexpr size_t kWindow = 64;
  static constexpr size_t kMinSamples = 8;
  static constexpr uint64_t kStartNs = 6000000ull;      // until kMinSamples pairs have finished
  static constexpr uint64_t kLatchSlackNs = 2000000ull;
  static constexpr uint32_t kCompletionPercentile = 85;

  // The pair whose real frame was issued at issue_ns finished on the GPU at done_ns (its fence signalled). Any thread; the host
  // serializes the calls with MarginNs.
  void ObserveCompleted(uint64_t issue_ns, uint64_t done_ns) {
    if (!issue_ns || done_ns <= issue_ns) return;
    delays_[next_] = done_ns - issue_ns;
    next_ = (next_ + 1) % kWindow;
    count_ = std::min(count_ + 1, kWindow);
  }

  // Issue to presentable for a vsync, with a refresh of period_ns.
  uint64_t MarginNs(uint64_t period_ns) const { return CompletionNs() + period_ns + kLatchSlackNs; }

  // kCompletionPercentile of the measured completions (kStartNs until kMinSamples).
  uint64_t CompletionNs() const {
    if (count_ < kMinSamples) return kStartNs;
    std::array<uint64_t, kWindow> sorted = {};
    std::copy(delays_.begin(), delays_.begin() + count_, sorted.begin());
    std::sort(sorted.begin(), sorted.begin() + count_);
    const size_t rank = (count_ * kCompletionPercentile + 99) / 100;
    return sorted[std::min(count_ - 1, rank ? rank - 1 : 0)];
  }

  void Reset() {
    count_ = 0;
    next_ = 0;
  }

 private:
  std::array<uint64_t, kWindow> delays_ = {};
  size_t count_ = 0;
  size_t next_ = 0;
};

// The refresh the panel really runs at, from the scanouts the presentation engine reports (actualPresentTime): the shortest of
// the last 32 gaps under 50 ms, as a gap of several vsyncs is a frame held, never shorter than one refresh. The driver's
// refreshDuration can say 120 Hz while the system holds the app at 60 (Android's game frame-rate override, a power mode), and
// planning on the wrong grid misses every other vsync.
class RefreshMeter {
 public:
  static constexpr size_t kWindow = 32;
  static constexpr size_t kMinSamples = 8;
  static constexpr uint64_t kMaxGapNs = 50000000ull;

  void ObserveScanout(uint64_t actual_ns) {
    if (last_ns_ && actual_ns > last_ns_ && actual_ns - last_ns_ < kMaxGapNs) {
      gaps_[next_] = actual_ns - last_ns_;
      next_ = (next_ + 1) % kWindow;
      count_ = std::min(count_ + 1, kWindow);
    }
    last_ns_ = std::max(last_ns_, actual_ns);
  }

  // 0 until kMinSamples gaps were seen.
  uint64_t MeasuredNs() const {
    if (count_ < kMinSamples) return 0;
    return *std::min_element(gaps_.begin(), gaps_.begin() + count_);
  }

  // The refresh to plan on: the driver's, unless the measured one is clearly longer (more than 1.5x).
  uint64_t EffectiveNs(uint64_t driver_ns) const {
    const uint64_t measured = MeasuredNs();
    if (measured && (!driver_ns || measured > driver_ns + driver_ns / 2)) return measured;
    return driver_ns;
  }

  // The newest scanout seen: a vsync instant for InlinePacer::ObserveVsync.
  uint64_t LastScanoutNs() const { return last_ns_; }

  void Reset() {
    count_ = 0;
    next_ = 0;
    last_ns_ = 0;
  }

 private:
  std::array<uint64_t, kWindow> gaps_ = {};
  size_t count_ = 0;
  size_t next_ = 0;
  uint64_t last_ns_ = 0;
};

}  // namespace zerofg
