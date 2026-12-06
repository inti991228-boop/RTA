# RTA music engine: libiris_audio.so = audio.cpp (Apache-2.0, C ABI, static) + JNI.
# Only the music families are compiled in, to keep the library small.
#   cmake -S native/audio -B build -DAUDIOCPP_DIR=<audio.cpp checkout> [Android toolchain args]
cmake_minimum_required(VERSION 3.20)
project(iris_audio LANGUAGES C CXX)

set(AUDIOCPP_DIR "" CACHE PATH "audio.cpp source tree")
if (NOT AUDIOCPP_DIR)
    message(FATAL_ERROR "set AUDIOCPP_DIR")
endif()
option(IRIS_AUDIO_HOST_TEST "Also build the host test (needs a JDK for jni.h)" OFF)

set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(AUDIOCPP_BUILD_C_API ON CACHE BOOL "" FORCE)
set(AUDIOCPP_BUILD_C_API_STATIC ON CACHE BOOL "" FORCE)
set(AUDIOCPP_DEPLOYMENT_BUILD ON CACHE BOOL "" FORCE)   # model specs compiled in: no files to ship
set(AUDIOCPP_MODEL_SET custom CACHE STRING "" FORCE)
set(AUDIOCPP_MODELS "stable_audio;ace_step" CACHE STRING "" FORCE)
set(ENGINE_ENABLE_NATIVE_CPU OFF CACHE BOOL "" FORCE)
set(ENGINE_ENABLE_OPENMP OFF CACHE BOOL "" FORCE)
# ggml has its own OpenMP switch (default ON): off, or the library needs libomp.so, which the APK does not ship
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(ENGINE_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(ENGINE_BUILD_TESTS OFF CACHE BOOL "" FORCE)
add_subdirectory(${AUDIOCPP_DIR} audiocpp EXCLUDE_FROM_ALL)

add_library(iris_audio SHARED iris_audio.cpp audio_jni.cpp)
target_link_libraries(iris_audio PRIVATE audiocpp_static)
target_include_directories(iris_audio PRIVATE ${AUDIOCPP_DIR}/include)
set_target_properties(iris_audio PROPERTIES CXX_VISIBILITY_PRESET hidden C_VISIBILITY_PRESET hidden)
if (ANDROID)
    target_link_libraries(iris_audio PRIVATE log android)
    # only the JNI entry points are exported
    target_link_options(iris_audio PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
endif()
if (IRIS_AUDIO_HOST_TEST)
    find_package(JNI REQUIRED)
    target_include_directories(iris_audio PRIVATE ${JNI_INCLUDE_DIRS})
    add_executable(iris_audio_test host_test.cpp iris_audio.cpp)
    target_link_libraries(iris_audio_test PRIVATE audiocpp_static)
    target_include_directories(iris_audio_test PRIVATE ${AUDIOCPP_DIR}/include)
endif()
