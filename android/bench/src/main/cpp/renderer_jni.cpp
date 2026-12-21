// NativeRenderer's methods. A handle is a Session: the renderer and the window it draws to.

#include <android/native_window_jni.h>
#include <jni.h>

#include <exception>
#include <memory>
#include <string>

#include "driver.h"
#include "renderer.h"

namespace {

constexpr jlong kFailed = -2;

struct Session {
    ANativeWindow *window = nullptr;
    std::unique_ptr<Renderer> renderer;
    std::string error;
    ~Session() {
        renderer.reset();
        if (window != nullptr)
            ANativeWindow_release(window);
    }
};

std::string text(JNIEnv *env, jobjectArray strings, jsize index) {
    auto value = static_cast<jstring>(env->GetObjectArrayElement(strings, index));
    if (value == nullptr)
        return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars != nullptr ? chars : "";
    if (chars != nullptr)
        env->ReleaseStringUTFChars(value, chars);
    env->DeleteLocalRef(value);
    return out;
}

SceneInput sceneInput(JNIEnv *env, jobjectArray buffers, jintArray ints, jfloatArray floats) {
    SceneInput scene;
    jsize count = env->GetArrayLength(buffers);
    for (jsize i = 0; i < count; ++i) {
        jobject buffer = env->GetObjectArrayElement(buffers, i);
        auto *address = static_cast<const uint8_t *>(env->GetDirectBufferAddress(buffer));
        jlong bytes = env->GetDirectBufferCapacity(buffer);
        if (address == nullptr || bytes < 0)
            throw Failure{"the scene's buffers aren't direct"};
        scene.buffers.push_back(address);
        scene.bufferBytes.push_back(static_cast<size_t>(bytes));
        env->DeleteLocalRef(buffer);
    }
    scene.ints.resize(static_cast<size_t>(env->GetArrayLength(ints)));
    env->GetIntArrayRegion(ints, 0, static_cast<jsize>(scene.ints.size()), scene.ints.data());
    scene.floats.resize(static_cast<size_t>(env->GetArrayLength(floats)));
    env->GetFloatArrayRegion(floats, 0, static_cast<jsize>(scene.floats.size()), scene.floats.data());
    return scene;
}

Session *session(jlong handle) { return reinterpret_cast<Session *>(handle); }

} // namespace

extern "C" JNIEXPORT jstring JNICALL Java_io_github_theprismsystem_muninn_bench_visit_NativeRenderer_create(
    JNIEnv *env, jobject, jobject surface, jobjectArray paths, jobjectArray buffers, jintArray ints,
    jfloatArray floats) {
    std::string answer;
    auto opened = std::make_unique<Session>();
    try {
        opened->window = ANativeWindow_fromSurface(env, surface);
        if (opened->window == nullptr)
            throw Failure{"the visit has no window to draw to"};
        DriverPaths driver{text(env, paths, 0), text(env, paths, 1), text(env, paths, 2), text(env, paths, 3)};
        SceneInput scene = sceneInput(env, buffers, ints, floats);
        opened->renderer = std::make_unique<Renderer>(opened->window, driver, scene);
        std::string properties = opened->renderer->propertiesJson();
        answer = "{\"handle\":\"" + std::to_string(reinterpret_cast<jlong>(opened.release())) +
                 "\",\"properties\":" + properties + "}";
    } catch (const Failure &failure) {
        answer = "{\"error\":" + quoted(failure.reason) + "}";
    } catch (const std::exception &error) {
        answer = "{\"error\":" + quoted(error.what()) + "}";
    }
    return env->NewStringUTF(answer.c_str());
}

extern "C" JNIEXPORT jlong JNICALL Java_io_github_theprismsystem_muninn_bench_visit_NativeRenderer_frame(
    JNIEnv *env, jobject, jlong handle, jfloatArray pose, jint pipelinesInUse, jfloat seconds) {
    Session *s = session(handle);
    float values[6] = {};
    env->GetFloatArrayRegion(pose, 0, 6, values);
    try {
        return s->renderer->frame(values, pipelinesInUse, seconds);
    } catch (const Failure &failure) {
        s->error = failure.reason;
    } catch (const std::exception &error) {
        s->error = error.what();
    }
    return kFailed;
}

extern "C" JNIEXPORT jint JNICALL
Java_io_github_theprismsystem_muninn_bench_visit_NativeRenderer_pipelinesBuilt(JNIEnv *, jobject, jlong handle) {
    return session(handle)->renderer->pipelinesBuilt();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_io_github_theprismsystem_muninn_bench_visit_NativeRenderer_buildPipelines(JNIEnv *, jobject, jlong handle) {
    Session *s = session(handle);
    try {
        s->renderer->buildPipelines();
        return JNI_TRUE;
    } catch (const Failure &failure) {
        s->error = failure.reason;
    } catch (const std::exception &error) {
        s->error = error.what();
    }
    return JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_io_github_theprismsystem_muninn_bench_visit_NativeRenderer_error(JNIEnv *env, jobject, jlong handle) {
    return env->NewStringUTF(session(handle)->error.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_theprismsystem_muninn_bench_visit_NativeRenderer_destroy(JNIEnv *, jobject, jlong handle) {
    delete session(handle);
}
