#include "../include/nex_spice_c_api.h"
#include <string.h>
#include <string>

#if __cplusplus >= 201103L
#include "../../../android_app/app/src/main/cpp/SpiceEngine.h"
typedef ped::SpiceEngine UnderlyingEngine;
#else
#include "NexSpiceLegacy98.h"
typedef nex98::LegacySpiceEngine UnderlyingEngine;
#endif

struct NexSpiceEngineOpaque {
    UnderlyingEngine impl;
};

static size_t copyStdStringToBuf(const std::string& s, char* out_buf, size_t out_buf_size) {
    if (out_buf && out_buf_size > 0) {
        size_t n = (s.size() < out_buf_size - 1) ? s.size() : (out_buf_size - 1);
        if (n > 0) {
            memcpy(out_buf, s.data(), n);
        }
        out_buf[n] = '\0';
    }
    return s.size();
}

extern "C" {

int nex_spice_get_tier_abi_version(void) {
#if __cplusplus >= 201703L
    return 17;
#elif __cplusplus >= 201103L
    return 11;
#else
    return 98;
#endif
}

NexSpiceEngineRef nex_spice_create(void) {
    return new NexSpiceEngineOpaque();
}

void nex_spice_destroy(NexSpiceEngineRef engine) {
    delete engine;
}

void nex_spice_reset(NexSpiceEngineRef engine) {
    if (engine) engine->impl.reset();
}

void nex_spice_reset_all(NexSpiceEngineRef engine) {
    if (engine) engine->impl.resetAll();
}

int nex_spice_load_netlist(NexSpiceEngineRef engine, const char* netlist_utf8) {
    if (!engine) return 0;
    return engine->impl.loadNetlist(std::string(netlist_utf8 ? netlist_utf8 : "")) ? 1 : 0;
}

void nex_spice_set_running(NexSpiceEngineRef engine, int running) {
    if (engine) engine->impl.setRunning(running != 0);
}

int nex_spice_is_running(NexSpiceEngineRef engine) {
    if (!engine) return 0;
    return engine->impl.isRunning() ? 1 : 0;
}

void nex_spice_step(NexSpiceEngineRef engine, double dt) {
    if (engine) engine->impl.step(dt);
}

int nex_spice_has_converged(NexSpiceEngineRef engine) {
    if (!engine) return 0;
    return engine->impl.hasConverged() ? 1 : 0;
}

double nex_spice_get_sim_time(NexSpiceEngineRef engine) {
    if (!engine) return 0.0;
    return engine->impl.getSimTime();
}

double nex_spice_get_node_voltage(NexSpiceEngineRef engine, const char* node_name_utf8) {
    if (!engine) return 0.0;
    return engine->impl.getNodeVoltage(std::string(node_name_utf8 ? node_name_utf8 : ""));
}

size_t nex_spice_copy_last_error(NexSpiceEngineRef engine, char* out_buf, size_t out_buf_size) {
    if (!engine) {
        if (out_buf && out_buf_size > 0) out_buf[0] = '\0';
        return 0;
    }
    return copyStdStringToBuf(engine->impl.getLastError(), out_buf, out_buf_size);
}

size_t nex_spice_copy_component_telemetry_json(
    NexSpiceEngineRef engine,
    const char* comp_id_utf8,
    char* out_buf,
    size_t out_buf_size
) {
    if (!engine) {
        if (out_buf && out_buf_size > 0) out_buf[0] = '\0';
        return 0;
    }
    std::string json = engine->impl.getComponentTelemetryJson(
        std::string(comp_id_utf8 ? comp_id_utf8 : "")
    );
    return copyStdStringToBuf(json, out_buf, out_buf_size);
}

size_t nex_spice_copy_all_telemetry_json(
    NexSpiceEngineRef engine,
    char* out_buf,
    size_t out_buf_size
) {
    if (!engine) {
        if (out_buf && out_buf_size > 0) out_buf[0] = '\0';
        return 0;
    }
    return copyStdStringToBuf(engine->impl.getAllTelemetryJson(), out_buf, out_buf_size);
}

int nex_spice_load_mcu_hex(
    NexSpiceEngineRef engine,
    const char* comp_id_utf8,
    const char* hex_content_utf8,
    char* err_buf,
    size_t err_buf_size
) {
    if (!engine) {
        copyStdStringToBuf("Null engine handle", err_buf, err_buf_size);
        return 0;
    }
    std::string err;
    bool ok = engine->impl.loadMcuHex(
        std::string(comp_id_utf8 ? comp_id_utf8 : ""),
        std::string(hex_content_utf8 ? hex_content_utf8 : ""),
        err
    );
    copyStdStringToBuf(ok ? "OK" : err, err_buf, err_buf_size);
    return ok ? 1 : 0;
}

} /* extern "C" */
