cmake_minimum_required(VERSION 3.22.1)

project(hubery_webrtc_aec3 C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(WEBRTC_AEC3_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/webrtc-aec3")

file(GLOB_RECURSE AEC3_SRC
    "${WEBRTC_AEC3_DIR}/src/*.cc"
    "${WEBRTC_AEC3_DIR}/src/*.c"
    "${WEBRTC_AEC3_DIR}/src/*.cpp"
)

# Exclude x86 SIMD sources on non-x86 ABIs
if(NOT (ANDROID_ABI STREQUAL "x86" OR ANDROID_ABI STREQUAL "x86_64"))
    list(FILTER AEC3_SRC EXCLUDE REGEX ".*_avx2\\.cc$")
    list(FILTER AEC3_SRC EXCLUDE REGEX ".*_sse2\\.cc$")
    list(FILTER AEC3_SRC EXCLUDE REGEX ".*_sse\\.cc$")
endif()

# Keep NEON sources only on arm64-v8a; exclude on armeabi-v7a and others
if(NOT (ANDROID_ABI STREQUAL "arm64-v8a"))
    list(FILTER AEC3_SRC EXCLUDE REGEX ".*_neon\\.cc$")
endif()

if(ANDROID)
    list(FILTER AEC3_SRC EXCLUDE REGEX "cpu_features_linux\\.c$")
endif()

add_library(webrtc_aec3_core STATIC ${AEC3_SRC})

target_compile_definitions(webrtc_aec3_core PRIVATE
    WEBRTC_ANDROID
    WEBRTC_POSIX
    RTC_DISABLE_METRICS
)

target_compile_options(webrtc_aec3_core PRIVATE
    -O2
    -fPIC
    -fexceptions
    -Wno-deprecated
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
)

target_include_directories(webrtc_aec3_core PUBLIC
    "${ANDROID_NDK}/sources/android/cpufeatures"
    "${WEBRTC_AEC3_DIR}/src"
    "${WEBRTC_AEC3_DIR}/src/api"
    "${WEBRTC_AEC3_DIR}/src/base/rtc_base"
    "${WEBRTC_AEC3_DIR}/src/base"
    "${WEBRTC_AEC3_DIR}/src/base/system_wrappers/include"
    "${WEBRTC_AEC3_DIR}/src/audio_processing"
    "${WEBRTC_AEC3_DIR}/src/absl"
    "${WEBRTC_AEC3_DIR}/src/base/jsoncpp/include"
    "${WEBRTC_AEC3_DIR}/src/audio_processing/aec3"
    "${WEBRTC_AEC3_DIR}/src/audio_processing/resampler"
    "${WEBRTC_AEC3_DIR}/src/audio_processing/logging"
    "${WEBRTC_AEC3_DIR}/src/audio_processing/include"
    "${WEBRTC_AEC3_DIR}/src/audio_processing/utility"
    "${WEBRTC_AEC3_DIR}/src/rtc_base/experiments"
    "${WEBRTC_AEC3_DIR}/src/common_audio"
    "${WEBRTC_AEC3_DIR}/src/common_audio/third_party/ooura/fft_size_128"
)

set_target_properties(webrtc_aec3_core PROPERTIES LINKER_LANGUAGE CXX)

add_library(hubery_webrtc_aec3 SHARED
    "${CMAKE_CURRENT_SOURCE_DIR}/webrtc_aec3_jni.cpp"
)

target_compile_definitions(hubery_webrtc_aec3 PRIVATE
    WEBRTC_ANDROID
    WEBRTC_POSIX
)

target_compile_options(hubery_webrtc_aec3 PRIVATE
    -O2
    -fPIC
    -fexceptions
    -ffunction-sections
    -fdata-sections
)

find_library(log-lib log)

target_link_libraries(hubery_webrtc_aec3 PRIVATE
    webrtc_aec3_core
    ${log-lib}
)

target_link_options(hubery_webrtc_aec3 PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
    "-Wl,--gc-sections"
)
