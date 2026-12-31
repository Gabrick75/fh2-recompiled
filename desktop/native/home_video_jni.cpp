// The home page's video on a computer (desktop/launcher HomeVideo.java, which keeps the time): the Android launcher's
// reader and decoder (home_video.h), one of its two streams per handle.
#include "../../android/app/src/main/cpp/home_video.h"

#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstring>
#include <deque>

namespace {

struct Player {
    fh2::AsfReader reader;
    fh2::HomeVideoDecoder decoder;
    bool picture = false;
    int64_t last_picture_ms = 0;  // the clip's length comes from the picture, in both handles
    struct Block {
        int64_t pts_ms;
        std::vector<uint8_t> data;
    };
    std::deque<Block> ready;
};

void Convert(const AVFrame& frame, std::vector<uint8_t>& out) {
    out.resize(size_t(frame.width) * frame.height * 4);
    auto* pixel = reinterpret_cast<uint32_t*>(out.data());
    const auto clamp = [](int v) { return uint32_t(v < 0 ? 0 : v > 255 ? 255 : v); };
    for (int y = 0; y < frame.height; y++) {
        const uint8_t* luma = frame.data[0] + y * frame.linesize[0];
        const uint8_t* cb = frame.data[1] + (y / 2) * frame.linesize[1];
        const uint8_t* cr = frame.data[2] + (y / 2) * frame.linesize[2];
        for (int x = 0; x < frame.width; x++) {
            // BT.601, video range, 16.16 fixed point
            const int c = (luma[x] - 16) * 76309, u = cb[x / 2] - 128, v = cr[x / 2] - 128;
            *pixel++ = clamp((c + 104597 * v) >> 16) << 16 | clamp((c - 25675 * u - 53279 * v) >> 16) << 8 |
                       clamp((c + 132201 * u) >> 16);
        }
    }
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_forzahorizon2_android_HomeVideo_nativeOpen(JNIEnv* env, jclass, jstring path,
                                                                            jlong offset, jlong size, jboolean picture,
                                                                            jintArray format) {
    const char* chars = env->GetStringUTFChars(path, nullptr);
    auto* player = new Player();
    const bool opened = player->reader.Open(chars, offset, size) && player->decoder.Open(player->reader) &&
                        player->reader.video();
    env->ReleaseStringUTFChars(path, chars);
    if (!opened) {
        delete player;
        return 0;
    }
    player->picture = picture;
    const jint values[3] = {player->reader.video()->width, player->reader.video()->height, player->decoder.sample_rate()};
    env->SetIntArrayRegion(format, 0, 3, values);
    return reinterpret_cast<jlong>(player);
}

JNIEXPORT jint JNICALL Java_com_forzahorizon2_android_HomeVideo_nativeNext(JNIEnv* env, jclass, jlong handle,
                                                                           jobject out, jlongArray info) {
    auto* player = reinterpret_cast<Player*>(handle);
    fh2::AsfPacket packet;
    while (player->ready.empty()) {
        if (!player->reader.Next(packet)) {
            const jlong length = player->last_picture_ms + 33;
            env->SetLongArrayRegion(info, 0, 1, &length);
            return 0;
        }
        const bool of_picture = packet.stream == player->reader.video()->number;
        if (of_picture) player->last_picture_ms = std::max(player->last_picture_ms, packet.pts_ms);
        if (of_picture != player->picture) continue;
        player->decoder.Decode(
            packet, !player->picture,
            [&](const AVFrame& frame, int64_t pts) {
                if (frame.format != AV_PIX_FMT_YUV420P) return;
                player->ready.push_back({pts, {}});
                Convert(frame, player->ready.back().data);
            },
            [&](const float* stereo, int frames, int64_t pts) {
                player->ready.push_back({pts, std::vector<uint8_t>(size_t(frames) * 4)});
                auto* sample = reinterpret_cast<int16_t*>(player->ready.back().data.data());
                for (int i = 0; i < frames * 2; i++) {
                    sample[i] = int16_t(std::lround(std::clamp(stereo[i], -1.0f, 1.0f) * 32767.0f));
                }
            });
    }
    const Player::Block block = std::move(player->ready.front());
    player->ready.pop_front();
    const size_t bytes = std::min(block.data.size(), size_t(env->GetDirectBufferCapacity(out)));
    std::memcpy(env->GetDirectBufferAddress(out), block.data.data(), bytes);
    const jlong pts = block.pts_ms;
    env->SetLongArrayRegion(info, 0, 1, &pts);
    return jint(bytes);
}

JNIEXPORT void JNICALL Java_com_forzahorizon2_android_HomeVideo_nativeRewind(JNIEnv*, jclass, jlong handle) {
    auto* player = reinterpret_cast<Player*>(handle);
    player->reader.Rewind();
    player->decoder.Flush();
    player->ready.clear();
}

JNIEXPORT void JNICALL Java_com_forzahorizon2_android_HomeVideo_nativeClose(JNIEnv*, jclass, jlong handle) {
    delete reinterpret_cast<Player*>(handle);
}

}  // extern "C"
