#include <jni.h>
#include <string>
#include <sstream>
#include <iomanip>
#include <cmath>
#include "SpiceEngine.h"

static ped::SpiceEngine g_engine;

extern "C" JNIEXPORT jboolean JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_loadNetlist(
        JNIEnv* env,
        jobject /* this */,
        jstring netlistContent) {
    const char* nativeString = env->GetStringUTFChars(netlistContent, nullptr);
    bool result = g_engine.loadNetlist(std::string(nativeString ? nativeString : ""));
    if (nativeString) {
        env->ReleaseStringUTFChars(netlistContent, nativeString);
    }
    return result ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_startSimulation(
        JNIEnv* /* env */,
        jobject /* this */) {
    g_engine.setRunning(true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_stopSimulation(
        JNIEnv* /* env */,
        jobject /* this */) {
    g_engine.setRunning(false);
}

extern "C" JNIEXPORT void JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_stepSimulation(
        JNIEnv* /* env */,
        jobject /* this */,
        jdouble dt) {
    g_engine.step(dt);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_getNodeVoltage(
        JNIEnv* env,
        jobject /* this */,
        jstring nodeName) {
    const char* nativeString = env->GetStringUTFChars(nodeName, nullptr);
    double v = g_engine.getNodeVoltage(std::string(nativeString ? nativeString : ""));
    if (nativeString) {
        env->ReleaseStringUTFChars(nodeName, nativeString);
    }
    return v;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_hasConverged(
        JNIEnv* /* env */,
        jobject /* this */) {
    return g_engine.hasConverged() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_getLastError(
        JNIEnv* env,
        jobject /* this */) {
    return env->NewStringUTF(g_engine.getLastError().c_str());
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_getSimTime(
        JNIEnv* /* env */,
        jobject /* this */) {
    return g_engine.getSimTime();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_getComponentTelemetryJson(
        JNIEnv* env,
        jobject /* this */,
        jstring compId) {
    const char* nativeId = env->GetStringUTFChars(compId, nullptr);
    std::string json = g_engine.getComponentTelemetryJson(std::string(nativeId ? nativeId : ""));
    if (nativeId) {
        env->ReleaseStringUTFChars(compId, nativeId);
    }
    return env->NewStringUTF(json.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_getAllTelemetryJson(
        JNIEnv* env,
        jobject /* this */) {
    std::string json = g_engine.getAllTelemetryJson();
    return env->NewStringUTF(json.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_loadMcuHexNative(
        JNIEnv* env,
        jobject /* this */,
        jstring compId,
        jstring hexContent) {
    const char* cid = env->GetStringUTFChars(compId, nullptr);
    const char* hex = env->GetStringUTFChars(hexContent, nullptr);
    std::string err;
    bool ok = g_engine.loadMcuHex(
        std::string(cid ? cid : ""),
        std::string(hex ? hex : ""),
        err
    );
    if (cid) env->ReleaseStringUTFChars(compId, cid);
    if (hex) env->ReleaseStringUTFChars(hexContent, hex);
    return env->NewStringUTF(ok ? "OK" : err.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_isNgSpiceLoaded(
        JNIEnv* /* env */,
        jobject /* this */) {
    return g_engine.isNgSpiceLoaded() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_getNgSpiceStatus(
        JNIEnv* env,
        jobject /* this */) {
    return env->NewStringUTF(g_engine.getNgSpiceStatus().c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_nexpcb_pro_engine_SpiceSimulator_resetEngineNative(
        JNIEnv* /* env */,
        jobject /* this */) {
    g_engine.resetAll();
}
