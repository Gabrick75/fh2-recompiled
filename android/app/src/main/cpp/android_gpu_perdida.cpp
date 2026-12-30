// The GPU lost by its driver: app/src/fh2_gpu_perdida.cpp -> GpuLoss.lost (Java), which tells the player.

#include <jni.h>

namespace {

JavaVM* g_vm = nullptr;
jclass g_type = nullptr;  // global ref: a native thread's FindClass does not see the app's classes
jmethodID g_lost = nullptr;

}  // namespace

extern "C" JNIEXPORT void JNICALL Java_com_forzahorizon2_android_GpuLoss_nativeStart(JNIEnv* env, jclass type) {
  if (g_lost) {
    return;
  }
  env->GetJavaVM(&g_vm);
  g_type = static_cast<jclass>(env->NewGlobalRef(type));
  g_lost = env->GetStaticMethodID(type, "lost", "()V");
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
    g_lost = nullptr;
  }
}

extern "C" void fh2_android_gpu_lost() {
  if (!g_vm || !g_lost) {
    return;
  }
  JNIEnv* env = nullptr;
  bool attached = false;
  if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
    if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
      return;
    }
    attached = true;
  }
  env->CallStaticVoidMethod(g_type, g_lost);
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
  }
  if (attached) {
    g_vm->DetachCurrentThread();
  }
}
