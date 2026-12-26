#include "zerofg/zerofg.h"

#include <cmath>
#include <utility>

#include "algorithm.h"
#include "hud/hud_layer.h"

namespace zerofg {

std::unique_ptr<Interpolator> Interpolator::Create(
    const CreateInfo& create_info, Status* status) {
  const auto fail = [status](Status failure) {
    if (status) {
      *status = failure;
    }
    return std::unique_ptr<Interpolator>();
  };

  if (create_info.vulkan.instance == VK_NULL_HANDLE ||
      create_info.vulkan.physical_device == VK_NULL_HANDLE ||
      create_info.vulkan.device == VK_NULL_HANDLE ||
      create_info.vulkan.get_instance_proc_addr == nullptr ||
      create_info.frame_context_count == 0 ||
      create_info.frame_context_count > 8) {
    return fail(Status::kInvalidArgument);
  }
  if (create_info.mode != Mode::kReallyZero) {
    return fail(Status::kInvalidArgument);
  }

  // Auto takes the generic fast paths the device really has enabled (Modern:
  // half colour, subgroup propagation, hardware cubic); Compat runs the golden
  // forms. QCOM is the Modern backend (no QCOM-specific form measured to pay).
  Backend resolved_backend = create_info.backend;
  if (resolved_backend == Backend::kAuto) {
    resolved_backend = Backend::kModern;
  }
  if (resolved_backend != Backend::kCompat &&
      resolved_backend != Backend::kModern &&
      resolved_backend != Backend::kQcom) {
    return fail(Status::kUnsupported);
  }
  // The ZeroFG floor: an effective Vulkan 1.3 device with synchronization2.
  if (create_info.capabilities.effective_api_version < VK_API_VERSION_1_3 ||
      !create_info.capabilities.synchronization2_enabled) {
    return fail(Status::kUnsupported);
  }
  // The engine has one context whatever the frame context index: the flow's starts are history, and one per index would see only some of the pairs and work from history several pairs old.
  // What must differ per index is only the descriptor sets that bind the Reals and the output: they keep one copy each.
  const uint32_t context_count = 1u;
  std::vector<std::unique_ptr<AlgorithmContext>> contexts;
  contexts.reserve(context_count);
  for (uint32_t i = 0; i < context_count; ++i) {
    CreateInfo context_create_info = create_info;
    context_create_info.backend = resolved_backend;
    Status context_status = Status::kSuccess;
    std::unique_ptr<AlgorithmContext> context = CreateDfContext(context_create_info, &context_status);
    if (!context) {
      return fail(context_status);
    }
    contexts.push_back(std::move(context));
  }

  if (status) {
    *status = Status::kSuccess;
  }
  CreateInfo stored = create_info;
  stored.backend = resolved_backend;
  return std::unique_ptr<Interpolator>(
      new Interpolator(std::move(contexts), create_info.frame_context_count, stored));
}

Interpolator::Interpolator(
    std::vector<std::unique_ptr<AlgorithmContext>> contexts,
    uint32_t frame_context_count, const CreateInfo& create_info)
    : contexts_(std::move(contexts)), frame_context_count_(frame_context_count), create_info_(create_info) {}

Interpolator::~Interpolator() = default;

Status Interpolator::Resize(uint32_t width, uint32_t height,
                            VkFormat input_format,
                            VkFormat output_format) {
  if (contexts_.empty()) {
    return Status::kInvalidArgument;
  }
  for (const auto& context : contexts_) {
    const Status status =
        context->Resize(width, height, input_format, output_format);
    if (status != Status::kSuccess) {
      return status;
    }
  }
  width_ = width;
  height_ = height;
  pair_valid_ = false;
  input_format_ = input_format;
  output_format_ = output_format;
  // The HUD layer follows the new size on its next use.
  if (hud_ && hud_->Resize(width, height, input_format, output_format) != Status::kSuccess) {
    hud_.reset();
    hud_failed_ = true;
  }
  return Status::kSuccess;
}

Status Interpolator::Interpolate(VkCommandBuffer command_buffer,
                                 uint32_t frame_context_index,
                                 const Image& previous,
                                 const Image& current, float phase,
                                 const Image& output) {
  if (frame_context_index >= frame_context_count_) {
    return Status::kInvalidArgument;
  }
  AlgorithmContext* const context = contexts_[contexts_.size() == 1 ? 0 : frame_context_index].get();
  // The same pair as the last record (MFG: another phase of it): both sequences known and equal to that record's, the same geometry,
  // and one context for every index (it holds the pair's work). The engine then records only what depends on the phase.
  // x2 never repeats: two middles of one pair are a host recording the pair again (after a recording it did not submit, say), and that
  // record must be whole, as it always was. Only another phase, or a middle after another phase, is a repeat.
  const bool other_phase = std::abs(phase - 0.5f) > 0.0001f || std::abs(pair_phase_ - 0.5f) > 0.0001f;
  const bool repeat = contexts_.size() == 1 && pair_valid_ && !pair_hud_ && other_phase && previous.sequence != 0 && current.sequence != 0 &&
                      previous.sequence == pair_previous_ && current.sequence == pair_current_ && SameGeometry(previous, pair_geometry_[0]) &&
                      SameGeometry(current, pair_geometry_[1]);
  context->SetPairRepeat(repeat);
  const Status status = context->Interpolate(command_buffer, previous, current, phase, output);
  context->SetPairRepeat(false);
  NotePair(status == Status::kSuccess, false, previous, current, phase);
  return status;
}

void Interpolator::NotePair(bool valid, bool hud, const Image& previous, const Image& current, float phase) {
  pair_valid_ = valid;
  pair_hud_ = hud;
  if (valid) {
    pair_previous_ = previous.sequence;
    pair_current_ = current.sequence;
    pair_phase_ = phase;
    pair_geometry_[0] = previous;
    pair_geometry_[1] = current;
  }
}

bool Interpolator::SameGeometry(const Image& a, const Image& b) {
  return a.width == b.width && a.height == b.height && a.format == b.format && a.active_rect.x == b.active_rect.x &&
         a.active_rect.y == b.active_rect.y && a.active_rect.width == b.active_rect.width && a.active_rect.height == b.active_rect.height;
}

Status Interpolator::Interpolate(VkCommandBuffer command_buffer,
                                 uint32_t frame_context_index,
                                 const Image& previous,
                                 const Image& current, float phase,
                                 const Image& output,
                                 const HudPlanes& previous_hud,
                                 const HudPlanes& current_hud) {
  if (frame_context_index >= frame_context_count_) {
    return Status::kInvalidArgument;
  }
  AlgorithmContext* const context = contexts_[contexts_.size() == 1 ? 0 : frame_context_index].get();
  const auto plain = [&]() { return Interpolate(command_buffer, frame_context_index, previous, current, phase, output); };
  // Every phase (MFG): the first record of a pair takes the HUD out of both Reals; another phase of the same pair (the same rule as the
  // plain path: both sequences known and equal to the last record's, the same geometry, the last record on the layer too, x2's middle
  // never a repeat) reuses those HUD-free pictures, records only what depends on the phase, and puts B's HUD back.
  if (previous_hud.p.image == VK_NULL_HANDLE || previous_hud.w.image == VK_NULL_HANDLE || current_hud.p.image == VK_NULL_HANDLE ||
      current_hud.w.image == VK_NULL_HANDLE || hud_failed_ || width_ == 0) {
    return plain();
  }
  const bool other_phase = std::abs(phase - 0.5f) > 0.0001f || std::abs(pair_phase_ - 0.5f) > 0.0001f;
  const bool repeat = contexts_.size() == 1 && pair_valid_ && pair_hud_ && other_phase && previous.sequence != 0 && current.sequence != 0 &&
                      previous.sequence == pair_previous_ && current.sequence == pair_current_ && SameGeometry(previous, pair_geometry_[0]) &&
                      SameGeometry(current, pair_geometry_[1]);
  if (!hud_) {
    hud_ = HudLayer::Create(create_info_);
    if (!hud_ || hud_->Resize(width_, height_, input_format_, output_format_) != Status::kSuccess) {
      hud_.reset();
      hud_failed_ = true;
      return plain();
    }
  }
  bool repeated = false;
  const Status status = hud_->Record(
      command_buffer, previous, current, previous_hud, current_hud, output, repeat,
      [&](const Image& a, const Image& b, const Image& out, const Image& /*screen*/, bool layer_repeat) {
        repeated = layer_repeat;
        context->SetPairRepeat(layer_repeat);
        const Status s = context->Interpolate(command_buffer, a, b, phase, out);
        context->SetPairRepeat(false);
        return s;
      });
  // A plane that does not fit this pair: the pair without the layer (nothing was recorded for it).
  if (status == Status::kUnsupported && !repeated) return plain();
  // The engine's last record was on the layer's HUD-free pictures (sequence 0): only another phase through the layer repeats it.
  NotePair(status == Status::kSuccess, true, previous, current, phase);
  return status;
}

}  // namespace zerofg
