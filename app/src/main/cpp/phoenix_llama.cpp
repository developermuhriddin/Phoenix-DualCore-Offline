#include <jni.h>
#include <string>
#include <vector>
#include <android/log.h>

#if __has_include("llama.h")
#include "llama.h"
#define HAS_LLAMA_H 1
#else
#define HAS_LLAMA_H 0
#endif

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "PhoenixLlama", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "PhoenixLlama", __VA_ARGS__)

namespace {
#if HAS_LLAMA_H
    llama_model* g_model = nullptr;
    llama_context* g_ctx = nullptr;
    bool g_backend_inited = false;
#endif
    std::string g_model_path;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_phoenix_dualcore_LlamaBridge_nativeLoadModel(
        JNIEnv* env,
        jobject /* thiz */,
        jstring modelPath,
        jint threads) {
    const char* pathChars = env->GetStringUTFChars(modelPath, nullptr);
    if (!pathChars) return JNI_FALSE;
    g_model_path = pathChars;
    env->ReleaseStringUTFChars(modelPath, pathChars);

#if HAS_LLAMA_H
    if (!g_backend_inited) {
        llama_backend_init();
        g_backend_inited = true;
    }
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }

    llama_model_params model_params = llama_model_default_params();
    g_model = llama_model_load_from_file(g_model_path.c_str(), model_params);
    if (!g_model) {
        LOGE("Model yuklanmadi: %s", g_model_path.c_str());
        return JNI_FALSE;
    }

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = 2048;
    ctx_params.n_threads = threads > 0 ? threads : 4;
    ctx_params.n_threads_batch = ctx_params.n_threads;

    g_ctx = llama_init_from_model(g_model, ctx_params);
    if (!g_ctx) {
        LOGE("Context yaratilmadi");
        llama_model_free(g_model);
        g_model = nullptr;
        return JNI_FALSE;
    }

    LOGI("GGUF model yuklandi: %s", g_model_path.c_str());
    return JNI_TRUE;
#else
    LOGE("llama.h topilmadi");
    return JNI_FALSE;
#endif
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_phoenix_dualcore_LlamaBridge_nativeGenerate(
        JNIEnv* env,
        jobject /* thiz */,
        jstring prompt,
        jint maxTokens) {
    const char* promptChars = env->GetStringUTFChars(prompt, nullptr);
    std::string promptStr = promptChars ? promptChars : "";
    if (promptChars) env->ReleaseStringUTFChars(prompt, promptChars);

#if HAS_LLAMA_H
    if (!g_model || !g_ctx) {
        return env->NewStringUTF("Xato: Avval .gguf model faylini tanlang.");
    }

    const llama_vocab* vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(promptStr.size() + 32);
    int n_tokens = llama_tokenize(
        vocab,
        promptStr.c_str(),
        static_cast<int32_t>(promptStr.size()),
        tokens.data(),
        static_cast<int32_t>(tokens.size()),
        true,
        true
    );
    if (n_tokens < 0) {
        tokens.resize(-n_tokens);
        n_tokens = llama_tokenize(
            vocab,
            promptStr.c_str(),
            static_cast<int32_t>(promptStr.size()),
            tokens.data(),
            static_cast<int32_t>(tokens.size()),
            true,
            true
        );
    }
    if (n_tokens <= 0) {
        return env->NewStringUTF("Xato: Prompt tokenizatsiya qilinmadi.");
    }
    tokens.resize(n_tokens);

    llama_batch batch = llama_batch_get_one(tokens.data(), n_tokens);
    if (llama_decode(g_ctx, batch) != 0) {
        return env->NewStringUTF("Xato: Kontekstni o‘qishda xatolik.");
    }

    std::string output;
    int limit = maxTokens > 0 ? maxTokens : 256;

    for (int i = 0; i < limit; ++i) {
        llama_token new_token_id = llama_sampler_sample(
            llama_sampler_init_greedy(),
            g_ctx,
            -1
        );

        if (llama_vocab_is_eog(vocab, new_token_id)) {
            break;
        }

        char buf[256];
        int n = llama_token_to_piece(vocab, new_token_id, buf, sizeof(buf), 0, true);
        if (n > 0) {
            output.append(buf, n);
        }

        llama_token next_tok = new_token_id;
        llama_batch next_batch = llama_batch_get_one(&next_tok, 1);
        if (llama_decode(g_ctx, next_batch) != 0) {
            break;
        }
    }

    if (output.empty()) {
        return env->NewStringUTF("Model bo‘sh javob qaytardi.");
    }
    return env->NewStringUTF(output.c_str());
#else
    return env->NewStringUTF("Native llama.cpp ulanmagan.");
#endif
}

extern "C" JNIEXPORT void JNICALL
Java_com_phoenix_dualcore_LlamaBridge_nativeUnload(
        JNIEnv* /* env */,
        jobject /* thiz */) {
#if HAS_LLAMA_H
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
#endif
}
