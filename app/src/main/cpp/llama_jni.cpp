// JNI bridge to llama.cpp for Zorza AI.
// Pull-based API: Kotlin starts a generation with a formatted prompt, then
// pulls token pieces until null is returned.

#include <jni.h>
#include <android/log.h>

#include <atomic>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"
#include "ggml-backend.h"

#define TAG "ZorzaLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_sampler * sampler = nullptr;
    int n_ctx = 0;
    int n_past = 0;
    int generated = 0;
    int max_tokens = 0;
    int finish_reason = 0; // 0 = eog/unknown, 1 = max_tokens limit reached, 2 = stopped/failed
    bool generating = false;
    std::atomic<bool> stop{false};
    std::atomic<bool> abort{false};
    std::string pending_bytes;
    std::vector<llama_token> cached_tokens;
    std::mutex mutex;
};

bool session_abort_callback(void * data) {
    auto * s = static_cast<Session *>(data);
    return s != nullptr && (s->stop.load() || s->abort.load());
}

std::once_flag g_backend_once;

void ensure_backend() {
    std::call_once(g_backend_once, []() { llama_backend_init(); });
}

Session * session_from(jlong handle) {
    return reinterpret_cast<Session *>(handle);
}

std::string jstring_to_string(JNIEnv * env, jstring value) {
    if (value == nullptr) return {};
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

// Emits only complete UTF-8 sequences; an incomplete trailing sequence stays in
// `pending` for the next call. Returns true when something was emitted.
bool take_valid_utf8(std::string & pending, std::string & out) {
    out.clear();
    size_t i = 0;
    const size_t n = pending.size();
    while (i < n) {
        const unsigned char c = static_cast<unsigned char>(pending[i]);
        size_t len;
        if (c < 0x80) len = 1;
        else if ((c >> 5) == 0x6) len = 2;
        else if ((c >> 4) == 0xE) len = 3;
        else if ((c >> 3) == 0x1E) len = 4;
        else { i += 1; continue; }
        if (i + len > n) break;
        out.append(pending, i, len);
        i += len;
    }
    pending.erase(0, i);
    return !out.empty();
}

void free_sampler(Session * s) {
    if (s->sampler != nullptr) {
        llama_sampler_free(s->sampler);
        s->sampler = nullptr;
    }
}

llama_sampler * build_sampler(Session * s, float temperature, int top_k, float top_p, float min_p, float repeat_penalty, uint32_t seed) {
    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    sparams.no_perf = true;
    llama_sampler * chain = llama_sampler_chain_init(sparams);
    if (chain == nullptr) return nullptr;

    if (repeat_penalty > 1.0f) {
        const int n_vocab = llama_vocab_n_tokens(s->vocab);
        llama_sampler_chain_add(chain, llama_sampler_init_penalties(n_vocab, 64, repeat_penalty, 0.0f, 0.0f));
    }
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    } else {
        if (top_k > 0) llama_sampler_chain_add(chain, llama_sampler_init_top_k(top_k));
        if (top_p < 1.0f) llama_sampler_chain_add(chain, llama_sampler_init_top_p(top_p, 1));
        if (min_p > 0.0f) llama_sampler_chain_add(chain, llama_sampler_init_min_p(min_p, 1));
        llama_sampler_chain_add(chain, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(chain, llama_sampler_init_dist(seed));
    }
    return chain;
}

// Decodes `n` tokens starting at *pos, advancing *pos. When want_logits is
// true, logits are requested for the very last token of the sequence.
bool decode_tokens(Session * s, const llama_token * tokens, int n, int & pos, bool want_logits) {
    int i = 0;
    while (i < n) {
        llama_batch_ext * batch = llama_batch_ext_init(s->ctx);
        if (batch == nullptr) return false;

        int count = 0;
        while (i < n) {
            const int idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
            if (idx < 0) {
                if (idx == -1) break; // batch full: process what we have
                LOGE("llama_batch_ext_add_token failed: %d", idx);
                llama_batch_ext_free(batch);
                return false;
            }
            const llama_pos p = static_cast<llama_pos>(pos + count);
            llama_batch_ext_set_pos(batch, idx, &p);
            const bool is_last = (i == n - 1);
            llama_batch_ext_set_output_logits(batch, idx, is_last && want_logits);
            count++;
            i++;
        }

        const int rc = llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, batch);
        llama_batch_ext_free(batch);
        if (rc != 0) {
            LOGE("llama_process failed: %d", rc);
            return false;
        }
        pos += count;
    }
    return true;
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeVersion(JNIEnv * env, jobject /*thiz*/) {
    return env->NewStringUTF(llama_version());
}

static jlong zorza_load_model_impl(
        JNIEnv * env, jobject /*thiz*/, jstring jpath,
        jint n_ctx, jint n_threads, jint n_threads_batch, jint n_gpu_layers, jboolean quantized_kv) {
    ensure_backend();
    const std::string path = jstring_to_string(env, jpath);

    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = n_gpu_layers;
    LOGI("loading model with n_gpu_layers=%d, gpu_offload_supported=%d",
         n_gpu_layers, llama_supports_gpu_offload() ? 1 : 0);

    // CPU-only mode must not touch the GPU at all: restrict the model to the
    // CPU backend device (otherwise ggml's scheduler may still offload host
    // operations to a possibly broken mobile GPU driver, e.g. PowerVR/Vulkan).
    ggml_backend_dev_t cpu_devices[2] = { nullptr, nullptr };
    if (n_gpu_layers == 0) {
        ggml_backend_dev_t cpu_dev = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
        if (cpu_dev != nullptr) {
            cpu_devices[0] = cpu_dev;
            mparams.devices = cpu_devices;
            LOGI("CPU-only mode: model devices restricted to CPU backend");
        }
    }

    llama_model * model = llama_model_load_from_file(path.c_str(), mparams);
    if (model == nullptr) {
        LOGE("failed to load model: %s", path.c_str());
        return 0;
    }

    auto * session = new Session();

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(n_ctx);
    cparams.n_batch = 256;
    cparams.n_ubatch = 128;
    cparams.n_threads = n_threads;
    cparams.n_threads_batch = n_threads_batch;
    cparams.offload_kqv = n_gpu_layers != 0;
    cparams.op_offload = n_gpu_layers != 0;
    if (quantized_kv == JNI_TRUE) {
        cparams.type_k = GGML_TYPE_Q8_0;
        cparams.type_v = GGML_TYPE_Q8_0;
    }
    LOGI("context: quantized_kv=%d", quantized_kv == JNI_TRUE ? 1 : 0);
    cparams.abort_callback = session_abort_callback;
    cparams.abort_callback_data = session;

    llama_context * ctx = llama_init_from_model(model, cparams);
    if (ctx == nullptr) {
        LOGE("failed to create context for: %s", path.c_str());
        llama_model_free(model);
        delete session;
        return 0;
    }

    session->model = model;
    session->ctx = ctx;
    session->vocab = llama_model_get_vocab(model);
    session->n_ctx = static_cast<int>(llama_n_ctx(ctx));
    LOGI("model loaded: %s, n_ctx=%d, threads=%d/%d", path.c_str(), session->n_ctx, n_threads, n_threads_batch);
    static bool logged_sysinfo = false;
    if (!logged_sysinfo) {
        logged_sysinfo = true;
        LOGI("llama system: %s", llama_print_system_info());
    }
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT void JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeFreeModel(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Session * s = session_from(handle);
    if (s == nullptr) return;
    {
        std::lock_guard<std::mutex> lock(s->mutex);
        s->generating = false;
        free_sampler(s);
    }
    if (s->ctx != nullptr) llama_free(s->ctx);
    if (s->model != nullptr) llama_model_free(s->model);
    delete s;
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeModelDesc(JNIEnv * env, jobject /*thiz*/, jlong handle) {
    Session * s = session_from(handle);
    if (s == nullptr) return nullptr;
    char buf[256] = {0};
    llama_model_desc(s->model, buf, sizeof(buf));
    return env->NewStringUTF(buf);
}

extern "C" JNIEXPORT jint JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeContextSize(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Session * s = session_from(handle);
    return s == nullptr ? 0 : s->n_ctx;
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeFormatChat(
        JNIEnv * env, jobject /*thiz*/, jlong handle,
        jobjectArray roles, jobjectArray contents, jboolean add_assistant) {
    Session * s = session_from(handle);
    if (s == nullptr) return nullptr;

    const jsize n = env->GetArrayLength(roles);
    if (env->GetArrayLength(contents) < n) return nullptr;

    std::vector<std::string> role_strs(static_cast<size_t>(n));
    std::vector<std::string> content_strs(static_cast<size_t>(n));
    std::vector<llama_chat_message> msgs(static_cast<size_t>(n));

    for (jsize i = 0; i < n; i++) {
        auto jr = static_cast<jstring>(env->GetObjectArrayElement(roles, i));
        auto jc = static_cast<jstring>(env->GetObjectArrayElement(contents, i));
        role_strs[static_cast<size_t>(i)] = jstring_to_string(env, jr);
        content_strs[static_cast<size_t>(i)] = jstring_to_string(env, jc);
        env->DeleteLocalRef(jr);
        env->DeleteLocalRef(jc);
        msgs[static_cast<size_t>(i)].role = role_strs[static_cast<size_t>(i)].c_str();
        msgs[static_cast<size_t>(i)].content = content_strs[static_cast<size_t>(i)].c_str();
    }

    const char * tmpl = llama_model_chat_template(s->model, nullptr);
    const int32_t needed = llama_chat_apply_template(
            tmpl, msgs.data(), msgs.size(), add_assistant == JNI_TRUE, nullptr, 0);
    if (needed <= 0) return nullptr; // unknown template or failure

    std::string out(static_cast<size_t>(needed), '\0');
    const int32_t written = llama_chat_apply_template(
            tmpl, msgs.data(), msgs.size(), add_assistant == JNI_TRUE, out.data(), needed);
    if (written <= 0) return nullptr;
    out.resize(static_cast<size_t>(written));
    return env->NewStringUTF(out.c_str());
}

static jboolean zorza_start_generation_impl(
        JNIEnv * env, jobject /*thiz*/, jlong handle, jstring jprompt,
        jint max_tokens, jfloat temperature, jint top_k, jfloat top_p, jfloat min_p, jfloat repeat_penalty,
        jint seed) {
    Session * s = session_from(handle);
    if (s == nullptr) return JNI_FALSE;

    const std::string prompt = jstring_to_string(env, jprompt);

    std::lock_guard<std::mutex> lock(s->mutex);
    s->generating = false;
    s->stop.store(false);
    s->abort.store(false);
    free_sampler(s);
    s->pending_bytes.clear();

    std::vector<llama_token> tokens(prompt.size() + 16);
    int n = llama_tokenize(s->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                           tokens.data(), static_cast<int32_t>(tokens.size()),
                           /*add_special*/ true, /*parse_special*/ true);
    if (n < 0) {
        tokens.resize(static_cast<size_t>(-n));
        n = llama_tokenize(s->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                           tokens.data(), static_cast<int32_t>(tokens.size()),
                           /*add_special*/ true, /*parse_special*/ true);
    }
    if (n <= 0) {
        LOGE("tokenize failed: %d", n);
        return JNI_FALSE;
    }
    tokens.resize(static_cast<size_t>(n));

    // Keep the prompt inside the context window: drop oldest tokens if needed.
    const int limit = s->n_ctx - max_tokens;
    const int max_prompt = limit > 16 ? limit : 16;
    if (n > max_prompt) {
        tokens.erase(tokens.begin(), tokens.end() - max_prompt);
        n = max_prompt;
        LOGI("prompt truncated to %d tokens", n);
    }

    // Reuse the KV cache from the previous turn when prompt prefixes match.
    int reuse = 0;
    if (!s->cached_tokens.empty()) {
        const int max_common = std::min(static_cast<int>(s->cached_tokens.size()), n);
        while (reuse < max_common && s->cached_tokens[reuse] == tokens[reuse]) reuse++;
        if (reuse == n) reuse = n - 1; // always leave the last token to decode (need fresh logits)
        if (reuse < 8) reuse = 0;
    }

    int pos = 0;
    if (reuse > 0 && llama_memory_seq_rm(llama_get_memory(s->ctx), 0, reuse, -1)) {
        pos = reuse;
        LOGI("generation start: prompt_tokens=%d, reuse=%d, max_tokens=%d, n_ctx=%d",
             n, reuse, max_tokens, s->n_ctx);
    } else {
        reuse = 0;
        llama_memory_clear(llama_get_memory(s->ctx), true);
        LOGI("generation start: prompt_tokens=%d, reuse=0, max_tokens=%d, n_ctx=%d",
             n, max_tokens, s->n_ctx);
    }
    const int64_t prompt_started_us = llama_time_us();
    const int decode_count = n - reuse;
    if (!decode_tokens(s, tokens.data() + reuse, decode_count, pos, /*want_logits*/ true)) {
        LOGE("prompt decode failed (tokens=%d, reused=%d, n_ctx=%d)", n, reuse, s->n_ctx);
        s->cached_tokens.clear();
        return JNI_FALSE;
    }
    if (decode_count > 0) {
        const int64_t prompt_us = llama_time_us() - prompt_started_us;
        LOGI("prompt decoded: %d tokens in %.2f s (%.1f tok/s), reused=%d",
             decode_count, prompt_us / 1e6, decode_count / (prompt_us / 1e6), reuse);
    }
    s->cached_tokens.assign(tokens.begin(), tokens.end());
    s->n_past = pos;

    const uint32_t useed = seed < 0 ? LLAMA_DEFAULT_SEED : static_cast<uint32_t>(seed);
    s->sampler = build_sampler(s, temperature, top_k, top_p, min_p, repeat_penalty, useed);
    if (s->sampler == nullptr) return JNI_FALSE;

    s->generated = 0;
    s->max_tokens = max_tokens;
    s->finish_reason = 0;
    s->generating = true;
    return JNI_TRUE;
}

static jstring zorza_next_token_impl(JNIEnv * env, jobject /*thiz*/, jlong handle) {
    Session * s = session_from(handle);
    if (s == nullptr) return nullptr;

    std::lock_guard<std::mutex> lock(s->mutex);
    if (!s->generating) return nullptr;

    for (;;) {
        if (s->stop.load() || s->generated >= s->max_tokens) {
            s->finish_reason = s->generated >= s->max_tokens ? 1 : 2;
            s->generating = false;
            return nullptr;
        }

        const llama_token token = llama_sampler_sample(s->sampler, s->ctx, -1);
        if (token == LLAMA_TOKEN_NULL || llama_vocab_is_eog(s->vocab, token)) {
            s->finish_reason = token == LLAMA_TOKEN_NULL ? 2 : 0;
            s->generating = false;
            return nullptr;
        }
        llama_sampler_accept(s->sampler, token);

        char buf[512];
        int len = llama_token_to_piece(s->vocab, token, buf, static_cast<int32_t>(sizeof(buf)), 0, false);
        if (len < 0) {
            const int need = -len;
            if (need > 0 && need <= 65536) {
                std::string big(static_cast<size_t>(need), '\0');
                const int len2 = llama_token_to_piece(s->vocab, token, big.data(), need, 0, false);
                if (len2 > 0) s->pending_bytes.append(big.data(), static_cast<size_t>(len2));
            }
        } else if (len > 0) {
            s->pending_bytes.append(buf, static_cast<size_t>(len));
        }

        int pos = s->n_past;
        if (!decode_tokens(s, &token, 1, pos, /*want_logits*/ true)) {
            const bool aborted = s->stop.load() || s->abort.load();
            LOGE("decode failed: generated=%d, n_past=%d, n_ctx=%d%s",
                 s->generated, s->n_past, s->n_ctx, aborted ? " (aborted)" : "");
            if (!aborted) s->cached_tokens.clear();
            s->finish_reason = 2;
            s->generating = false;
            return nullptr;
        }
        s->n_past = pos;
        s->generated++;

        std::string out;
        if (take_valid_utf8(s->pending_bytes, out)) {
            return env->NewStringUTF(out.c_str());
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeStopGeneration(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Session * s = session_from(handle);
    if (s != nullptr) {
        s->stop.store(true);
        s->abort.store(true);
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeFinishReason(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Session * s = session_from(handle);
    return s == nullptr ? 0 : s->finish_reason;
}

extern "C" JNIEXPORT jint JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeTokensUsed(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    Session * s = session_from(handle);
    return s == nullptr ? 0 : s->n_past;
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeSystemInfo(JNIEnv * env, jobject /*thiz*/) {
    const char * info = llama_print_system_info();
    return env->NewStringUTF(info != nullptr ? info : "");
}

extern "C" JNIEXPORT jboolean JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeSupportsGpuOffload(JNIEnv * /*env*/, jobject /*thiz*/) {
    return llama_supports_gpu_offload() ? JNI_TRUE : JNI_FALSE;
}

// --- exception-safe JNI entry points -------------------------------------
// llama.cpp (Vulkan backend) may throw C++ exceptions from inside compute
// (e.g. vk::Device::createComputePipeline failures on some mobile GPUs).
// Convert them into regular error returns instead of aborting the process.

extern "C" JNIEXPORT jlong JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeLoadModel(
        JNIEnv * env, jobject thiz, jstring jpath,
        jint n_ctx, jint n_threads, jint n_threads_batch, jint n_gpu_layers, jboolean quantized_kv) {
    try {
        return zorza_load_model_impl(env, thiz, jpath, n_ctx, n_threads, n_threads_batch, n_gpu_layers, quantized_kv);
    } catch (const std::exception & e) {
        LOGE("load model exception: %s", e.what());
        return 0;
    } catch (...) {
        LOGE("load model unknown exception");
        return 0;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeStartGeneration(
        JNIEnv * env, jobject thiz, jlong handle, jstring jprompt,
        jint max_tokens, jfloat temperature, jint top_k, jfloat top_p, jfloat min_p, jfloat repeat_penalty,
        jint seed) {
    try {
        return zorza_start_generation_impl(env, thiz, handle, jprompt, max_tokens, temperature,
                                           top_k, top_p, min_p, repeat_penalty, seed);
    } catch (const std::exception & e) {
        LOGE("start generation exception: %s", e.what());
        Session * s = session_from(handle);
        if (s != nullptr) s->generating = false;
        return JNI_FALSE;
    } catch (...) {
        LOGE("start generation unknown exception");
        Session * s = session_from(handle);
        if (s != nullptr) s->generating = false;
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeNextToken(JNIEnv * env, jobject thiz, jlong handle) {
    try {
        return zorza_next_token_impl(env, thiz, handle);
    } catch (const std::exception & e) {
        LOGE("next token exception: %s", e.what());
        Session * s = session_from(handle);
        if (s != nullptr) {
            s->generating = false;
            s->finish_reason = 2;
        }
        return nullptr;
    } catch (...) {
        LOGE("next token unknown exception");
        Session * s = session_from(handle);
        if (s != nullptr) {
            s->generating = false;
            s->finish_reason = 2;
        }
        return nullptr;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeGpuDeviceNames(JNIEnv * env, jobject /*thiz*/) {
    ensure_backend();
    std::string result;
    const size_t count = ggml_backend_dev_count();
    for (size_t i = 0; i < count; i++) {
        ggml_backend_dev_t dev = ggml_backend_dev_get(i);
        if (dev == nullptr) continue;
        const auto type = ggml_backend_dev_type(dev);
        if (type != GGML_BACKEND_DEVICE_TYPE_GPU && type != GGML_BACKEND_DEVICE_TYPE_IGPU) continue;
        const char * name = ggml_backend_dev_name(dev);
        const char * desc = ggml_backend_dev_description(dev);
        if (!result.empty()) result += "; ";
        result += name != nullptr ? name : "gpu";
        result += ": ";
        result += desc != nullptr ? desc : "";
    }
    return env->NewStringUTF(result.c_str());
}
