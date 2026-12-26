# Local patches to llama.cpp (v1.1.1 snapshot, 2026-12-18)

We vendor a subset of the upstream llama.cpp sources and keep local changes minimal.

## Android bionic compatibility

- `ggml/src/ggml-cpu/expert-pool.cpp` (`cpx_pin`): bionic does not provide
  `pthread_setaffinity_np`; on Android, use `sched_setaffinity(0, ...)` which
  applies to the calling thread.
