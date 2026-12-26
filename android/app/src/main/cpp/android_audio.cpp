// Tells the SDK's audio output whether Bluetooth headphones play the sound (GameActivity watches the devices).

#include <jni.h>

#include <rex/audio/sdl/sdl_audio_driver.h>

extern "C" JNIEXPORT void JNICALL Java_com_forzahorizon2_android_GameActivity_nativeSetBluetoothAudio(
    JNIEnv*, jclass, jboolean connected) {
  rex::audio::sdl::SetBluetoothOutput(connected);
}
