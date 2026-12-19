#ifndef PED_NGSPICE_BRIDGE_H
#define PED_NGSPICE_BRIDGE_H

#include <string>
#include <vector>

namespace ped {

/**
 * Dynamic loader bridge for libngspice.so (ngspice/sharedspice.h ABI).
 * Automatically loads libngspice.so from app/src/main/jniLibs/<abi>/ via dlopen
 * when present, and reports availability cleanly without faking results.
 */
class NgSpiceBridge {
public:
    NgSpiceBridge();
    ~NgSpiceBridge();

    bool tryLoadLibrary();
    bool isAvailable() const { return m_loaded; }

    bool loadCircuit(const std::vector<std::string>& spiceLines);
    bool runCommand(const std::string& cmd);
    double getVectorLastValue(const std::string& vecName, bool* ok = nullptr) const;
    std::string getLastLog() const { return m_lastLog; }

private:
    bool m_loaded = false;
    std::string m_lastLog;

    using FnInit = int (*)(void*, void*, void*, void*, void*, void*, void*);
    using FnCommand = int (*)(const char*);
    using FnCirc = int (*)(const char**);
    using FnGetVecInfo = void* (*)(const char*);

#if !defined(_WIN32) && !defined(__APPLE__)
    void* m_handle = nullptr;
    bool m_initialized = false;
    FnInit m_fnInit = nullptr;
#endif
    FnCommand m_fnCommand = nullptr;
    FnCirc m_fnCirc = nullptr;
    FnGetVecInfo m_fnGetVecInfo = nullptr;
};

} // namespace ped

#endif // PED_NGSPICE_BRIDGE_H
