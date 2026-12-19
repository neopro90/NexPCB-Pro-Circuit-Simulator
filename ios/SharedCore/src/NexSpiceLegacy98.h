#ifndef NEX_SPICE_LEGACY98_H
#define NEX_SPICE_LEGACY98_H

/*
 * Strict ANSI C++98 Embedded MNA SPICE Solver & AVR 8-bit Intel HEX VM
 * Specifically engineered for Firmware Tier 1: iOS 4.0 - 8.4.1 (armv6 / armv7 / arm64)
 * compatible with Xcode 4.2 - 5.1 llvm-gcc / early clang + libstdc++.6.dylib.
 *
 * Zero C++11/14/17 constructs: uses <math.h>, <stdlib.h>, <vector>, <map>, <string>,
 * and POSIX pthread_mutex_t on Apple/POSIX (CRITICAL_SECTION on Win32 host tests).
 */

#include <vector>
#include <string>
#include <map>
#include <stddef.h>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#else
#include <pthread.h>
#endif

namespace nex98 {

class LegacyMutex {
public:
    LegacyMutex() {
#ifdef _WIN32
        InitializeCriticalSection(&m_cs);
#else
        pthread_mutex_init(&m_mtx, NULL);
#endif
    }
    ~LegacyMutex() {
#ifdef _WIN32
        DeleteCriticalSection(&m_cs);
#else
        pthread_mutex_destroy(&m_mtx);
#endif
    }
    void lock() {
#ifdef _WIN32
        EnterCriticalSection(&m_cs);
#else
        pthread_mutex_lock(&m_mtx);
#endif
    }
    void unlock() {
#ifdef _WIN32
        LeaveCriticalSection(&m_cs);
#else
        pthread_mutex_unlock(&m_mtx);
#endif
    }
private:
    LegacyMutex(const LegacyMutex&);
    LegacyMutex& operator=(const LegacyMutex&);
#ifdef _WIN32
    CRITICAL_SECTION m_cs;
#else
    pthread_mutex_t m_mtx;
#endif
};

class LegacyLockGuard {
public:
    explicit LegacyLockGuard(LegacyMutex& m) : m_ref(m) { m_ref.lock(); }
    ~LegacyLockGuard() { m_ref.unlock(); }
private:
    LegacyLockGuard(const LegacyLockGuard&);
    LegacyLockGuard& operator=(const LegacyLockGuard&);
    LegacyMutex& m_ref;
};

class LegacyAvrVm {
public:
    enum { FLASH_WORDS = 16384, SRAM_BYTES = 2304 };
    LegacyAvrVm();
    void reset();
    bool loadHex(const std::string& hexContent, std::string& outError);
    bool isLoaded() const { return m_loaded; }
    void stepCycles(unsigned long cycles);
    bool isPortBOutput(int bit) const;
    bool isPortDOutput(int bit) const;
    double getPortBVoltage(int bit) const;
    double getPortDVoltage(int bit) const;
    unsigned short getPc() const { return m_pc; }
    unsigned long getCycleCount() const { return m_cycles; }
    unsigned char getPortB() const { return m_mem[0x25]; }
private:
    std::vector<unsigned short> m_flash;
    std::vector<unsigned char> m_mem;
    unsigned short m_pc;
    unsigned long m_cycles;
    bool m_loaded;

    unsigned short getSp() const;
    void setSp(unsigned short sp);
    void push16(unsigned short val);
    unsigned short pop16();
    void updateZn(unsigned char res);
    void executeOne();
};

struct LegacyElement {
    std::string id;
    std::string rawType;
    int kind;
    std::vector<int> nodes;
    double primaryValue;
    double secondaryValue;
    double tertiaryValue;
    double prevVoltage1;
    double nrLimV;
    double prevCurrent;
    double motorOmega;
    double phaseAngle;
    bool relayClosed;
    bool ne555High;
    bool latchedOn;
    bool blown;
    int counterState;
    int latchState;
    bool prevClk;
    bool prevStcp;

    LegacyElement()
        : kind(0), primaryValue(0.0), secondaryValue(0.0), tertiaryValue(0.0),
          prevVoltage1(0.0), nrLimV(0.0), prevCurrent(0.0), motorOmega(0.0),
          phaseAngle(0.0), relayClosed(false), ne555High(false),
          latchedOn(false), blown(false), counterState(0), latchState(0),
          prevClk(false), prevStcp(false) {}
};

struct LegacyTelemetry {
    std::string id;
    std::string type;
    std::string status;
    std::map<std::string, double> values;
};

class LegacySpiceEngine {
public:
    LegacySpiceEngine();
    ~LegacySpiceEngine();

    void reset();
    void resetAll();
    bool loadNetlist(const std::string& netlistContent);
    void setRunning(bool run);
    bool isRunning() const;
    void step(double dt);
    bool hasConverged() const;
    double getSimTime() const;
    std::string getLastError() const;
    double getNodeVoltage(const std::string& nodeName) const;
    std::string getComponentTelemetryJson(const std::string& compId) const;
    std::string getAllTelemetryJson() const;
    bool loadMcuHex(const std::string& compId, const std::string& hexContent, std::string& outError);

    static double parseEngineeringValueStatic(const std::string& valStr, double defaultVal);
    static double pnjlim(double vnew, double vold, double vt, double vcrit);

private:
    mutable LegacyMutex m_mutex;
    std::map<std::string, LegacyAvrVm> m_mcuVms;
    bool m_running;
    bool m_converged;
    std::string m_lastError;
    double m_simTime;
    std::map<std::string, int> m_nodeMap;
    std::vector<double> m_nodeVoltages;
    std::vector<double> m_vSourceCurrents;
    std::vector<LegacyElement> m_elements;
    std::vector<std::string> m_unsupportedElements;
    std::map<std::string, LegacyTelemetry> m_telemetryMap;

    void resetUnlocked();
    int getOrCreateNode(const std::string& nodeName);
    bool solveMNA(double dt, bool useDampedStart);
    bool solveLinearSystem(
        std::vector<std::vector<double> >& A,
        std::vector<double>& b,
        std::vector<double>& x
    ) const;
    void updateTelemetry(double dt);
};

} /* namespace nex98 */

#endif /* NEX_SPICE_LEGACY98_H */
