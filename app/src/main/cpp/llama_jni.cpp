// JNI bridge to llama.cpp for Zorza AI.
// Pull-based API: Kotlin starts a generation with a formatted prompt, then
// pulls token pieces until null is returned.
//
// Audit 1.22 hardening:
//  - sessions live in a registry of std::shared_ptr, so nativeFreeModel cannot
//    free memory still used by an in-flight nextToken/stop call
//  - counters/flags are atomics
//  - UTF-8 <-> UTF-16 conversion at the JNI boundary (no modified UTF-8 mixups)
//  - max_tokens is clamped to the context window; prompt never collapses to 16
//  - exceptions map to finish_reason = 3 (distinguishable from EOG)

#include <jni.h>
#include <android/log.h>
#include <sys/auxv.h>

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

#include "llama.h"
#include "ggml-backend.h"
#include "mtmd.h"
#include "mtmd-helper.h"

#define TAG "ZorzaLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    mtmd_context * mctx = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_sampler * sampler = nullptr;
    int n_ctx = 0;
    std::atomic<int> n_past{0};
    std::atomic<int> generated{0};
    std::atomic<int> max_tokens{0};
    std::atomic<int> finish_reason{0}; // 0 eog, 1 max_tokens, 2 stopped/failed, 3 exception
    std::atomic<bool> generating{false};
    std::atomic<bool> stop{false};
    std::atomic<bool> abort{false};
    std::string pending_bytes;          // protected by mutex
    std::vector<llama_token> cached_tokens; // protected by mutex
    std::mutex mutex;

    ~Session() {
        if (mctx != nullptr) {
            mtmd_free(mctx);
            mctx = nullptr;
        }
        if (sampler != nullptr) {
            llama_sampler_free(sampler);
            sampler = nullptr;
        }
        if (ctx != nullptr) {
            llama_free(ctx);
            ctx = nullptr;
        }
        if (model != nullptr) {
            llama_model_free(model);
            model = nullptr;
        }
    }
};

// Registry of live sessions. Handles are raw Session pointers used as keys;
// callers hold a shared_ptr for the duration of their native call, so a
// concurrent nativeFreeModel only drops the map entry and the memory is
// released when the last user finishes.
std::mutex g_registry_mutex;
std::unordered_map<jlong, std::shared_ptr<Session>> g_sessions;

std::shared_ptr<Session> session_from(jlong handle) {
    if (handle == 0) return nullptr;
    std::lock_guard<std::mutex> lock(g_registry_mutex);
    auto it = g_sessions.find(handle);
    return it == g_sessions.end() ? nullptr : it->second;
}

void register_session(Session * s) {
    std::lock_guard<std::mutex> lock(g_registry_mutex);
    g_sessions[reinterpret_cast<jlong>(s)] = std::shared_ptr<Session>(s);
}

std::shared_ptr<Session> unregister_session(jlong handle) {
    std::lock_guard<std::mutex> lock(g_registry_mutex);
    auto it = g_sessions.find(handle);
    if (it == g_sessions.end()) return nullptr;
    std::shared_ptr<Session> s = it->second;
    g_sessions.erase(it);
    return s;
}

std::atomic<bool> g_logged_sysinfo{false};

bool session_abort_callback(void * data) {
    auto * s = static_cast<Session *>(data);
    return s != nullptr && (s->stop.load() || s->abort.load());
}

std::once_flag g_backend_once;

void ensure_backend() {
    std::call_once(g_backend_once, []() { llama_backend_init(); });
}

// --- UTF-8 <-> UTF-16 at the JNI boundary ----------------------------------

void append_utf8(std::string & out, uint32_t cp) {
    if (cp <= 0x7F) {
        out.push_back(static_cast<char>(cp));
    } else if (cp <= 0x7FF) {
        out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp <= 0xFFFF) {
        out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else {
        out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    }
}

/** Java String -> standard UTF-8 (handles surrogate pairs, unlike GetStringUTFChars). */
std::string jstring_to_string(JNIEnv * env, jstring value) {
    if (value == nullptr) return {};
    const jsize len = env->GetStringLength(value);
    const jchar * chars = env->GetStringChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string out;
    out.reserve(static_cast<size_t>(len) * 2);
    for (jsize i = 0; i < len; i++) {
        uint32_t cp = chars[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < len) {
            const uint32_t lo = chars[i + 1];
            if (lo >= 0xDC00 && lo <= 0xDFFF) {
                cp = 0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00);
                i++;
            }
        }
        append_utf8(out, cp);
    }
    env->ReleaseStringChars(value, chars);
    return out;
}

