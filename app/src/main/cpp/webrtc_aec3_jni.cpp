#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

#include "api/echo_canceller3_config.h"
#include "api/echo_canceller3_factory.h"
#include "api/echo_control.h"
#include "api/environment.h"
#include "audio_processing/audio_buffer.h"
#include "audio_processing/high_pass_filter.h"
#include "audio_processing/include/audio_processing.h"

namespace {

constexpr const char* kLogTag = "HuberyWebRtcAec3";
constexpr float kPcm16ToFloatScale = 1.0f / 32768.0f;
constexpr float kFloatToPcm16Scale = 32768.0f;

int ChooseInternalSampleRate(int capture_rate, int playback_rate) {
  const int max_rate = std::max(capture_rate, playback_rate);
  if (max_rate <= 16000) {
    return 16000;
  }
  if (max_rate <= 32000) {
    return 32000;
  }
  return 48000;
}

bool IsValidSampleRate(int rate) {
  return rate >= 8000 && rate <= 48000 && (rate % 100) == 0;
}

inline int16_t ReadLe16(const jbyte* p) {
  const auto lo = static_cast<uint16_t>(static_cast<uint8_t>(p[0]));
  const auto hi = static_cast<uint16_t>(static_cast<uint8_t>(p[1]));
  return static_cast<int16_t>(lo | (hi << 8));
}

inline void WriteLe16(jbyte* p, int16_t sample) {
  const auto u = static_cast<uint16_t>(sample);
  p[0] = static_cast<jbyte>(u & 0xFFu);
  p[1] = static_cast<jbyte>((u >> 8) & 0xFFu);
}

class Aec3Session {
 public:
  Aec3Session(int capture_sample_rate, int playback_sample_rate, int initial_delay_ms)
      : capture_sample_rate_(capture_sample_rate),
        playback_sample_rate_(playback_sample_rate),
        internal_rate_(ChooseInternalSampleRate(capture_sample_rate, playback_sample_rate)),
        use_split_bands_(internal_rate_ > 16000),
        capture_frame_samples_(static_cast<size_t>(capture_sample_rate / 100)),
        playback_frame_samples_(static_cast<size_t>(playback_sample_rate / 100)),
        capture_stream_config_(capture_sample_rate, 1),
        playback_stream_config_(playback_sample_rate, 1),
        render_buffer_(playback_sample_rate, 1, internal_rate_, 1, playback_sample_rate, 1),
        capture_buffer_(capture_sample_rate, 1, internal_rate_, 1, capture_sample_rate, 1),
        render_bytes_(playback_frame_samples_ * 2),
        render_float_(playback_frame_samples_),
        capture_bytes_(capture_frame_samples_ * 2),
        capture_float_(capture_frame_samples_) {
    const int clamped_delay_ms = std::clamp(initial_delay_ms, 0, 500);
    webrtc::EchoCanceller3Config config;
    // At internal band rate (80 samples / 4ms block), 4ms per delay unit.
    config.delay.default_delay = static_cast<size_t>(clamped_delay_ms / 4);
    config.delay.num_filters = 6;
    config.filter.initial_state_seconds = 1.0f;
    config.filter.conservative_initial_phase = false;
    config.filter.high_pass_filter_echo_reference = true;

    webrtc::EchoCanceller3Factory factory(config);
    echo_control_ = factory.Create(env_, internal_rate_, 1, 1);
    high_pass_filter_ = std::make_unique<webrtc::HighPassFilter>(internal_rate_, 1);
    if (echo_control_) {
      echo_control_->SetAudioBufferDelay(clamped_delay_ms);
      last_delay_ms_ = clamped_delay_ms;
    }
    __android_log_print(
        ANDROID_LOG_INFO,
        kLogTag,
        "Created AEC3 session capture=%d playback=%d internal=%d delayMs=%d split=%d",
        capture_sample_rate_,
        playback_sample_rate_,
        internal_rate_,
        clamped_delay_ms,
        use_split_bands_ ? 1 : 0);
  }

