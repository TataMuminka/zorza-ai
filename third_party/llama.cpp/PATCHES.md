# Local patches to llama.cpp (v1.1.1 snapshot, 2026-12-18)

We vendor a subset of the upstream llama.cpp sources and keep local changes minimal.

## Android bionic compatibility

- `ggml/src/ggml-cpu/expert-pool.cpp` (`cpx_pin`): bionic does not provide
  `pthread_setaffinity_np`; on Android, use `sched_setaffinity(0, ...)` which
  applies to the calling thread.


## Vulkan shader generator on hosts without ninja on PATH

- `ggml/src/ggml-vulkan/cmake/host-toolchain.cmake.in`: prepends the parent
  build's make program directory (Android SDK CMake's ninja) to PATH so the
  host sub-build of `vulkan-shaders-gen` can find its build tool.

## Old Android Vulkan stubs (API 26)

- `ggml/src/ggml-vulkan/ggml-vulkan.cpp`: calls to `vkGetPhysicalDeviceFeatures2`
  go through the dynamic dispatcher (`VULKAN_HPP_DEFAULT_DISPATCHER`) instead of
  a direct symbol, because the NDK's API 26 `libvulkan.so` stub (minSdk 26) does
  not export Vulkan 1.1 entry points.

## Baseline-only Vulkan shaders option

- `ggml/src/ggml-vulkan/CMakeLists.txt`: new cache option `GGML_VULKAN_SAFE_SHADERS`
  (default OFF). When ON, the glslc extension probes (cooperative matrix,
  bfloat16, float8, integer dot product) are skipped and only baseline shaders
  are built — the PowerVR Vulkan driver (Pixel/Tensor) fails
  `vkCreateComputePipelines` with these extensions and the APK gets much smaller.