/** Standard UTF-8 -> Java String (via UTF-16 jchar array; invalid bytes -> U+FFFD). */
jstring string_to_jstring(JNIEnv * env, const std::string & s) {
    std::vector<jchar> out;
    out.reserve(s.size());
    size_t i = 0;
    const size_t n = s.size();
    while (i < n) {
        const unsigned char c = static_cast<unsigned char>(s[i]);
        uint32_t cp = 0xFFFD;
        size_t len = 0;
        if (c < 0x80) { cp = c; len = 1; }
        else if ((c >> 5) == 0x6) { len = 2; }
        else if ((c >> 4) == 0xE) { len = 3; }
        else if ((c >> 3) == 0x1E) { len = 4; }
        else { i += 1; out.push_back(0xFFFD); continue; }

        if (i + len > n) { i = n; out.push_back(0xFFFD); break; }
        bool ok = true;
        for (size_t k = 1; k < len; k++) {
            if ((static_cast<unsigned char>(s[i + k]) & 0xC0) != 0x80) { ok = false; break; }
        }
        if (ok && len >= 2) {
            if (len == 2) cp = ((static_cast<uint32_t>(s[i]) & 0x1F) << 6) | (static_cast<unsigned char>(s[i + 1]) & 0x3F);
            else if (len == 3) cp = ((static_cast<uint32_t>(s[i]) & 0x0F) << 12) |
                                    ((static_cast<unsigned char>(s[i + 1]) & 0x3F) << 6) |
                                    (static_cast<unsigned char>(s[i + 2]) & 0x3F);
            else cp = ((static_cast<uint32_t>(s[i]) & 0x07) << 18) |
                      ((static_cast<unsigned char>(s[i + 1]) & 0x3F) << 12) |
                      ((static_cast<unsigned char>(s[i + 2]) & 0x3F) << 6) |
                      (static_cast<unsigned char>(s[i + 3]) & 0x3F);
        }
        if (!ok) { i += 1; out.push_back(0xFFFD); continue; }

        if (cp <= 0xFFFF) {
            out.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            out.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            out.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        }
        i += len;
    }
    return env->NewString(out.data(), static_cast<jsize>(out.size()));
}

// Emits only complete, valid UTF-8 sequences; an incomplete trailing sequence
// stays in `pending` for the next call. Invalid bytes become U+FFFD.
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
        else { out.append("\xEF\xBF\xBD"); i += 1; continue; }
        if (i + len > n) break;
        bool ok = true;
        for (size_t k = 1; k < len; k++) {
            if ((static_cast<unsigned char>(pending[i + k]) & 0xC0) != 0x80) { ok = false; break; }
        }
        if (!ok) { out.append("\xEF\xBF\xBD"); i += 1; continue; }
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