  size_t capture_frame_bytes() const { return capture_frame_samples_ * 2; }
  size_t playback_frame_bytes() const { return playback_frame_samples_ * 2; }

  bool AnalyzeRender(JNIEnv* env, jbyteArray pcm16_le, jint offset_bytes, jint length_bytes) {
    if (length_bytes != static_cast<jint>(playback_frame_bytes())) {
      return false;
    }
    std::lock_guard<std::mutex> lock(mutex_);
    if (!echo_control_) {
      return false;
    }
    env->GetByteArrayRegion(pcm16_le, offset_bytes, length_bytes, render_bytes_.data());
    if (env->ExceptionCheck()) {
      return false;
    }
    for (size_t i = 0; i < playback_frame_samples_; ++i) {
      const int16_t sample = ReadLe16(&render_bytes_[i * 2]);
      render_float_[i] = static_cast<float>(sample) * kPcm16ToFloatScale;
    }
    const float* render_ptr = render_float_.data();
    render_buffer_.CopyFrom(&render_ptr, playback_stream_config_);
    if (use_split_bands_) {
      render_buffer_.SplitIntoFrequencyBands();
    }
    echo_control_->AnalyzeRender(&render_buffer_);
    return true;
  }

  bool ProcessCapture(
      JNIEnv* env,
      jbyteArray input_pcm16_le,
      jint offset_bytes,
      jint length_bytes,
      jbyteArray output_pcm16_le,
      jint delay_ms) {
    if (length_bytes != static_cast<jint>(capture_frame_bytes())) {
      return false;
    }
    std::lock_guard<std::mutex> lock(mutex_);
    if (!echo_control_ || !high_pass_filter_) {
      return false;
    }
    env->GetByteArrayRegion(input_pcm16_le, offset_bytes, length_bytes, capture_bytes_.data());
    if (env->ExceptionCheck()) {
      return false;
    }
    if (delay_ms >= 0) {
      const int clamped = std::clamp(delay_ms, 0, 500);
      if (clamped != last_delay_ms_) {
        echo_control_->SetAudioBufferDelay(clamped);
        last_delay_ms_ = clamped;
      }
    }
    for (size_t i = 0; i < capture_frame_samples_; ++i) {
      const int16_t sample = ReadLe16(&capture_bytes_[i * 2]);
      capture_float_[i] = static_cast<float>(sample) * kPcm16ToFloatScale;
    }
    const float* in_ptr = capture_float_.data();
    capture_buffer_.CopyFrom(&in_ptr, capture_stream_config_);
    if (use_split_bands_) {
      capture_buffer_.SplitIntoFrequencyBands();
    }
    high_pass_filter_->Process(&capture_buffer_, use_split_bands_);
    echo_control_->AnalyzeCapture(&capture_buffer_);
    echo_control_->ProcessCapture(&capture_buffer_, false);
    if (use_split_bands_) {
      capture_buffer_.MergeFrequencyBands();
    }
    float* out_ptr = capture_float_.data();
    capture_buffer_.CopyTo(capture_stream_config_, &out_ptr);
    for (size_t i = 0; i < capture_frame_samples_; ++i) {
      const float scaled = std::clamp(capture_float_[i] * kFloatToPcm16Scale, -32768.0f, 32767.0f);
      WriteLe16(&capture_bytes_[i * 2], static_cast<int16_t>(std::lround(scaled)));
    }
    env->SetByteArrayRegion(output_pcm16_le, 0, length_bytes, capture_bytes_.data());
    return !env->ExceptionCheck();
  }

