#include "NgSpiceBridge.h"
#if !defined(_WIN32) && !defined(__APPLE__)
#include <dlfcn.h>
#endif

namespace ped {

namespace {
struct NgVectorInfo {
    char* v_name;
    int v_type;
    short v_flags;
    double* v_realdata;
    void* v_compdata;
    int v_length;
};

#if !defined(_WIN32) && !defined(__APPLE__)
int ngSendChar(char* output, int /*ident*/, void* /*userdata*/) {
    (void)output;
    return 0;
}

int ngSendStat(char* status, int /*ident*/, void* /*userdata*/) {
    (void)status;
    return 0;
}

int ngControlledExit(int /*exitstatus*/, bool /*immediate*/, bool /*quit*/, int /*ident*/, void* /*userdata*/) {
    return 0;
}
#endif
} // namespace

NgSpiceBridge::NgSpiceBridge() {
    tryLoadLibrary();
}

NgSpiceBridge::~NgSpiceBridge() {
#if !defined(_WIN32) && !defined(__APPLE__)
    if (m_handle) {
        dlclose(m_handle);
        m_handle = nullptr;
    }
#endif
}

bool NgSpiceBridge::tryLoadLibrary() {
    if (m_loaded) return true;
#if defined(_WIN32) || defined(__APPLE__)
    m_lastLog = "Static host/iOS build; using built-in C++ MNA solver";
    return false;
#else
    m_handle = dlopen("libngspice.so", RTLD_LAZY);
    if (!m_handle) {
        m_lastLog = "libngspice.so not bundled in jniLibs; using native MNA solver";
        return false;
    }

    m_fnInit = reinterpret_cast<FnInit>(dlsym(m_handle, "ngSpice_Init"));
    m_fnCommand = reinterpret_cast<FnCommand>(dlsym(m_handle, "ngSpice_Command"));
    m_fnCirc = reinterpret_cast<FnCirc>(dlsym(m_handle, "ngSpice_Circ"));
    m_fnGetVecInfo = reinterpret_cast<FnGetVecInfo>(dlsym(m_handle, "ngGet_Vec_Info"));

    if (!m_fnInit || !m_fnCommand || !m_fnCirc || !m_fnGetVecInfo) {
        m_lastLog = "libngspice.so missing required sharedspice symbols";
        dlclose(m_handle);
        m_handle = nullptr;
        return false;
    }

    int rc = m_fnInit(
        reinterpret_cast<void*>(&ngSendChar),
        reinterpret_cast<void*>(&ngSendStat),
        reinterpret_cast<void*>(&ngControlledExit),
        nullptr, nullptr, nullptr, nullptr
    );
    if (rc != 0) {
        m_lastLog = "ngSpice_Init failed";
        return false;
    }

    m_loaded = true;
    m_initialized = true;
    m_lastLog = "libngspice.so loaded and initialized";
    return true;
#endif
}

bool NgSpiceBridge::loadCircuit(const std::vector<std::string>& spiceLines) {
    if (!m_loaded || !m_fnCirc) return false;
    std::vector<const char*> ptrs;
    ptrs.reserve(spiceLines.size() + 1);
    for (const auto& s : spiceLines) {
        ptrs.push_back(s.c_str());
    }
    ptrs.push_back(nullptr);
    return m_fnCirc(ptrs.data()) == 0;
}

bool NgSpiceBridge::runCommand(const std::string& cmd) {
    if (!m_loaded || !m_fnCommand) return false;
    return m_fnCommand(cmd.c_str()) == 0;
}

double NgSpiceBridge::getVectorLastValue(const std::string& vecName, bool* ok) const {
    if (ok) *ok = false;
    if (!m_loaded || !m_fnGetVecInfo) return 0.0;
    auto* info = static_cast<NgVectorInfo*>(m_fnGetVecInfo(vecName.c_str()));
    if (!info || !info->v_realdata || info->v_length <= 0) return 0.0;
    if (ok) *ok = true;
    return info->v_realdata[info->v_length - 1];
}

} // namespace ped