llama_sampler * build_sampler(const std::shared_ptr<Session> & s, float temperature, int top_k, float top_p, float min_p, float repeat_penalty, uint32_t seed) {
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
bool decode_tokens(const std::shared_ptr<Session> & s, const llama_token * tokens, int n, int & pos, bool want_logits) {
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
    return string_to_jstring(env, llama_version());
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
    session->model = model;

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
        delete session; // destructor frees the model
        return 0;
    }

    session->ctx = ctx;
    session->vocab = llama_model_get_vocab(model);
    session->n_ctx = static_cast<int>(llama_n_ctx(ctx));
    LOGI("model loaded: %s, n_ctx=%d, threads=%d/%d", path.c_str(), session->n_ctx, n_threads, n_threads_batch);
    if (!g_logged_sysinfo.exchange(true)) {
        LOGI("llama system: %s", llama_print_system_info());
    }
    register_session(session);
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT void JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeFreeModel(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto s = unregister_session(handle);
    if (!s) return;
    {
        std::lock_guard<std::mutex> lock(s->mutex);
        s->generating.store(false);
        s->stop.store(true);
        s->abort.store(true);
        free_sampler(s.get());
    }
    // shared_ptr releases the Session (ctx/model) when no in-flight call uses it.
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeModelDesc(JNIEnv * env, jobject /*thiz*/, jlong handle) {
    auto s = session_from(handle);
    if (!s) return nullptr;
    char buf[256] = {0};
    llama_model_desc(s->model, buf, sizeof(buf));
    return string_to_jstring(env, buf);
}

extern "C" JNIEXPORT jint JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeContextSize(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto s = session_from(handle);
    return s ? s->n_ctx : 0;
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeFormatChat(
        JNIEnv * env, jobject /*thiz*/, jlong handle,
        jobjectArray roles, jobjectArray contents, jboolean add_assistant) {
    auto s = session_from(handle);
    if (!s) return nullptr;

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
    return string_to_jstring(env, out);
}

static jboolean zorza_start_generation_impl(
        JNIEnv * env, jobject /*thiz*/, jlong handle, jstring jprompt,
        jint max_tokens, jfloat temperature, jint top_k, jfloat top_p, jfloat min_p, jfloat repeat_penalty,
        jint seed) {
    auto s = session_from(handle);
    if (!s) return JNI_FALSE;

    const std::string prompt = jstring_to_string(env, jprompt);

    std::lock_guard<std::mutex> lock(s->mutex);
    s->generating.store(false);
    s->stop.store(false);
    s->abort.store(false);
    free_sampler(s.get());
    s->pending_bytes.clear();

    // Clamp the answer budget so the prompt keeps a reasonable window
    // (audit: maxTokens >= n_ctx used to squeeze the prompt down to 16 tokens).
    const int max_allowed = s->n_ctx > 128 ? s->n_ctx - 64 : 64;
    int effective_max = max_tokens;
    if (effective_max > max_allowed) effective_max = max_allowed;
    if (effective_max < 16) effective_max = 16;
    if (effective_max != max_tokens) {
        LOGI("max_tokens clamped: %d -> %d (n_ctx=%d)", max_tokens, effective_max, s->n_ctx);
    }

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
    const int max_prompt = s->n_ctx - effective_max > 64 ? s->n_ctx - effective_max : 64;
    if (n > max_prompt) {
        tokens.erase(tokens.begin(), tokens.end() - max_prompt);
        n = max_prompt;
        LOGI("prompt truncated to %d tokens (n_ctx=%d, max_tokens=%d)", n, s->n_ctx, effective_max);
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
             n, reuse, effective_max, s->n_ctx);
    } else {
        reuse = 0;
        llama_memory_clear(llama_get_memory(s->ctx), true);
        LOGI("generation start: prompt_tokens=%d, reuse=0, max_tokens=%d, n_ctx=%d",
             n, effective_max, s->n_ctx);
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
    s->n_past.store(pos);

    const uint32_t useed = seed < 0 ? LLAMA_DEFAULT_SEED : static_cast<uint32_t>(seed);
    s->sampler = build_sampler(s, temperature, top_k, top_p, min_p, repeat_penalty, useed);
    if (s->sampler == nullptr) return JNI_FALSE;

    s->generated.store(0);
    s->max_tokens.store(effective_max);
    s->finish_reason.store(0);
    s->generating.store(true);
    return JNI_TRUE;
}

static jstring zorza_next_token_impl(JNIEnv * env, jobject /*thiz*/, jlong handle) {
    auto s = session_from(handle);
    if (!s) return nullptr;

    std::lock_guard<std::mutex> lock(s->mutex);
    if (!s->generating.load()) return nullptr;

    for (;;) {
        if (s->stop.load() || s->generated.load() >= s->max_tokens.load()) {
            s->finish_reason.store(s->generated.load() >= s->max_tokens.load() ? 1 : 2);
            s->generating.store(false);
            if (!s->pending_bytes.empty()) {
                s->pending_bytes.clear();
                return string_to_jstring(env, "\xEF\xBF\xBD");
            }
            return nullptr;
        }

        const llama_token token = llama_sampler_sample(s->sampler, s->ctx, -1);
        if (token == LLAMA_TOKEN_NULL || llama_vocab_is_eog(s->vocab, token)) {
            s->finish_reason.store(token == LLAMA_TOKEN_NULL ? 2 : 0);
            s->generating.store(false);
            if (!s->pending_bytes.empty()) {
                s->pending_bytes.clear();
                return string_to_jstring(env, "\xEF\xBF\xBD");
            }
            return nullptr;
        }
        // NOTE: llama_sampler_sample() already accepts the sampled token.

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

        int pos = s->n_past.load();
        if (!decode_tokens(s, &token, 1, pos, /*want_logits*/ true)) {
            const bool aborted = s->stop.load() || s->abort.load();
            LOGE("decode failed: generated=%d, n_past=%d, n_ctx=%d%s",
                 s->generated.load(), s->n_past.load(), s->n_ctx, aborted ? " (aborted)" : "");
            if (!aborted) s->cached_tokens.clear();
            s->finish_reason.store(2);
            s->generating.store(false);
            return nullptr;
        }
        s->n_past.store(pos);
        s->generated.fetch_add(1);

        std::string out;
        if (take_valid_utf8(s->pending_bytes, out)) {
            return string_to_jstring(env, out);
        }
    }
}

extern "C" JNIEXPORT void JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeStopGeneration(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto s = session_from(handle);
    if (s) {
        s->stop.store(true);
        s->abort.store(true);
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeFinishReason(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto s = session_from(handle);
    return s ? s->finish_reason.load() : 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeTokensUsed(JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto s = session_from(handle);
    return s ? s->n_past.load() : 0;
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeSystemInfo(JNIEnv * env, jobject /*thiz*/) {
    const char * info = llama_print_system_info();
    return string_to_jstring(env, info != nullptr ? info : "");
}

extern "C" JNIEXPORT jboolean JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeSupportsGpuOffload(JNIEnv * /*env*/, jobject /*thiz*/) {
    return llama_supports_gpu_offload() ? JNI_TRUE : JNI_FALSE;
}

// arm64 library is built with -march=armv8.2-a+dotprod+fp16; ARMv8.0/8.1
// devices would get SIGILL, so the loader is gated on HWCAP features.
extern "C" JNIEXPORT jboolean JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeCpuSupported(JNIEnv * /*env*/, jobject /*thiz*/) {
#if defined(__aarch64__)
    const unsigned long hwcap = getauxval(AT_HWCAP);
    const unsigned long HWCAP_ASIMDHP_BIT = 1UL << 10; // fp16 arithmetic
    const unsigned long HWCAP_ASIMDDP_BIT = 1UL << 20; // dot product
    return (hwcap & HWCAP_ASIMDHP_BIT) && (hwcap & HWCAP_ASIMDDP_BIT) ? JNI_TRUE : JNI_FALSE;
#else
    return JNI_TRUE;
#endif
}

extern "C" JNIEXPORT jboolean JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeInitMtmd(JNIEnv * env, jobject /*thiz*/, jlong handle, jstring jmmproj, jint n_threads) {
    try {
        ensure_backend();
        auto s = session_from(handle);
        if (!s) return JNI_FALSE;
        const std::string path = jstring_to_string(env, jmmproj);
        std::lock_guard<std::mutex> lock(s->mutex);
        if (s->mctx != nullptr) {
            mtmd_free(s->mctx);
            s->mctx = nullptr;
        }
        mtmd_context_params params = mtmd_context_params_default();
        params.use_gpu = false;
        params.n_threads = n_threads;
        params.print_timings = false;
        params.warmup = false;
        mtmd_context * m = mtmd_init_from_file(path.c_str(), s->model, params);
        if (m == nullptr) {
            LOGE("mtmd init failed: %s", path.c_str());
            return JNI_FALSE;
        }
        if (!mtmd_support_vision(m)) {
            LOGE("mtmd projector has no vision support: %s", path.c_str());
            mtmd_free(m);
            return JNI_FALSE;
        }
        s->mctx = m;
        LOGI("mtmd vision projector loaded: %s", path.c_str());
        return JNI_TRUE;
    } catch (const std::exception & e) {
        LOGE("mtmd init exception: %s", e.what());
        return JNI_FALSE;
    } catch (...) {
        LOGE("mtmd init unknown exception");
        return JNI_FALSE;
    }
}

static jboolean zorza_start_generation_images_impl(
        JNIEnv * env, jobject /*thiz*/, jlong handle, jstring jprompt, jobjectArray jpaths,
        jint max_tokens, jfloat temperature, jint top_k, jfloat top_p, jfloat min_p, jfloat repeat_penalty,
        jint seed) {
    auto s = session_from(handle);
    if (!s) return JNI_FALSE;
    const std::string prompt = jstring_to_string(env, jprompt);
    const jsize n_images = jpaths != nullptr ? env->GetArrayLength(jpaths) : 0;
    if (n_images <= 0 || n_images > 4) return JNI_FALSE;

    std::vector<std::vector<unsigned char>> buffers;
    buffers.reserve(static_cast<size_t>(n_images));
    for (jsize i = 0; i < n_images; i++) {
        auto jpath = static_cast<jstring>(env->GetObjectArrayElement(jpaths, i));
        const std::string path = jstring_to_string(env, jpath);
        if (jpath != nullptr) env->DeleteLocalRef(jpath);
        FILE * f = fopen(path.c_str(), "rb");
        if (f == nullptr) {
            LOGE("image open failed: %s", path.c_str());
            return JNI_FALSE;
        }
        std::vector<unsigned char> buf;
        unsigned char tmp[65536];
        size_t got;
        while ((got = fread(tmp, 1, sizeof(tmp), f)) > 0) {
            buf.insert(buf.end(), tmp, tmp + got);
            if (buf.size() > 25u * 1024u * 1024u) {
                fclose(f);
                LOGE("image too large: %s", path.c_str());
                return JNI_FALSE;
            }
        }
        fclose(f);
        if (buf.empty()) return JNI_FALSE;
        buffers.push_back(std::move(buf));
    }

    std::lock_guard<std::mutex> lock(s->mutex);
    if (s->mctx == nullptr) {
        LOGE("multimodal prompt requested but no mmproj projector is loaded");
        s->finish_reason.store(2);
        return JNI_FALSE;
    }
    s->generating.store(false);
    s->stop.store(false);
    s->abort.store(false);
    free_sampler(s.get());
    s->pending_bytes.clear();

    const int max_allowed = s->n_ctx > 128 ? s->n_ctx - 64 : 64;
    int effective_max = max_tokens;
    if (effective_max > max_allowed) effective_max = max_allowed;
    if (effective_max < 16) effective_max = 16;

    mtmd_helper_init_opt opt = mtmd_helper_init_opt_default();
    std::vector<mtmd_bitmap *> bitmaps;
    bitmaps.reserve(buffers.size());
    auto cleanup_bitmaps = [&bitmaps]() {
        for (mtmd_bitmap * b : bitmaps) {
            if (b != nullptr) mtmd_bitmap_free(b);
        }
        bitmaps.clear();
    };
    for (auto & buf : buffers) {
        mtmd_helper_bitmap_wrapper wrapper = mtmd_helper_bitmap_init_from_buf(s->mctx, buf.data(), buf.size(), false, opt);
        if (wrapper.bitmap == nullptr) {
            cleanup_bitmaps();
            LOGE("image decode failed (unsupported format?)");
            return JNI_FALSE;
        }
        bitmaps.push_back(wrapper.bitmap);
    }
    mtmd_input_text input;
    input.text = prompt.c_str();
    input.text_len = prompt.size();
    input.add_special = true;
    input.parse_special = true;
    mtmd_input_chunks * chunks = mtmd_input_chunks_init();
    if (chunks == nullptr) {
        cleanup_bitmaps();
        return JNI_FALSE;
    }
    int rc = mtmd_tokenize(s->mctx, chunks, &input, bitmaps.data(), bitmaps.size());
    cleanup_bitmaps();
    if (rc != 0) {
        mtmd_input_chunks_free(chunks);
        LOGE("mtmd_tokenize failed: %d", rc);
        return JNI_FALSE;
    }
    const size_t n_tokens = mtmd_helper_get_n_tokens(chunks);
    if (static_cast<int>(n_tokens) + effective_max > s->n_ctx) {
        LOGE("multimodal prompt too large: tokens=%zu, n_ctx=%d, max_tokens=%d", n_tokens, s->n_ctx, effective_max);
        mtmd_input_chunks_free(chunks);
        s->finish_reason.store(2);
        return JNI_FALSE;
    }
    llama_memory_clear(llama_get_memory(s->ctx), true);
    llama_pos new_n_past = 0;
    const int64_t started_us = llama_time_us();
    rc = mtmd_helper_eval_chunks(s->mctx, s->ctx, chunks, 0, 0, 256, true, &new_n_past);
    mtmd_input_chunks_free(chunks);
    if (rc != 0) {
        LOGE("mtmd eval failed: %d", rc);
        s->finish_reason.store(2);
        return JNI_FALSE;
    }
    const int64_t elapsed = llama_time_us() - started_us;
    LOGI("multimodal prompt evaluated: tokens=%zu, images=%d, %.2f s, n_past=%d",
         n_tokens, static_cast<int>(n_images), elapsed / 1e6, static_cast<int>(new_n_past));

    s->cached_tokens.clear();
    s->n_past.store(new_n_past);
    const uint32_t useed = seed < 0 ? LLAMA_DEFAULT_SEED : static_cast<uint32_t>(seed);
    s->sampler = build_sampler(s, temperature, top_k, top_p, min_p, repeat_penalty, useed);
    if (s->sampler == nullptr) return JNI_FALSE;
    s->generated.store(0);
    s->max_tokens.store(effective_max);
    s->finish_reason.store(0);
    s->generating.store(true);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeStartGenerationWithImages(
        JNIEnv * env, jobject thiz, jlong handle, jstring jprompt, jobjectArray jpaths,
        jint max_tokens, jfloat temperature, jint top_k, jfloat top_p, jfloat min_p, jfloat repeat_penalty,
        jint seed) {
    try {
        return zorza_start_generation_images_impl(env, thiz, handle, jprompt, jpaths, max_tokens,
                                                  temperature, top_k, top_p, min_p, repeat_penalty, seed);
    } catch (const std::exception & e) {
        LOGE("start images exception: %s", e.what());
        auto s = session_from(handle);
        if (s) {
            s->generating.store(false);
            s->finish_reason.store(3);
        }
        return JNI_FALSE;
    } catch (...) {
        LOGE("start images unknown exception");
        auto s = session_from(handle);
        if (s) {
            s->generating.store(false);
            s->finish_reason.store(3);
        }
        return JNI_FALSE;
    }
}

// --- exception-safe JNI entry points -------------------------------------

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
        auto s = session_from(handle);
        if (s) {
            s->generating.store(false);
            s->finish_reason.store(3);
        }
        return JNI_FALSE;
    } catch (...) {
        LOGE("start generation unknown exception");
        auto s = session_from(handle);
        if (s) {
            s->generating.store(false);
            s->finish_reason.store(3);
        }
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_pl_tatamuminka_zorza_engine_LlamaBridge_nativeNextToken(JNIEnv * env, jobject thiz, jlong handle) {
    try {
        return zorza_next_token_impl(env, thiz, handle);
    } catch (const std::exception & e) {
        LOGE("next token exception: %s", e.what());
        auto s = session_from(handle);
        if (s) {
            std::lock_guard<std::mutex> lock(s->mutex);
            s->generating.store(false);
            s->finish_reason.store(3);
            s->cached_tokens.clear();
        }
        return nullptr;
    } catch (...) {
        LOGE("next token unknown exception");
        auto s = session_from(handle);
        if (s) {
            std::lock_guard<std::mutex> lock(s->mutex);
            s->generating.store(false);
            s->finish_reason.store(3);
            s->cached_tokens.clear();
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
    return string_to_jstring(env, result);
}