  bool GetMetrics(double out_metrics[3]) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!echo_control_) {
      return false;
    }
    const webrtc::EchoControl::Metrics metrics = echo_control_->GetMetrics();
    out_metrics[0] = metrics.echo_return_loss;
    out_metrics[1] = metrics.echo_return_loss_enhancement;
    out_metrics[2] = static_cast<double>(metrics.delay_ms);
    return true;
  }

 private:
  const int capture_sample_rate_;
  const int playback_sample_rate_;
  const int internal_rate_;
  const bool use_split_bands_;
  const size_t capture_frame_samples_;
  const size_t playback_frame_samples_;

  std::mutex mutex_;
  webrtc::Environment env_;
  webrtc::StreamConfig capture_stream_config_;
  webrtc::StreamConfig playback_stream_config_;
  webrtc::AudioBuffer render_buffer_;
  webrtc::AudioBuffer capture_buffer_;
  std::unique_ptr<webrtc::EchoControl> echo_control_;
  std::unique_ptr<webrtc::HighPassFilter> high_pass_filter_;

  std::vector<jbyte> render_bytes_;
  std::vector<float> render_float_;
  std::vector<jbyte> capture_bytes_;
  std::vector<float> capture_float_;
  int last_delay_ms_ = -1;
};

Aec3Session* FromHandle(jlong handle) {
  return reinterpret_cast<Aec3Session*>(handle);
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_hubery_byd_auto_voice_WebRtcAec3Native_nativeCreate(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint capture_sample_rate,
    jint playback_sample_rate,
    jint initial_delay_ms) {
  if (!IsValidSampleRate(capture_sample_rate) || !IsValidSampleRate(playback_sample_rate)) {
    __android_log_print(
        ANDROID_LOG_ERROR,
        kLogTag,
        "Invalid sample rates capture=%d playback=%d",
        capture_sample_rate,
        playback_sample_rate);
    return 0L;
  }
  try {
    auto* session = new Aec3Session(capture_sample_rate, playback_sample_rate, initial_delay_ms);
    return reinterpret_cast<jlong>(session);
  } catch (...) {
    __android_log_print(ANDROID_LOG_ERROR, kLogTag, "Exception creating AEC3 session");
    return 0L;
  }
}

JNIEXPORT void JNICALL
Java_com_hubery_byd_auto_voice_WebRtcAec3Native_nativeDestroy(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle) {
  auto* session = FromHandle(handle);
  delete session;
}

JNIEXPORT jboolean JNICALL
Java_com_hubery_byd_auto_voice_WebRtcAec3Native_nativeAnalyzeRender(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jbyteArray pcm16_le,
    jint offset_bytes,
    jint length_bytes) {
  auto* session = FromHandle(handle);
  if (!session || !pcm16_le || offset_bytes < 0 || length_bytes <= 0) {
    return JNI_FALSE;
  }
  const jsize array_len = env->GetArrayLength(pcm16_le);
  if (offset_bytes > array_len || length_bytes > array_len - offset_bytes) {
    return JNI_FALSE;
  }
  return session->AnalyzeRender(env, pcm16_le, offset_bytes, length_bytes) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_hubery_byd_auto_voice_WebRtcAec3Native_nativeProcessCapture(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jbyteArray input_pcm16_le,
    jint offset_bytes,
    jint length_bytes,
    jbyteArray output_pcm16_le,
    jint delay_ms) {
  auto* session = FromHandle(handle);
  if (!session || !input_pcm16_le || !output_pcm16_le || offset_bytes < 0 || length_bytes <= 0) {
    return JNI_FALSE;
  }
  const jsize input_len = env->GetArrayLength(input_pcm16_le);
  const jsize output_len = env->GetArrayLength(output_pcm16_le);
  if (offset_bytes > input_len || length_bytes > input_len - offset_bytes || output_len < length_bytes) {
    return JNI_FALSE;
  }
  return session->ProcessCapture(env, input_pcm16_le, offset_bytes, length_bytes, output_pcm16_le, delay_ms)
             ? JNI_TRUE
             : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_hubery_byd_auto_voice_WebRtcAec3Native_nativeGetMetrics(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jdoubleArray out_metrics) {
  auto* session = FromHandle(handle);
  if (!session || !out_metrics || env->GetArrayLength(out_metrics) < 3) {
    return JNI_FALSE;
  }
  double metrics[3] = {0.0, 0.0, 0.0};
  if (!session->GetMetrics(metrics)) {
    return JNI_FALSE;
  }
  env->SetDoubleArrayRegion(out_metrics, 0, 3, metrics);
  return env->ExceptionCheck() ? JNI_FALSE : JNI_TRUE;
}

}  // extern "C"
