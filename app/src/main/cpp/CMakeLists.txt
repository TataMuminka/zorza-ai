cmake_minimum_required(VERSION 3.22.1)
project(zorza_llama C CXX)

# Make the SDK's ninja (CMAKE_MAKE_PROGRAM) visible on PATH for the
# ExternalProject host sub-build of vulkan-shaders-gen.
if(CMAKE_MAKE_PROGRAM)
    get_filename_component(_zorza_make_dir "${CMAKE_MAKE_PROGRAM}" DIRECTORY)
    set(ENV{PATH} "${_zorza_make_dir}:$ENV{PATH}")
endif()

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Always build native code optimized, even for debug app builds (inference speed).
set(CMAKE_BUILD_TYPE Release CACHE STRING "Build type" FORCE)

# Enable ARMv8.2 dot-product and fp16 kernels for ggml on arm64 phones:
# without them Q4_K matmuls fall back to plain NEON (2-4x slower prompt processing).
if(ANDROID AND CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")
    add_compile_options(-march=armv8.2-a+dotprod+fp16)
    message(STATUS "arm64: enabling armv8.2-a+dotprod+fp16 kernels")
endif()

# llama.cpp as a vendored subproject: only the core library, no tools/tests/examples.
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP      OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI       OFF CACHE BOOL "" FORCE)
set(LLAMA_ALL_WARNINGS   OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP          OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE       OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS    OFF CACHE BOOL "" FORCE)

# Vulkan offload is shipped only in the arm64-v8a library (phones); the
# x86_64 emulator build stays CPU-only to keep the APK smaller.
if(ANDROID AND NOT CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")
    set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
    message(STATUS "Vulkan backend disabled for ABI ${CMAKE_ANDROID_ARCH_ABI}")
endif()

set(LLAMA_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/llama.cpp)
add_subdirectory(${LLAMA_DIR} ${CMAKE_CURRENT_BINARY_DIR}/llama.cpp EXCLUDE_FROM_ALL)

# Multimodal (vision/audio) library from llama.cpp. Video support needs ffmpeg
# subprocesses and is disabled; audio input is not exposed in the app yet.
set(LLAMA_VERSION_BASE "1.1.1")
set(LLAMA_VERSION_MAJOR "1")
set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)
add_subdirectory(${LLAMA_DIR}/tools/mtmd ${CMAKE_CURRENT_BINARY_DIR}/mtmd)

add_library(zorza_llama SHARED llama_jni.cpp)
target_include_directories(zorza_llama PRIVATE ${LLAMA_DIR}/include ${LLAMA_DIR}/ggml/include ${LLAMA_DIR}/tools/mtmd)
target_link_libraries(zorza_llama PRIVATE llama mtmd log)
