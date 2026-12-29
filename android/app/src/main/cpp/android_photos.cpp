// The photo mode's photos to the gallery: app/src/fh2_fotos.cpp -> GamePhotos.save (Java, MediaStore).

#include <jni.h>

#include <cstdint>

namespace {

JavaVM* g_vm = nullptr;
jclass g_photos = nullptr;  // global ref: a native thread's FindClass does not see the app's classes
jmethodID g_save = nullptr;

}  // namespace

extern "C" JNIEXPORT void JNICALL Java_com_forzahorizon2_android_GamePhotos_nativeStart(JNIEnv* env, jclass type) {
  if (g_save) {
    return;
  }
  env->GetJavaVM(&g_vm);
  g_photos = static_cast<jclass>(env->NewGlobalRef(type));
  g_save = env->GetStaticMethodID(type, "save", "(Ljava/nio/ByteBuffer;IILjava/lang/String;)Z");
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
    g_save = nullptr;
  }
}

// Called on a thread of its own, made for the photo (fh2_fotos.cpp).
extern "C" bool fh2_android_save_photo(const uint8_t* rgba, uint32_t width, uint32_t height, const char* name) {
  if (!g_vm || !g_save) {
    return false;
  }
  JNIEnv* env = nullptr;
  bool attached = false;
  if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
    if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
      return false;
    }
    attached = true;
  }
  bool saved = false;
  jobject pixels = env->NewDirectByteBuffer(const_cast<uint8_t*>(rgba), jlong(width) * height * 4);
  jstring java_name = env->NewStringUTF(name);
  if (pixels && java_name) {
    saved = env->CallStaticBooleanMethod(g_photos, g_save, pixels, jint(width), jint(height), java_name);
  }
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
    saved = false;
  }
  if (java_name) env->DeleteLocalRef(java_name);
  if (pixels) env->DeleteLocalRef(pixels);
  if (attached) {
    g_vm->DetachCurrentThread();
  }
  return saved;
}
