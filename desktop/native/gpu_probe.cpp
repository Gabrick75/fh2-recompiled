// fh2_gpu_probe: the launcher's GPU test on a computer. Prints a JSON list with every Vulkan GPU, in the order the
// game sees them (its vulkan_device option), each with what the native renderer needs and it lacks.
// A program of its own: a driver that crashes or hangs takes only this one.
#include "../../android/app/src/main/cpp/android_diagnostico.cpp"

#include <cstdio>

extern "C" void* rex_android_open_vulkan(const char*, const char*, const char*, const char*) {
  return dlopen("libvulkan.so.1", RTLD_NOW | RTLD_LOCAL);
}

int main() {
  uint32_t count = 1;
  std::string list = "[";
  for (uint32_t i = 0; i < count; ++i) {
    uint32_t found = 0;
    const std::string gpu = Probe("", "", "", "", i, &found);
    if (!found) break;
    count = found;
    if (i) list += ",\n";
    list += "{\"index\":" + std::to_string(i) + "," + gpu.substr(1);
  }
  std::printf("%s]\n", list.c_str());
}
