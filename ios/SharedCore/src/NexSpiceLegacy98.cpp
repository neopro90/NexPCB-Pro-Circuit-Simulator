#include "NexSpiceLegacy98.h"
#include "../include/NexJsonLegacy.h"
#include <math.h>
#include <stdlib.h>
#include <string.h>
#include <ctype.h>
#include <sstream>
#include <iomanip>
#include <algorithm>
#include <set>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace nex98 {

static inline double clamp98(double v, double lo, double hi) {
    return (v < lo) ? lo : ((v > hi) ? hi : v);
}

static inline int clampInt98(int v, int lo, int hi) {
    return (v < lo) ? lo : ((v > hi) ? hi : v);
}

static inline bool isFinite98(double v) {
    /* IEEE-754 portable finiteness test in strict C++98 without C99 std::isfinite */
    return (v == v) && ((v - v) == 0.0);
}

static inline bool startsWith98(const std::string& s, const char* pfx) {
    size_t n = strlen(pfx);
    return s.size() >= n && s.compare(0, n, pfx) == 0;
}

static std::string toUpper98(const std::string& s) {
    std::string out;
    out.reserve(s.size());
    for (size_t i = 0; i < s.size(); ++i) {
        out += static_cast<char>(toupper(static_cast<unsigned char>(s[i])));
    }
    return out;
}

static std::string escapeJson98(const std::string& raw) {
    size_t need = nex_json_escape_string(raw.c_str(), NULL, 0);
    std::vector<char> buf(need + 1, '\0');
    nex_json_escape_string(raw.c_str(), &buf[0], buf.size());
    return std::string(&buf[0]);
}

/* ==================== LegacyAvrVm (C++98) ==================== */

enum {
    AVR_SREG_C = 0x01,
    AVR_SREG_Z = 0x02,
    AVR_SREG_N = 0x04,
    AVR_IO_OFFSET = 0x20,
    AVR_SPL_ADDR = 0x5D,
    AVR_SPH_ADDR = 0x5E,
    AVR_SREG_ADDR = 0x5F
};

static int hexNibble98(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return 10 + (c - 'a');
    if (c >= 'A' && c <= 'F') return 10 + (c - 'A');
    return -1;
}

static bool parseHexByte98(const std::string& s, size_t pos, unsigned char& out) {
    if (pos + 1 >= s.size()) return false;
    int hi = hexNibble98(s[pos]);
    int lo = hexNibble98(s[pos + 1]);
    if (hi < 0 || lo < 0) return false;
    out = static_cast<unsigned char>((hi << 4) | lo);
    return true;
}

LegacyAvrVm::LegacyAvrVm()
    : m_flash(FLASH_WORDS, 0xFFFF), m_mem(SRAM_BYTES, 0), m_pc(0), m_cycles(0), m_loaded(false) {
    reset();
}

void LegacyAvrVm::reset() {
    std::fill(m_flash.begin(), m_flash.end(), static_cast<unsigned short>(0xFFFF));
    std::fill(m_mem.begin(), m_mem.end(), static_cast<unsigned char>(0));
    m_pc = 0;
    m_cycles = 0;
    m_loaded = false;
    setSp(0x08FF);
}

unsigned short LegacyAvrVm::getSp() const {
    return static_cast<unsigned short>(m_mem[AVR_SPL_ADDR] | (m_mem[AVR_SPH_ADDR] << 8));
}

void LegacyAvrVm::setSp(unsigned short sp) {
    m_mem[AVR_SPL_ADDR] = static_cast<unsigned char>(sp & 0xFF);
    m_mem[AVR_SPH_ADDR] = static_cast<unsigned char>((sp >> 8) & 0xFF);
}

void LegacyAvrVm::push16(unsigned short val) {
    unsigned short sp = getSp();
    if (sp >= 2 && sp < SRAM_BYTES) {
        m_mem[sp] = static_cast<unsigned char>(val & 0xFF);
        m_mem[sp - 1] = static_cast<unsigned char>((val >> 8) & 0xFF);
        setSp(static_cast<unsigned short>(sp - 2));
    }
}

unsigned short LegacyAvrVm::pop16() {
    unsigned short sp = getSp();
    if (sp + 2 < SRAM_BYTES) {
        setSp(static_cast<unsigned short>(sp + 2));
        return static_cast<unsigned short>((m_mem[sp + 1] << 8) | m_mem[sp + 2]);
    }
    return 0;
}

void LegacyAvrVm::updateZn(unsigned char res) {
    unsigned char sreg = static_cast<unsigned char>(m_mem[AVR_SREG_ADDR] & ~(AVR_SREG_Z | AVR_SREG_N));
    if (res == 0) sreg |= AVR_SREG_Z;
    if (res & 0x80) sreg |= AVR_SREG_N;
    m_mem[AVR_SREG_ADDR] = sreg;
}

bool LegacyAvrVm::loadHex(const std::string& hexContent, std::string& outError) {
    reset();
    std::istringstream iss(hexContent);
    std::string line;
    unsigned long upperAddr = 0;
    bool sawEof = false;
    size_t totalBytes = 0;
    std::vector<unsigned char> byteImage(FLASH_WORDS * 2, 0xFF);

    while (std::getline(iss, line)) {
        while (!line.empty() && isspace(static_cast<unsigned char>(line[line.size() - 1]))) {
            line.erase(line.size() - 1);
        }
        size_t start = 0;
        while (start < line.size() && isspace(static_cast<unsigned char>(line[start]))) {
            ++start;
        }
        if (start >= line.size()) continue;
        if (line[start] != ':') {
            outError = "Invalid Intel HEX record (missing ':')";
            return false;
        }
        std::string rec = line.substr(start + 1);
        if (rec.size() < 10 || (rec.size() % 2) != 0) {
            outError = "Malformed Intel HEX record length";
            return false;
        }
        unsigned char byteCount = 0, addrHi = 0, addrLo = 0, recType = 0;
        if (!parseHexByte98(rec, 0, byteCount) ||
            !parseHexByte98(rec, 2, addrHi) ||
            !parseHexByte98(rec, 4, addrLo) ||
            !parseHexByte98(rec, 6, recType)) {
            outError = "Invalid hex digits in header";
            return false;
        }
        if (rec.size() != static_cast<size_t>(10 + byteCount * 2)) {
            outError = "Intel HEX byte count mismatch";
            return false;
        }
        unsigned char sum = static_cast<unsigned char>(byteCount + addrHi + addrLo + recType);
        std::vector<unsigned char> data(byteCount, 0);
        for (unsigned int i = 0; i < byteCount; ++i) {
            if (!parseHexByte98(rec, 8 + i * 2, data[i])) {
                outError = "Invalid hex data byte";
                return false;
            }
            sum = static_cast<unsigned char>(sum + data[i]);
        }
        unsigned char checksum = 0;
        if (!parseHexByte98(rec, 8 + byteCount * 2, checksum)) {
            outError = "Invalid hex checksum byte";
            return false;
        }
        if (static_cast<unsigned char>(sum + checksum) != 0) {
            outError = "Intel HEX checksum mismatch";
            return false;
        }
        unsigned short addr = static_cast<unsigned short>((addrHi << 8) | addrLo);
        if (recType == 0x00) {
            unsigned long base = upperAddr + addr;
            for (unsigned int i = 0; i < byteCount; ++i) {
                if (base + i < byteImage.size()) {
                    byteImage[base + i] = data[i];
                    ++totalBytes;
                }
            }
        } else if (recType == 0x01) {
            sawEof = true;
            break;
        } else if (recType == 0x02 && byteCount == 2) {
            upperAddr = static_cast<unsigned long>((data[0] << 8) | data[1]) << 4;
        } else if (recType == 0x04 && byteCount == 2) {
            upperAddr = static_cast<unsigned long>((data[0] << 8) | data[1]) << 16;
        }
    }

    if (totalBytes == 0 && !sawEof) {
        outError = "Empty or unrecognized Intel HEX file";
        return false;
    }
    for (size_t w = 0; w < FLASH_WORDS; ++w) {
        m_flash[w] = static_cast<unsigned short>(byteImage[w * 2] | (byteImage[w * 2 + 1] << 8));
    }
    m_loaded = true;
    m_pc = 0;
    m_cycles = 0;
    outError.clear();
    return true;
}

void LegacyAvrVm::stepCycles(unsigned long cycles) {
    if (!m_loaded) return;
    unsigned long target = m_cycles + cycles;
    while (m_cycles < target) {
        executeOne();
    }
}

void LegacyAvrVm::executeOne() {
    if (m_pc >= FLASH_WORDS) m_pc = 0;
    unsigned short op = m_flash[m_pc++];
    m_cycles += 1;
    if (op == 0x0000 || op == 0xFFFF) return;

    if ((op & 0xF000) == 0xE000) { /* LDI */
        unsigned char d = static_cast<unsigned char>(16 + ((op >> 4) & 0x0F));
        unsigned char k = static_cast<unsigned char>(((op >> 4) & 0xF0) | (op & 0x0F));
        m_mem[d] = k;
        return;
    }
    if ((op & 0xF000) == 0xC000) { /* RJMP */
        short k = static_cast<short>(op & 0x0FFF);
        if (k & 0x0800) k = static_cast<short>(k | 0xF000);
        m_pc = static_cast<unsigned short>((static_cast<long>(m_pc) + k) & 0x3FFF);
        m_cycles += 1;
        return;
    }
    if ((op & 0xF000) == 0xD000) { /* RCALL */
        short k = static_cast<short>(op & 0x0FFF);
        if (k & 0x0800) k = static_cast<short>(k | 0xF000);
        push16(m_pc);
        m_pc = static_cast<unsigned short>((static_cast<long>(m_pc) + k) & 0x3FFF);
        m_cycles += 2;
        return;
    }
    if (op == 0x9508 || op == 0x9518) { /* RET / RETI */
        m_pc = pop16();
        m_cycles += 3;
        return;
    }
    if ((op & 0xF800) == 0xB800) { /* OUT */
        unsigned char d = static_cast<unsigned char>((op >> 4) & 0x1F);
        unsigned char a = static_cast<unsigned char>(((op >> 5) & 0x30) | (op & 0x0F));
        m_mem[AVR_IO_OFFSET + a] = m_mem[d];
        return;
    }
    if ((op & 0xF800) == 0xB000) { /* IN */
        unsigned char d = static_cast<unsigned char>((op >> 4) & 0x1F);
        unsigned char a = static_cast<unsigned char>(((op >> 5) & 0x30) | (op & 0x0F));
        m_mem[d] = m_mem[AVR_IO_OFFSET + a];
        return;
    }
    if ((op & 0xFF00) == 0x9A00) { /* SBI */
        unsigned char a = static_cast<unsigned char>((op >> 3) & 0x1F);
        unsigned char b = static_cast<unsigned char>(op & 0x07);
        m_mem[AVR_IO_OFFSET + a] = static_cast<unsigned char>(m_mem[AVR_IO_OFFSET + a] | (1u << b));
        m_cycles += 1;
        return;
    }
    if ((op & 0xFF00) == 0x9800) { /* CBI */
        unsigned char a = static_cast<unsigned char>((op >> 3) & 0x1F);
        unsigned char b = static_cast<unsigned char>(op & 0x07);
        m_mem[AVR_IO_OFFSET + a] = static_cast<unsigned char>(m_mem[AVR_IO_OFFSET + a] & ~(1u << b));
        m_cycles += 1;
        return;
    }
    if ((op & 0xFE0F) == 0x940A) { /* DEC */
        unsigned char d = static_cast<unsigned char>((op >> 4) & 0x1F);
        m_mem[d] = static_cast<unsigned char>(m_mem[d] - 1);
        updateZn(m_mem[d]);
        return;
    }
    if ((op & 0xFE0F) == 0x9403) { /* INC */
        unsigned char d = static_cast<unsigned char>((op >> 4) & 0x1F);
        m_mem[d] = static_cast<unsigned char>(m_mem[d] + 1);
        updateZn(m_mem[d]);
        return;
    }
    if ((op & 0xFC07) == 0xF401 || (op & 0xFC07) == 0xF001) { /* BRNE / BREQ */
        bool isBrne = (op & 0x0400) != 0;
        bool zero = (m_mem[AVR_SREG_ADDR] & AVR_SREG_Z) != 0;
        if ((isBrne && !zero) || (!isBrne && zero)) {
            signed char k = static_cast<signed char>((op >> 3) & 0x7F);
            if (k & 0x40) k = static_cast<signed char>(k | 0x80);
            m_pc = static_cast<unsigned short>((static_cast<long>(m_pc) + k) & 0x3FFF);
            m_cycles += 1;
        }
        return;
    }
}

bool LegacyAvrVm::isPortBOutput(int bit) const { return (m_mem[0x24] & (1u << bit)) != 0; }
bool LegacyAvrVm::isPortDOutput(int bit) const { return (m_mem[0x2A] & (1u << bit)) != 0; }
double LegacyAvrVm::getPortBVoltage(int bit) const {
    if (!isPortBOutput(bit)) return 0.0;
    return ((m_mem[0x25] & (1u << bit)) != 0) ? 5.0 : 0.0;
}
double LegacyAvrVm::getPortDVoltage(int bit) const {
    if (!isPortDOutput(bit)) return 0.0;
    return ((m_mem[0x2B] & (1u << bit)) != 0) ? 5.0 : 0.0;
}

/* ==================== LegacySpiceEngine (C++98) ==================== */

enum ElementKind98 {
    EK_RES = 1, EK_FUSE, EK_PTC, EK_VARISTOR, EK_CAP, EK_CAP_POL, EK_IND,
    EK_VDC, EK_VAC, EK_VPULSE, EK_IDC,
    EK_DIODE, EK_LED, EK_ZENER, EK_BJT_NPN, EK_BJT_PNP, EK_MOSFET_N, EK_MOSFET_P,
    EK_OPAMP, EK_COMP, EK_NE555, EK_REG, EK_REG_LM317, EK_REG_NEG, EK_REG_BUCK, EK_REG_BOOST,
    EK_POT, EK_SW_SPST, EK_MOTOR_DC, EK_TRANSFORMER, EK_RELAY, EK_LOGIC_GATE,
    EK_MCU, EK_PROBE, EK_CONNECTOR, EK_BEHAVIORAL_LOAD
};

static const double VT98 = 0.02585;
static const double GMIN98 = 1e-11;
static const int MAX_NR_ITER98 = 60;
static const double NR_TOL98 = 1e-4;

LegacySpiceEngine::LegacySpiceEngine()
    : m_running(false), m_converged(true), m_simTime(0.0) {
    resetUnlocked();
}

LegacySpiceEngine::~LegacySpiceEngine() {}

void LegacySpiceEngine::resetUnlocked() {
    m_simTime = 0.0;
    m_converged = true;
    m_lastError.clear();
    m_nodeMap.clear();
    m_nodeVoltages.clear();
    m_vSourceCurrents.clear();
    m_elements.clear();
    m_unsupportedElements.clear();
    m_telemetryMap.clear();
    m_nodeMap["0"] = 0;
    m_nodeMap["GND"] = 0;
    m_nodeVoltages.push_back(0.0);
}

void LegacySpiceEngine::reset() {
    LegacyLockGuard lk(m_mutex);
    resetUnlocked();
}

void LegacySpiceEngine::resetAll() {
    LegacyLockGuard lk(m_mutex);
    resetUnlocked();
    m_mcuVms.clear();
    m_running = false;
}

int LegacySpiceEngine::getOrCreateNode(const std::string& nodeName) {
    if (nodeName.empty() || nodeName == "0" || nodeName == "GND") return 0;
    std::map<std::string, int>::iterator it = m_nodeMap.find(nodeName);
    if (it != m_nodeMap.end()) return it->second;
    int idx = static_cast<int>(m_nodeVoltages.size());
    m_nodeMap[nodeName] = idx;
    m_nodeVoltages.push_back(0.0);
    return idx;
}

double LegacySpiceEngine::pnjlim(double vnew, double vold, double vt, double vcrit) {
    if (vnew > vcrit && fabs(vnew - vold) > 2.0 * vt) {
        if (vnew > vold) {
            if (vold > 0.0) {
                double arg = 1.0 + (vnew - vold) / vt;
                vnew = (arg > 0.0) ? (vold + vt * log(arg)) : vcrit;
            } else {
                double r = vnew / vt;
                vnew = vt * log(r > 1.0 ? r : 1.0);
            }
        } else {
            double limDown = vold - 3.0 * vt;
            vnew = (vnew > limDown) ? vnew : limDown;
        }
    }
    return vnew;
}

double LegacySpiceEngine::parseEngineeringValueStatic(const std::string& valStr, double defaultVal) {
    if (valStr.empty()) return defaultVal;
    std::string numStr;
    size_t i = 0;
    while (i < valStr.size() && !isdigit(static_cast<unsigned char>(valStr[i])) &&
           valStr[i] != '-' && valStr[i] != '+' && valStr[i] != '.') {
        ++i;
    }
    while (i < valStr.size() && (isdigit(static_cast<unsigned char>(valStr[i])) ||
           valStr[i] == '.' || valStr[i] == '-' || valStr[i] == '+' ||
           valStr[i] == 'e' || valStr[i] == 'E')) {
        if ((valStr[i] == 'e' || valStr[i] == 'E') &&
            (i + 1 >= valStr.size() || (!isdigit(static_cast<unsigned char>(valStr[i + 1])) &&
             valStr[i + 1] != '-' && valStr[i + 1] != '+'))) {
            break;
        }
        if ((valStr[i] == '-' || valStr[i] == '+') && !numStr.empty() &&
            numStr[numStr.size() - 1] != 'e' && numStr[numStr.size() - 1] != 'E') {
            break;
        }
        numStr += valStr[i++];
    }
    if (numStr.empty() || numStr == "." || numStr == "-" || numStr == "+") return defaultVal;
    char* endPtr = NULL;
    double val = strtod(numStr.c_str(), &endPtr);
    if (endPtr == numStr.c_str() || !isFinite98(val)) return defaultVal;

    std::string rest = valStr.substr(i);
    size_t fc = rest.find_first_not_of(" \t");
    if (fc == std::string::npos) return val;
    rest = rest.substr(fc);
    std::string upper = toUpper98(rest);

    if (startsWith98(upper, "MEG")) return val * 1e6;
    if (startsWith98(upper, "GHZ") || startsWith98(upper, "GOHM") || upper[0] == 'G') return val * 1e9;
    if (startsWith98(upper, "MHZ") || startsWith98(upper, "MOHM") || startsWith98(rest, "M\xCE\xA9")) return val * 1e6;
    if (upper[0] == 'K') return val * 1e3;
    if (rest[0] == 'm') return val * 1e-3;
    if (rest[0] == 'M') {
        if (rest.size() >= 2 && (rest[1] == 'A' || rest[1] == 'V' || rest[1] == 'S' || rest[1] == 'H')) return val * 1e-3;
        return val * 1e6;
    }
    if (rest[0] == 'u' || rest[0] == 'U' ||
        (rest.size() >= 2 && static_cast<unsigned char>(rest[0]) == 0xC2 && static_cast<unsigned char>(rest[1]) == 0xB5) ||
        (rest.size() >= 2 && static_cast<unsigned char>(rest[0]) == 0xCE && static_cast<unsigned char>(rest[1]) == 0xBC)) {
        return val * 1e-6;
    }
    if (rest[0] == 'n' || rest[0] == 'N') return val * 1e-9;
    if (rest[0] == 'p' || rest[0] == 'P') return val * 1e-12;
    if (rest[0] == 'f') return val * 1e-15;
    return val;
}

static double parseRegVolt98(const std::string& valStr, double defV) {
    std::string upper = toUpper98(valStr);
    size_t arrow = upper.find("->");
    if (arrow != std::string::npos) {
        double v = LegacySpiceEngine::parseEngineeringValueStatic(valStr.substr(arrow + 2), -1.0);
        if (v > 0.5 && v <= 60.0) return v;
    }
    if (upper.find("3.3") != std::string::npos) return 3.3;
    if (upper.find("1.8V") != std::string::npos) return 1.8;
    if (upper.find("24V") != std::string::npos) return 24.0;
    if (upper.find("15V") != std::string::npos || upper.find("7815") != std::string::npos) return 15.0;
    if (upper.find("12V") != std::string::npos || upper.find("7812") != std::string::npos || upper.find("7912") != std::string::npos) return 12.0;
    if (upper.find("9V") != std::string::npos || upper.find("7809") != std::string::npos) return 9.0;
    if (upper.find("5.0") != std::string::npos || upper.find("5V") != std::string::npos || upper.find("7805") != std::string::npos || upper.find("7905") != std::string::npos) return 5.0;
    return defV;
}

bool LegacySpiceEngine::loadNetlist(const std::string& netlistContent) {
    LegacyLockGuard lk(m_mutex);
    resetUnlocked();

    std::istringstream iss(netlistContent);
    std::string line;
    bool parsedAny = false;
    std::set<std::string> presentMcus;

    while (std::getline(iss, line)) {
        if (!line.empty() && line[line.size() - 1] == '\r') line.erase(line.size() - 1);
        if (line.empty() || line[0] == '#' || line[0] == '*') continue;

        std::vector<std::string> parts;
        std::stringstream ss(line);
        std::string tok;
        while (std::getline(ss, tok, '|')) parts.push_back(tok);
        if (parts.size() < 4) continue;

        LegacyElement el;
        el.id = parts[0];
        el.rawType = parts[1];
        std::string valStr = parts[2];
        std::stringstream nss(parts[3]);
        std::string nTok;
        while (std::getline(nss, nTok, ',')) {
            el.nodes.push_back(getOrCreateNode(nTok));
        }
        while (el.nodes.size() < 3) el.nodes.push_back(0);

        const std::string& t = el.rawType;
        if (t == "VDC" || t == "VCC" || t == "BATTERY" || t == "BATTERY_18650" ||
            t == "BATTERY_CR2032" || t == "SOLAR_PANEL" || t == "VREF_2V5") {
            double defV = 12.0;
            if (t == "BATTERY_18650") defV = 3.7;
            else if (t == "BATTERY_CR2032") defV = 3.0;
            else if (t == "SOLAR_PANEL") defV = 6.0;
            else if (t == "VREF_2V5") defV = 2.5;
            el.kind = EK_VDC;
            el.primaryValue = parseEngineeringValueStatic(valStr, defV);
            if (t == "VCC") el.nodes[1] = 0;
        } else if (t == "VAC" || t == "VSINE_GEN") {
            el.kind = EK_VAC;
            el.primaryValue = parseEngineeringValueStatic(valStr, (t == "VSINE_GEN") ? 5.0 : 220.0);
            el.secondaryValue = (t == "VSINE_GEN") ? 1000.0 : 50.0;
            size_t sp = valStr.find(' ');
            if (sp != std::string::npos) {
                double f = parseEngineeringValueStatic(valStr.substr(sp + 1), el.secondaryValue);
                if (f > 0.1) el.secondaryValue = f;
            }
        } else if (t == "VPULSE" || t == "VCLOCK") {
            el.kind = EK_VPULSE;
            el.primaryValue = (t == "VCLOCK") ? 5.0 : parseEngineeringValueStatic(valStr, 5.0);
            el.secondaryValue = 1000.0;
            el.tertiaryValue = 0.5;
            if (t == "VCLOCK") {
                el.secondaryValue = std::max(0.5, parseEngineeringValueStatic(valStr, 1000.0));
                el.nodes[1] = 0;
            } else {
                std::istringstream vss(valStr);
                std::string t1, t2, t3;
                vss >> t1 >> t2 >> t3;
                if (!t2.empty()) el.secondaryValue = std::max(0.5, parseEngineeringValueStatic(t2, 1000.0));
                if (!t3.empty()) el.tertiaryValue = clamp98(parseEngineeringValueStatic(t3, 50.0) / 100.0, 0.05, 0.95);
            }
        } else if (t == "IDC") {
            el.kind = EK_IDC;
            el.primaryValue = parseEngineeringValueStatic(valStr, 0.01);
        } else if (t == "RES" || t == "JUMPER_0R" || t == "FERRITE_BEAD" || t == "THERMISTOR" ||
                   t == "NTC_10K" || t == "RES_HIGH_POWER" || t == "SHUNT_RES" || t == "RES_ARRAY_4X" ||
                   t == "SENSOR_LDR" || t == "LAMP" || t == "SOLENOID" || t == "PELTIER_TEC" ||
                   t == "BUZZER" || t == "SPEAKER" || t == "PIEZO_DISC" || t == "MIC_ELECTRET") {
            el.kind = EK_RES;
            double defR = 1000.0;
            if (t == "JUMPER_0R") defR = 0.005;
            else if (t == "SHUNT_RES") defR = 0.01;
            else if (t == "FERRITE_BEAD") defR = 0.2;
            else if (t == "NTC_10K" || t == "RES_ARRAY_4X") defR = 10000.0;
            else if (t == "RES_HIGH_POWER") defR = 10.0;
            else if (t == "LAMP" || t == "SOLENOID") defR = 12.0;
            else if (t == "PELTIER_TEC") defR = 2.2;
            else if (t == "SPEAKER") defR = 8.0;
            else if (t == "BUZZER") defR = 150.0;
            el.primaryValue = (t == "JUMPER_0R") ? 0.005 : std::max(0.005, parseEngineeringValueStatic(valStr, defR));
        } else if (t == "FUSE") {
            el.kind = EK_FUSE;
            el.primaryValue = 0.05;
            el.secondaryValue = std::max(0.05, parseEngineeringValueStatic(valStr, 2.0));
        } else if (t == "PTC_POLYFUSE") {
            el.kind = EK_PTC;
            el.primaryValue = 0.25;
            el.secondaryValue = std::max(0.05, parseEngineeringValueStatic(valStr, 0.5));
        } else if (t == "VARISTOR" || t == "MOV_275V" || t == "GDT_SURGE" || t == "TVS_DIODE" || t == "DIAC") {
            el.kind = EK_VARISTOR;
            el.primaryValue = clamp98(parseEngineeringValueStatic(valStr, (t == "TVS_DIODE") ? 15.0 : 275.0), 3.3, 2000.0);
        } else if (t == "POT" || t == "TRIMMER_POT") {
            el.kind = EK_POT;
            el.primaryValue = std::max(1.0, parseEngineeringValueStatic(valStr, 10000.0));
            el.secondaryValue = 0.5;
        } else if (t == "SWITCH_SPST" || t == "PUSH_BUTTON" || t == "TACT_SW_4P" || t == "DIP_SW_4P" ||
                   t == "SWITCH_SPDT" || t == "SWITCH_DPDT") {
            el.kind = EK_SW_SPST;
            bool closed = (valStr.find("CLOSED") != std::string::npos || valStr.find("PRESSED") != std::string::npos || valStr.find("ON") != std::string::npos);
            el.primaryValue = closed ? 1.0 : 0.0;
        } else if (t == "CAP_POL" || t == "CAP_TANTALUM" || t == "CAP_SUPER") {
            el.kind = EK_CAP_POL;
            el.primaryValue = std::max(1e-12, parseEngineeringValueStatic(valStr, (t == "CAP_SUPER") ? 1.0 : 100e-6));
            size_t slash = valStr.find('/');
            el.secondaryValue = (slash != std::string::npos)
                ? std::max(2.5, parseEngineeringValueStatic(valStr.substr(slash + 1), 25.0)) : 25.0;
        } else if (t == "CAP" || t == "CAP_CER" || t == "CAP_FILM" || t == "CRYSTAL") {
            el.kind = EK_CAP;
            el.primaryValue = (t == "CRYSTAL") ? 18e-12 : std::max(1e-12, parseEngineeringValueStatic(valStr, 100e-9));
        } else if (t == "IND" || t == "IND_FERRITE" || t == "COMMON_MODE_CHOKE") {
            el.kind = EK_IND;
            el.primaryValue = std::max(1e-9, parseEngineeringValueStatic(valStr, 33e-6));
        } else if (t == "DIODE" || t == "PHOTODIODE" || t == "DIODE_1N4148" || t == "DIODE_UF4007" ||
                   t == "DIODE_SCHOTTKY" || t == "DIODE_1N5819" || t == "DIODE_1N5822" || t == "DIODE_MBR20100") {
            bool schottky = (t == "DIODE_SCHOTTKY" || t == "DIODE_1N5819" || t == "DIODE_1N5822" || t == "DIODE_MBR20100");
            el.kind = EK_DIODE;
            el.primaryValue = schottky ? 1e-6 : 1e-12;
            el.secondaryValue = schottky ? 1.1 : 1.25;
            el.prevVoltage1 = schottky ? 0.30 : 0.65;
        } else if (t == "LED" || t == "LED_IR" || t == "LED_RGB" || t == "LED_WS2812B") {
            el.kind = EK_LED;
            el.primaryValue = 1e-18;
            el.secondaryValue = 2.0;
            el.prevVoltage1 = 1.8;
        } else if (t == "ZENER" || t == "ZENER_3V3" || t == "ZENER_12V" || t == "TL431") {
            el.kind = EK_ZENER;
            double defVz = (t == "ZENER_3V3") ? 3.3 : ((t == "ZENER_12V") ? 12.0 : ((t == "TL431") ? 2.5 : 5.1));
            el.primaryValue = std::max(1.8, parseEngineeringValueStatic(valStr, defVz));
            el.secondaryValue = 1.2;
        } else if (t == "BJT_NPN" || t == "BJT_BC547" || t == "BJT_2N2222" || t == "BJT_TIP122" || t == "BJT_2N3055") {
            el.kind = EK_BJT_NPN;
            el.primaryValue = (t == "BJT_TIP122") ? 1000.0 : 150.0;
            el.secondaryValue = 1e-14;
            el.prevVoltage1 = 0.65;
        } else if (t == "BJT_PNP" || t == "BJT_BC557" || t == "BJT_TIP127") {
            el.kind = EK_BJT_PNP;
            el.primaryValue = (t == "BJT_TIP127") ? 1000.0 : 120.0;
            el.secondaryValue = 1e-14;
            el.prevVoltage1 = 0.65;
        } else if (t == "MOSFET_N" || t == "MOSFET_2N7000" || t == "MOSFET_IRLZ44N" ||
                   t == "MOSFET_IRF3205" || t == "MOSFET_AO3400" || t == "JFET_N" || t == "JFET_P" || t == "IGBT") {
            el.kind = EK_MOSFET_N;
            el.primaryValue = (t == "MOSFET_IRLZ44N" || t == "MOSFET_AO3400") ? 1.4 : ((t == "JFET_N") ? -3.0 : 2.2);
            el.secondaryValue = (t == "MOSFET_IRF3205") ? 2.5 : 0.85;
        } else if (t == "MOSFET_P" || t == "MOSFET_AO3401") {
            el.kind = EK_MOSFET_P;
            el.primaryValue = (t == "MOSFET_AO3401") ? 1.4 : 2.2;
            el.secondaryValue = 0.65;
        } else if (t == "OPAMP" || startsWith98(t, "OPAMP_") || startsWith98(t, "AUDIO_")) {
            el.kind = EK_OPAMP;
            el.primaryValue = startsWith98(t, "AUDIO_") ? 25.0 : 20000.0;
        } else if (t == "COMP_LM393" || t == "COMP_LM339") {
            el.kind = EK_COMP;
            el.primaryValue = 50000.0;
        } else if (t == "NE555" || t == "PWM_UC3842") {
            el.kind = EK_NE555;
            el.primaryValue = 1000.0;
            el.ne555High = true;
        } else if (t == "REG_7805" || t == "REG_7812" || t == "REG_7809" ||
                   t == "REG_AMS1117_3V3" || t == "REG_AMS1117_5V" || t == "CHARGER_TP4056") {
            el.kind = EK_REG;
            double dv = (t == "REG_AMS1117_3V3") ? 3.3 : ((t == "REG_7812") ? 12.0 : ((t == "REG_7809") ? 9.0 : ((t == "CHARGER_TP4056") ? 4.2 : 5.0)));
            el.primaryValue = (t == "CHARGER_TP4056") ? 4.2 : parseRegVolt98(valStr, dv);
            el.secondaryValue = (t == "REG_AMS1117_3V3" || t == "REG_AMS1117_5V" || t == "CHARGER_TP4056") ? 0.8 : 1.5;
        } else if (t == "REG_LM317") {
            el.kind = EK_REG_LM317;
            el.primaryValue = 1.25;
        } else if (t == "REG_7905" || t == "REG_7912") {
            el.kind = EK_REG_NEG;
            el.primaryValue = fabs(parseRegVolt98(valStr, (t == "REG_7912") ? 12.0 : 5.0));
        } else if (t == "BUCK_LM2596" || t == "BUCK_XL4015") {
            el.kind = EK_REG_BUCK;
            el.primaryValue = parseRegVolt98(valStr, 5.0);
        } else if (t == "BOOST_MT3608") {
            el.kind = EK_REG_BOOST;
            el.primaryValue = parseRegVolt98(valStr, 12.0);
        } else if (t == "MOTOR_DC" || t == "FAN_DC_12V") {
            el.kind = EK_MOTOR_DC;
            el.primaryValue = (t == "FAN_DC_12V") ? 48.0 : 12.0;
        } else if (t == "TRANSFORMER" || t == "TRANSFORMER_CT") {
            el.kind = EK_TRANSFORMER;
            double vPri = parseEngineeringValueStatic(valStr, 220.0);
            size_t sl = valStr.find('/');
            double vSec = (sl != std::string::npos) ? parseEngineeringValueStatic(valStr.substr(sl + 1), 15.0) : 15.0;
            el.primaryValue = (vSec > 0.1) ? (vPri / vSec) : (220.0 / 15.0);
        } else if (t == "RELAY" || t == "RELAY_DPDT") {
            el.kind = EK_RELAY;
            el.primaryValue = std::max(1.5, parseEngineeringValueStatic(valStr, 5.0));
        } else if (startsWith98(t, "GATE_")) {
            el.kind = EK_LOGIC_GATE;
            if (t == "GATE_AND") el.primaryValue = 0;
            else if (t == "GATE_OR") el.primaryValue = 1;
            else if (t == "GATE_NOT") el.primaryValue = 2;
            else if (t == "GATE_NAND") el.primaryValue = 3;
            else if (t == "GATE_NOR") el.primaryValue = 4;
            else el.primaryValue = 5;
        } else if (t == "ATMEGA328P" || t == "ATMEGA2560" || t == "AT89C51" || t == "ESP32" ||
                   t == "STM32F103" || t == "ATTINY85" || t == "ARDUINO_UNO" || t == "ARDUINO_NANO" ||
                   t == "ESP8266_12E" || t == "ESP32_S3" || t == "RP2040_PICO" || t == "PIC16F877A") {
            el.kind = EK_MCU;
            el.primaryValue = parseEngineeringValueStatic(valStr, 16e6);
            presentMcus.insert(el.id);
        } else if (t == "OSC_4CH" || t == "DMM" || t == "LOGIC_ANALYZER" || t == "SPECTRUM_ANALYZER" || t == "TEST_POINT") {
            el.kind = EK_PROBE;
        } else if (startsWith98(t, "PIN_HDR_") || startsWith98(t, "SCREW_TERM_") || startsWith98(t, "JST_") ||
                   t == "USB_C" || t == "USB_MICRO_B" || t == "RJ45_ETH" || t == "DB9_RS232" ||
                   t == "AUDIO_JACK_3V5" || t == "SMA_RF" || t == "DC_BARREL_JACK" || t == "MOUNTING_HOLE_M3") {
            el.kind = EK_CONNECTOR;
        } else if (startsWith98(t, "IC_") || startsWith98(t, "SENSOR_") || startsWith98(t, "MODULE_") ||
                   startsWith98(t, "OPTO") || startsWith98(t, "CURR_") || startsWith98(t, "DAC_") ||
                   startsWith98(t, "ADC_") || t == "SCR" || t == "TRIAC" || t == "RELAY_SSR" ||
                   t == "MOTOR_3PH" || t == "STEPPER_MOTOR" || t == "SERVO_MOTOR" || t == "STEP_DRIVER" ||
                   t == "VFD_INVERTER" || t == "IR2110" || t == "L298N" || t == "SEG7_CC" ||
                   t == "SEG7_CA" || t == "LCD_1602" || t == "OLED_SSD1306" || t == "ROTARY_ENCODER") {
            el.kind = EK_BEHAVIORAL_LOAD;
            el.primaryValue = 1000.0;
        } else {
            m_unsupportedElements.push_back(el.id + ":" + el.rawType);
            continue;
        }
        m_elements.push_back(el);
        parsedAny = true;
    }

    for (std::map<std::string, LegacyAvrVm>::iterator it = m_mcuVms.begin(); it != m_mcuVms.end(); ) {
        if (presentMcus.find(it->first) == presentMcus.end()) {
            std::map<std::string, LegacyAvrVm>::iterator dead = it++;
            m_mcuVms.erase(dead);
        } else {
            ++it;
        }
    }

    if (!m_unsupportedElements.empty()) {
        m_converged = false;
        m_lastError = "Unsupported component(s) in netlist: " + m_unsupportedElements[0];
        return false;
    }
    if (!parsedAny) {
        m_converged = false;
        m_lastError = "Empty netlist";
        return false;
    }

    m_converged = solveMNA(0.001, false);
    if (!m_converged) m_converged = solveMNA(0.001, true);
    updateTelemetry(0.001);
    return m_converged;
}

static void stampG98(std::vector<std::vector<double> >& G, int n1, int n2, double g) {
    if (n1 > 0) G[n1 - 1][n1 - 1] += g;
    if (n2 > 0) G[n2 - 1][n2 - 1] += g;
    if (n1 > 0 && n2 > 0) {
        G[n1 - 1][n2 - 1] -= g;
        G[n2 - 1][n1 - 1] -= g;
    }
}

static void stampI98(std::vector<double>& rhs, int n1, int n2, double i12) {
    if (n1 > 0) rhs[n1 - 1] -= i12;
    if (n2 > 0) rhs[n2 - 1] += i12;
}

static void stampDiode98(
    std::vector<std::vector<double> >& A,
    std::vector<double>& rhs,
    int nA, int nK, double vdRaw, double is, double nFactor, double vZener
) {
    double nVt = nFactor * VT98;
    double gMax = 10.0;
    double ratio = (gMax * nVt) / (is > 1e-24 ? is : 1e-24);
    double vKnee = nVt * log(ratio > 1.0 ? ratio : 1.0);
    double id = 0.0;
    double gd = 1e-9;
    const double gLeak = 1e-9;

    if (vZener > 0.0 && vdRaw < -vZener) {
        double vRev = -vdRaw - vZener;
        id = -is - 0.5 * vRev + gLeak * vdRaw;
        gd = 0.5 + gLeak;
    } else if (vdRaw <= vKnee) {
        double expArg = clamp98(vdRaw / nVt, -80.0, 80.0);
        double expTerm = exp(expArg);
        id = is * (expTerm - 1.0) + gLeak * vdRaw;
        gd = (is / nVt) * expTerm + gLeak;
    } else {
        double ka = vKnee / nVt;
        double expKnee = exp(ka < 80.0 ? ka : 80.0);
        double idKnee = is * (expKnee - 1.0);
        id = idKnee + gMax * (vdRaw - vKnee) + gLeak * vdRaw;
        gd = gMax + gLeak;
    }
    stampG98(A, nA, nK, gd);
    stampI98(rhs, nA, nK, id - gd * vdRaw);
}

bool LegacySpiceEngine::solveLinearSystem(
    std::vector<std::vector<double> >& A,
    std::vector<double>& b,
    std::vector<double>& x
) const {
    int n = static_cast<int>(b.size());
    if (n == 0) return true;
    x.assign(n, 0.0);

    for (int col = 0; col < n; ++col) {
        int pivotRow = col;
        double maxVal = fabs(A[col][col]);
        for (int row = col + 1; row < n; ++row) {
            double v = fabs(A[row][col]);
            if (v > maxVal) {
                maxVal = v;
                pivotRow = row;
            }
        }
        if (maxVal < 1e-13 || !isFinite98(maxVal)) return false;
        if (pivotRow != col) {
            std::swap(A[col], A[pivotRow]);
            std::swap(b[col], b[pivotRow]);
        }
        double invPivot = 1.0 / A[col][col];
        for (int j = col; j < n; ++j) A[col][j] *= invPivot;
        b[col] *= invPivot;

        for (int row = 0; row < n; ++row) {
            if (row != col) {
                double factor = A[row][col];
                if (fabs(factor) > 1e-15) {
                    for (int j = col; j < n; ++j) A[row][j] -= factor * A[col][j];
                    b[row] -= factor * b[col];
                }
            }
        }
    }
    for (int i = 0; i < n; ++i) {
        if (!isFinite98(b[i])) return false;
    }
    x = b;
    return true;
}

bool LegacySpiceEngine::solveMNA(double dt, bool useDampedStart) {
    if (dt <= 0.0) dt = 0.001;
    int numNodes = static_cast<int>(m_nodeVoltages.size()) - 1;
    if (numNodes <= 0) {
        m_lastError = "No electrical nodes";
        return false;
    }
    int numVSrc = 0;
    for (size_t i = 0; i < m_elements.size(); ++i) {
        int k = m_elements[i].kind;
        if (k == EK_VDC || k == EK_VAC || k == EK_VPULSE) ++numVSrc;
    }
    int dim = numNodes + numVSrc;
    std::vector<double> curSol(dim, 0.0);
    if (!useDampedStart) {
        for (int i = 1; i <= numNodes; ++i) curSol[i - 1] = m_nodeVoltages[i];
    }

    std::vector<std::vector<double> > A(dim, std::vector<double>(dim, 0.0));
    std::vector<double> rhs(dim, 0.0);
    for (size_t i = 0; i < m_elements.size(); ++i) {
        m_elements[i].nrLimV = m_elements[i].prevVoltage1;
    }

    bool converged = false;
    for (int iter = 0; iter < MAX_NR_ITER98; ++iter) {
        bool anyLim = false;
        for (int r = 0; r < dim; ++r) {
            std::fill(A[r].begin(), A[r].end(), 0.0);
            rhs[r] = 0.0;
        }
        double gminStep = (useDampedStart && iter < 12)
            ? (GMIN98 * pow(10.0, 4.0 * (12 - iter) / 12.0)) : GMIN98;
        for (int i = 0; i < numNodes; ++i) A[i][i] += gminStep;

        int vSrcIdx = 0;
        for (size_t idx = 0; idx < m_elements.size(); ++idx) {
            LegacyElement& el = m_elements[idx];
            int n1 = el.nodes[0], n2 = el.nodes[1], n3 = el.nodes[2];
            double v1 = (n1 > 0 && n1 <= numNodes) ? curSol[n1 - 1] : 0.0;
            double v2 = (n2 > 0 && n2 <= numNodes) ? curSol[n2 - 1] : 0.0;
            double v3 = (n3 > 0 && n3 <= numNodes) ? curSol[n3 - 1] : 0.0;

            switch (el.kind) {
                case EK_RES:
                    stampG98(A, n1, n2, 1.0 / std::max(0.005, el.primaryValue));
                    break;
                case EK_FUSE:
                    stampG98(A, n1, n2, 1.0 / (el.blown ? 1e9 : std::max(0.02, el.primaryValue)));
                    break;
                case EK_PTC:
                    stampG98(A, n1, n2, 1.0 / (el.blown ? 5000.0 : std::max(0.1, el.primaryValue)));
                    break;
                case EK_VARISTOR: {
                    double vd = v1 - v2;
                    if (fabs(vd) > el.primaryValue) {
                        double sgn = (vd >= 0.0) ? 1.0 : -1.0;
                        double iTot = sgn * (1e-8 * el.primaryValue + (fabs(vd) - el.primaryValue));
                        double gTot = 1.0 + 1e-8;
                        stampG98(A, n1, n2, gTot);
                        stampI98(rhs, n1, n2, iTot - gTot * vd);
                    } else {
                        stampG98(A, n1, n2, 1e-8);
                    }
                    break;
                }
                case EK_POT: {
                    double rTot = std::max(1.0, el.primaryValue);
                    double ratio = clamp98(el.secondaryValue, 0.01, 0.99);
                    stampG98(A, n1, n2, 1.0 / (rTot * ratio));
                    stampG98(A, n2, n3, 1.0 / (rTot * (1.0 - ratio)));
                    break;
                }
                case EK_SW_SPST:
                    stampG98(A, n1, n2, (el.primaryValue >= 0.5) ? 10.0 : 1e-9);
                    break;
                case EK_CAP:
                case EK_CAP_POL: {
                    if (el.kind == EK_CAP_POL && el.blown) {
                        stampG98(A, n1, n2, 1e-4);
                    } else {
                        double gEq = el.primaryValue / dt;
                        stampG98(A, n1, n2, gEq);
                        stampI98(rhs, n1, n2, -gEq * el.prevVoltage1);
                    }
                    break;
                }
                case EK_IND: {
                    double gEq = dt / std::max(1e-9, el.primaryValue);
                    stampG98(A, n1, n2, gEq);
                    stampI98(rhs, n1, n2, el.prevCurrent);
                    break;
                }
                case EK_VDC:
                case EK_VAC:
                case EK_VPULSE: {
                    int row = numNodes + vSrcIdx++;
                    double vTarget = el.primaryValue;
                    if (el.kind == EK_VAC) {
                        vTarget = el.primaryValue * sin(2.0 * M_PI * el.secondaryValue * m_simTime);
                    } else if (el.kind == EK_VPULSE) {
                        double phase = fmod(m_simTime * std::max(0.5, el.secondaryValue), 1.0);
                        if (phase < 0.0) phase += 1.0;
                        vTarget = (phase < clamp98(el.tertiaryValue, 0.05, 0.95)) ? el.primaryValue : 0.0;
                    }
                    int posN = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? n1 : n2;
                    int negN = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? 0 : n1;
                    if (posN > 0) { A[posN - 1][row] += 1.0; A[row][posN - 1] += 1.0; }
                    if (negN > 0) { A[negN - 1][row] -= 1.0; A[row][negN - 1] -= 1.0; }
                    rhs[row] = vTarget;
                    break;
                }
                case EK_IDC:
                    stampI98(rhs, n1, n2, el.primaryValue);
                    break;
                case EK_DIODE:
                case EK_LED:
                case EK_ZENER: {
                    double is = (el.kind == EK_LED) ? 1e-18 : ((el.kind == EK_ZENER) ? 1e-12 : el.primaryValue);
                    double nVt = el.secondaryValue * VT98;
                    double vcrit = nVt * log(nVt / (sqrt(2.0) * is));
                    double vdRaw = v1 - v2;
                    double vdLim = (iter == 0) ? el.nrLimV : pnjlim(vdRaw, el.nrLimV, nVt, vcrit);
                    if (fabs(vdLim - vdRaw) > 1e-3) anyLim = true;
                    el.nrLimV = vdLim;
                    stampDiode98(A, rhs, n1, n2, vdLim, is, el.secondaryValue, (el.kind == EK_ZENER) ? el.primaryValue : 0.0);
                    break;
                }
                case EK_BJT_NPN:
                case EK_BJT_PNP: {
                    double sign = (el.kind == EK_BJT_NPN) ? 1.0 : -1.0;
                    double vbeRaw = sign * (v1 - v3);
                    double vce = sign * (v2 - v3);
                    double beta = std::max(20.0, el.primaryValue);
                    double is = 1e-14;
                    double nVt = 1.15 * VT98;
                    double vcrit = nVt * log(nVt / (sqrt(2.0) * (is / beta)));
                    double vbeLim = (iter == 0) ? el.nrLimV : pnjlim(vbeRaw, el.nrLimV, nVt, vcrit);
                    if (fabs(vbeLim - vbeRaw) > 1e-3) anyLim = true;
                    el.nrLimV = vbeLim;
                    const double gBeMax = 2.0;
                    const double isBase = is / beta;
                    double kRatio = (gBeMax * nVt) / (isBase > 1e-24 ? isBase : 1e-24);
                    double vKnee = nVt * log(kRatio > 1.0 ? kRatio : 1.0);
                    double ibCore = 0.0, gbeCore = 0.0;
                    if (vbeLim <= vKnee) {
                        double expBe = exp(clamp98(vbeLim / nVt, -60.0, 80.0));
                        ibCore = isBase * (expBe - 1.0);
                        gbeCore = (isBase / nVt) * expBe;
                    } else {
                        double ka = vKnee / nVt;
                        double expKnee = exp(ka < 80.0 ? ka : 80.0);
                        ibCore = isBase * (expKnee - 1.0) + gBeMax * (vbeLim - vKnee);
                        gbeCore = gBeMax;
                    }
                    double ib = ibCore + 1e-7 * vbeLim;
                    double gbe = gbeCore + 1e-7;
                    double sat = tanh(clamp98(vce / 0.15, -15.0, 15.0));
                    double ic = beta * ibCore * sat + 1e-5 * vce;
                    double gm = beta * gbeCore * sat;
                    double gce = 1e-5 + (beta * std::max(0.0, ibCore) * (1.0 - sat * sat) / 0.15);
                    stampG98(A, n1, n3, gbe);
                    stampI98(rhs, n1, n3, sign * (ib - gbe * vbeLim));
                    stampG98(A, n2, n3, gce);
                    if (n2 > 0 && n1 > 0) A[n2 - 1][n1 - 1] += gm;
                    if (n2 > 0 && n3 > 0) A[n2 - 1][n3 - 1] -= gm;
                    if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] -= gm;
                    if (n3 > 0 && n3 > 0) A[n3 - 1][n3 - 1] += gm;
                    stampI98(rhs, n2, n3, sign * (ic - gce * vce - gm * vbeLim));
                    break;
                }
                case EK_MOSFET_N:
                case EK_MOSFET_P: {
                    double sign = (el.kind == EK_MOSFET_N) ? 1.0 : -1.0;
                    double vgs = sign * (v1 - v3);
                    double vds = sign * (v2 - v3);
                    int dN = n2, sN = n3;
                    if (vds < 0.0) {
                        dN = n3; sN = n2;
                        double vs = (sN > 0 && sN <= numNodes) ? curSol[sN - 1] : 0.0;
                        vgs = sign * (v1 - vs);
                        vds = -vds;
                    }
                    double id = 0.0, gds = 1e-6, gm = 0.0;
                    if (vgs > el.primaryValue) {
                        double vov = vgs - el.primaryValue;
                        double kp = el.secondaryValue;
                        if (vds < vov) {
                            id = kp * (vov * vds - 0.5 * vds * vds);
                            gds = std::max(1e-4, kp * (vov - vds));
                            gm = kp * vds;
                        } else {
                            id = 0.5 * kp * vov * vov * (1.0 + 0.02 * vds);
                            gds = std::max(1e-4, 0.01 * kp * vov * vov);
                            gm = kp * vov;
                        }
                    }
                    stampG98(A, dN, sN, gds);
                    if (dN > 0 && n1 > 0) A[dN - 1][n1 - 1] += gm;
                    if (dN > 0 && sN > 0) A[dN - 1][sN - 1] -= gm;
                    if (sN > 0 && n1 > 0) A[sN - 1][n1 - 1] -= gm;
                    if (sN > 0 && sN > 0) A[sN - 1][sN - 1] += gm;
                    stampI98(rhs, dN, sN, sign * (id - gds * vds - gm * vgs));
                    if (el.kind == EK_MOSFET_N) stampDiode98(A, rhs, n3, n2, v3 - v2, 1e-12, 1.3, 0.0);
                    else stampDiode98(A, rhs, n2, n3, v2 - v3, 1e-12, 1.3, 0.0);
                    break;
                }
                case EK_OPAMP:
                case EK_COMP: {
                    int nVp = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    int nVm = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    double vRp = (nVp > 0 && nVp <= numNodes) ? curSol[nVp - 1] : 12.0;
                    double vRm = (nVm > 0 && nVm <= numNodes) ? curSol[nVm - 1] : 0.0;
                    if (vRp < vRm) std::swap(vRp, vRm);
                    if (vRp - vRm < 0.5) { vRp = 12.0; vRm = 0.0; }
                    double vMid = 0.5 * (vRp + vRm);
                    double vHalf = std::max(0.25, 0.5 * (vRp - vRm) - 0.15);
                    double vDiff = v1 - v2;
                    double th = tanh(clamp98(el.primaryValue * vDiff / vHalf, -20.0, 20.0));
                    double aEff = el.primaryValue * (1.0 - th * th);
                    if (el.kind == EK_COMP) {
                        stampG98(A, n3, nVm, 1e-6 + 0.1 * (1.0 - th));
                    } else if (n3 > 0) {
                        double gOut = 1.0 / 50.0;
                        double gm = gOut * aEff;
                        A[n3 - 1][n3 - 1] += gOut;
                        if (n1 > 0) A[n3 - 1][n1 - 1] -= gm;
                        if (n2 > 0) A[n3 - 1][n2 - 1] += gm;
                        rhs[n3 - 1] += gOut * ((vMid + vHalf * th) - aEff * vDiff);
                    }
                    stampG98(A, n1, n2, 1e-7);
                    break;
                }
                case EK_NE555: {
                    int nOut = (el.nodes.size() > 3) ? el.nodes[3] : n3;
                    int nVcc = (el.nodes.size() > 5) ? el.nodes[5] : 0;
                    int nGnd = (el.nodes.size() > 7) ? el.nodes[7] : 0;
                    double vG = (nGnd > 0 && nGnd <= numNodes) ? curSol[nGnd - 1] : 0.0;
                    double vcc = (nVcc > 0 && nVcc <= numNodes) ? std::max(0.0, curSol[nVcc - 1] - vG) : 5.0;
                    double vOut = el.ne555High ? std::max(0.0, vcc - 1.2) : 0.1;
                    stampG98(A, nOut, nGnd, 0.05);
                    stampI98(rhs, nGnd, nOut, 0.05 * vOut);
                    if (!el.ne555High) stampG98(A, n3, nGnd, 1.0);
                    if (nVcc > 0) stampG98(A, nVcc, nGnd, 1.0 / 15000.0);
                    break;
                }
                case EK_REG: {
                    double drop = (el.secondaryValue > 0.1) ? el.secondaryValue : 1.5;
                    double vIn = v1 - v2;
                    double turnOn = 0.5 * (1.0 + tanh((vIn - drop) * 3.0));
                    double vOutT = turnOn * std::min(std::max(0.0, vIn - drop * 0.75), el.primaryValue);
                    stampG98(A, n1, n2, 1e-3);
                    stampG98(A, n3, n2, 20.0);
                    stampI98(rhs, n2, n3, 20.0 * vOutT);
                    break;
                }
                case EK_REG_LM317: {
                    double vDes = v2 + 1.25;
                    double vMax = std::max(0.0, v1 - 1.5);
                    if (v1 > 2.5 && vDes <= vMax && n3 > 0) {
                        A[n3 - 1][n3 - 1] += 20.0;
                        if (n2 > 0) A[n3 - 1][n2 - 1] -= 20.0;
                        rhs[n3 - 1] += 20.0 * 1.25;
                    } else {
                        stampG98(A, n3, 0, 20.0);
                        stampI98(rhs, 0, n3, 20.0 * ((v1 > 2.0) ? vMax : 0.0));
                    }
                    stampG98(A, n1, 0, 1e-3);
                    stampI98(rhs, 0, n2, 50e-6);
                    break;
                }
                case EK_REG_NEG: {
                    double vIn = v2 - v1;
                    double vT = (vIn < -2.0) ? std::max(vIn + 1.5, -el.primaryValue) : 0.0;
                    stampG98(A, n2, n1, 1e-3);
                    stampG98(A, n3, n1, 20.0);
                    stampI98(rhs, n1, n3, 20.0 * vT);
                    break;
                }
                case EK_REG_BUCK: {
                    int nGnd = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    double vG = (nGnd > 0 && nGnd <= numNodes) ? curSol[nGnd - 1] : 0.0;
                    double vIn = v1 - vG;
                    double vOn = (n2 > 0) ? (v2 - vG) : 0.0;
                    double vT = (vOn < 1.3 && vIn > 3.5) ? std::min(vIn - 0.8, el.primaryValue) : 0.0;
                    stampG98(A, n1, nGnd, 2e-3);
                    stampG98(A, n3, nGnd, 20.0);
                    stampI98(rhs, nGnd, n3, 20.0 * vT);
                    break;
                }
                case EK_REG_BOOST: {
                    int nGnd = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    double vG = (nGnd > 0 && nGnd <= numNodes) ? curSol[nGnd - 1] : 0.0;
                    double vIn = v1 - vG;
                    double vEn = (n2 > 0) ? (v2 - vG) : vIn;
                    double vT = (vEn >= 1.2 && vIn >= 2.0) ? std::max(vIn, el.primaryValue) : std::max(0.0, vIn - 0.3);
                    stampG98(A, n1, nGnd, 5e-3);
                    stampG98(A, n3, nGnd, 20.0);
                    stampI98(rhs, nGnd, n3, 20.0 * vT);
                    break;
                }
                case EK_MOTOR_DC: {
                    double ga = 1.0 / std::max(2.0, el.primaryValue);
                    stampG98(A, n1, n2, ga);
                    stampI98(rhs, n1, n2, -ga * 0.035 * el.motorOmega);
                    break;
                }
                case EK_TRANSFORMER: {
                    int nSecM = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    double ratio = std::max(0.05, el.primaryValue);
                    double gSec = 0.25;
                    double gm = gSec / ratio;
                    stampG98(A, n1, n2, 1e-3);
                    stampG98(A, n3, nSecM, gSec);
                    if (nSecM > 0) A[nSecM - 1][nSecM - 1] += 1e-6;
                    if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] -= gm;
                    if (n3 > 0 && n2 > 0) A[n3 - 1][n2 - 1] += gm;
                    if (nSecM > 0 && n1 > 0) A[nSecM - 1][n1 - 1] += gm;
                    if (nSecM > 0 && n2 > 0) A[nSecM - 1][n2 - 1] -= gm;
                    break;
                }
                case EK_RELAY: {
                    stampG98(A, n1, n2, 0.01);
                    int nNo = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    int nNc = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    stampG98(A, n3, nNo, el.relayClosed ? 10.0 : 1e-9);
                    stampG98(A, n3, nNc, el.relayClosed ? 1e-9 : 10.0);
                    break;
                }
                case EK_LOGIC_GATE: {
                    int gt = static_cast<int>(el.primaryValue);
                    double la = 0.5 * (1.0 + tanh((v1 - 2.5) * 4.0));
                    double lb = (gt == 2) ? 0.0 : (0.5 * (1.0 + tanh((v2 - 2.5) * 4.0)));
                    double lo = 0.0;
                    if (gt == 0) lo = la * lb;
                    else if (gt == 1) lo = la + lb - la * lb;
                    else if (gt == 2) lo = 1.0 - la;
                    else if (gt == 3) lo = 1.0 - la * lb;
                    else if (gt == 4) lo = 1.0 - (la + lb - la * lb);
                    else lo = la + lb - 2.0 * la * lb;
                    int nOut = (gt == 2) ? n2 : n3;
                    stampG98(A, nOut, 0, 0.02);
                    stampI98(rhs, 0, nOut, 0.02 * (0.05 + 4.95 * clamp98(lo, 0.0, 1.0)));
                    break;
                }
                case EK_MCU: {
                    bool isAvr = (el.rawType == "ATMEGA328P" || el.rawType == "ATMEGA2560");
                    std::map<std::string, LegacyAvrVm>::iterator vmIt = m_mcuVms.find(el.id);
                    if (isAvr && vmIt != m_mcuVms.end() && vmIt->second.isLoaded()) {
                        const LegacyAvrVm& vm = vmIt->second;
                        if (el.rawType == "ATMEGA328P") {
                            if (el.nodes.size() > 3 && vm.isPortBOutput(1)) {
                                stampG98(A, el.nodes[3], 0, 0.02);
                                stampI98(rhs, 0, el.nodes[3], 0.02 * vm.getPortBVoltage(1));
                            }
                            if (el.nodes.size() > 4 && vm.isPortBOutput(5)) {
                                stampG98(A, el.nodes[4], 0, 0.02);
                                stampI98(rhs, 0, el.nodes[4], 0.02 * vm.getPortBVoltage(5));
                            }
                        }
                    } else {
                        stampG98(A, n1, 0, 1e-6);
                    }
                    break;
                }
                case EK_PROBE:
                case EK_CONNECTOR: {
                    for (size_t pi = 0; pi < el.nodes.size(); ++pi) {
                        int pn = el.nodes[pi];
                        if (pn > 0) A[pn - 1][pn - 1] += 1e-9;
                    }
                    break;
                }
                default:
                    stampG98(A, n1, n2, 1e-4);
                    break;
            }
        }

        std::vector<double> nextSol;
        if (!solveLinearSystem(A, rhs, nextSol)) {
            m_lastError = "Singular matrix: check for floating nodes, missing GND, or shorted voltage sources";
            return false;
        }
        double maxDiff = 0.0;
        for (int i = 0; i < numNodes; ++i) {
            double diff = nextSol[i] - curSol[i];
            if (iter >= 22 && fabs(diff) > 1.0) nextSol[i] = curSol[i] + 0.5 * diff;
            double ad = fabs(nextSol[i] - curSol[i]);
            if (ad > maxDiff) maxDiff = ad;
        }
        curSol = nextSol;
        if (maxDiff < NR_TOL98 && !anyLim && iter >= 1) {
            converged = true;
            break;
        }
    }

    if (!converged) {
        m_lastError = "Newton-Raphson did not converge within max iterations";
        return false;
    }

    for (int i = 1; i <= numNodes; ++i) m_nodeVoltages[i] = curSol[i - 1];
    m_vSourceCurrents.clear();
    for (int i = numNodes; i < dim; ++i) m_vSourceCurrents.push_back(curSol[i]);

    for (size_t i = 0; i < m_elements.size(); ++i) {
        LegacyElement& el = m_elements[i];
        double v1 = (el.nodes[0] > 0 && el.nodes[0] <= numNodes) ? m_nodeVoltages[el.nodes[0]] : 0.0;
        double v2 = (el.nodes[1] > 0 && el.nodes[1] <= numNodes) ? m_nodeVoltages[el.nodes[1]] : 0.0;
        double v3 = (el.nodes[2] > 0 && el.nodes[2] <= numNodes) ? m_nodeVoltages[el.nodes[2]] : 0.0;

        if (el.kind == EK_CAP) {
            el.prevVoltage1 = v1 - v2;
        } else if (el.kind == EK_CAP_POL) {
            double vc = v1 - v2;
            el.prevVoltage1 = vc;
            if (vc < -1.0 || vc > el.secondaryValue * 1.25) el.blown = true;
        } else if (el.kind == EK_IND) {
            el.prevCurrent += ((v1 - v2) / std::max(1e-9, el.primaryValue)) * dt;
        } else if (el.kind == EK_DIODE || el.kind == EK_LED || el.kind == EK_ZENER) {
            el.prevVoltage1 = v1 - v2;
        } else if (el.kind == EK_BJT_NPN || el.kind == EK_BJT_PNP) {
            el.prevVoltage1 = ((el.kind == EK_BJT_NPN) ? 1.0 : -1.0) * (v1 - v3);
        } else if (el.kind == EK_FUSE || el.kind == EK_PTC) {
            double r = el.blown ? (el.kind == EK_FUSE ? 1e9 : 5000.0) : std::max(0.02, el.primaryValue);
            double iNow = fabs((v1 - v2) / r);
            if (!el.blown && iNow > el.secondaryValue * 1.15) el.blown = true;
        } else if (el.kind == EK_RELAY) {
            double vc = fabs(v1 - v2);
            if (!el.relayClosed && vc >= el.primaryValue * 0.7) el.relayClosed = true;
            else if (el.relayClosed && vc < el.primaryValue * 0.35) el.relayClosed = false;
        } else if (el.kind == EK_NE555) {
            int nVcc = (el.nodes.size() > 5) ? el.nodes[5] : 0;
            int nRst = (el.nodes.size() > 6) ? el.nodes[6] : 0;
            int nGnd = (el.nodes.size() > 7) ? el.nodes[7] : 0;
            double vG = (nGnd > 0 && nGnd <= numNodes) ? m_nodeVoltages[nGnd] : 0.0;
            double vcc = (nVcc > 0 && nVcc <= numNodes) ? std::max(0.0, m_nodeVoltages[nVcc] - vG) : 5.0;
            bool rst = (nRst > 0 && nRst <= numNodes) && ((m_nodeVoltages[nRst] - vG) < 0.7);
            double vUp = (2.0 * vcc) / 3.0;
            if (rst) el.ne555High = false;
            else if ((v1 - vG) < 0.5 * vUp) el.ne555High = true;
            else if ((v2 - vG) > vUp) el.ne555High = false;
        }
    }

    m_lastError.clear();
    return true;
}

void LegacySpiceEngine::updateTelemetry(double dt) {
    if (dt <= 0.0) dt = 0.001;
    int numV = static_cast<int>(m_nodeVoltages.size());
    int vSrcIdx = 0;

    for (size_t i = 0; i < m_elements.size(); ++i) {
        LegacyElement& el = m_elements[i];
        double v1 = (el.nodes[0] > 0 && el.nodes[0] < numV) ? m_nodeVoltages[el.nodes[0]] : 0.0;
        double v2 = (el.nodes[1] > 0 && el.nodes[1] < numV) ? m_nodeVoltages[el.nodes[1]] : 0.0;
        double v3 = (el.nodes[2] > 0 && el.nodes[2] < numV) ? m_nodeVoltages[el.nodes[2]] : 0.0;

        LegacyTelemetry tel;
        tel.id = el.id;
        tel.type = el.rawType;
        tel.status = m_converged ? "NOMINAL" : "ERROR";

        if (el.kind == EK_RES) {
            double r = std::max(0.005, el.primaryValue);
            double vr = v1 - v2;
            double ir = vr / r;
            tel.values["VR(V)"] = fabs(vr);
            tel.values["IR(mA)"] = ir * 1000.0;
            tel.values["P(mW)"] = fabs(vr * ir) * 1000.0;
        } else if (el.kind == EK_FUSE || el.kind == EK_PTC) {
            tel.status = el.blown ? "BLOWN" : "INTACT";
            tel.values["V(V)"] = fabs(v1 - v2);
        } else if (el.kind == EK_CAP || el.kind == EK_CAP_POL) {
            tel.status = (el.kind == EK_CAP_POL && el.blown) ? "BLOWN" : ((fabs(v1 - v2) > 0.05) ? "CHARGED" : "DISCHARGED");
            tel.values["Vc(V)"] = v1 - v2;
        } else if (el.kind == EK_VDC || el.kind == EK_VAC || el.kind == EK_VPULSE) {
            double iSrc = (vSrcIdx < static_cast<int>(m_vSourceCurrents.size())) ? -m_vSourceCurrents[vSrcIdx] : 0.0;
            ++vSrcIdx;
            int posN = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? el.nodes[0] : el.nodes[1];
            int negN = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? 0 : el.nodes[0];
            double vp = (posN > 0 && posN < numV) ? m_nodeVoltages[posN] : 0.0;
            double vn = (negN > 0 && negN < numV) ? m_nodeVoltages[negN] : 0.0;
            tel.status = m_converged ? "SUPPLY_OK" : "ERROR";
            tel.values["Vout(V)"] = vp - vn;
            tel.values["Iout(mA)"] = iSrc * 1000.0;
        } else if (el.kind == EK_MOTOR_DC) {
            double vdc = v1 - v2;
            double ra = std::max(2.0, el.primaryValue);
            double ia = (vdc - 0.035 * el.motorOmega) / ra;
            if (m_converged) {
                double dOmega = (0.035 * ia - 0.00018 * el.motorOmega) / 0.00025;
                el.motorOmega += dOmega * dt;
            }
            double rpm = (el.motorOmega * 60.0) / (2.0 * M_PI);
            tel.status = (fabs(rpm) < 1.0) ? "STOPPED" : ((rpm >= 0.0) ? "CW_RUN" : "CCW_RUN");
            tel.values["Vdc(V)"] = vdc;
            tel.values["RPM"] = fabs(rpm);
        } else if (el.kind == EK_BJT_NPN || el.kind == EK_BJT_PNP) {
            double sgn = (el.kind == EK_BJT_NPN) ? 1.0 : -1.0;
            double vbe = sgn * (v1 - v3);
            double vce = sgn * (v2 - v3);
            tel.status = (vbe < 0.5) ? "CUTOFF" : ((vce < 0.35) ? "SATURATION" : "ACTIVE");
            tel.values["Vbe(V)"] = vbe;
            tel.values["Vce(V)"] = vce;
        } else {
            tel.values["V1(V)"] = v1;
            tel.values["V2(V)"] = v2;
        }
        m_telemetryMap[el.id] = tel;
    }
}

void LegacySpiceEngine::setRunning(bool run) { LegacyLockGuard lk(m_mutex); m_running = run; }
bool LegacySpiceEngine::isRunning() const { LegacyLockGuard lk(m_mutex); return m_running; }
bool LegacySpiceEngine::hasConverged() const { LegacyLockGuard lk(m_mutex); return m_converged; }
double LegacySpiceEngine::getSimTime() const { LegacyLockGuard lk(m_mutex); return m_simTime; }
std::string LegacySpiceEngine::getLastError() const { LegacyLockGuard lk(m_mutex); return m_lastError; }

double LegacySpiceEngine::getNodeVoltage(const std::string& nodeName) const {
    LegacyLockGuard lk(m_mutex);
    std::map<std::string, int>::const_iterator it = m_nodeMap.find(nodeName);
    if (it != m_nodeMap.end() && it->second >= 0 && it->second < static_cast<int>(m_nodeVoltages.size())) {
        return m_nodeVoltages[it->second];
    }
    return 0.0;
}

bool LegacySpiceEngine::loadMcuHex(const std::string& compId, const std::string& hexContent, std::string& outError) {
    LegacyLockGuard lk(m_mutex);
    for (size_t i = 0; i < m_elements.size(); ++i) {
        if (m_elements[i].id == compId) {
            if (m_elements[i].rawType != "ATMEGA328P" && m_elements[i].rawType != "ATMEGA2560") {
                outError = "AVR .HEX firmware is only supported on ATmega328P / ATmega2560";
                return false;
            }
            break;
        }
    }
    return m_mcuVms[compId].loadHex(hexContent, outError);
}

void LegacySpiceEngine::step(double dt) {
    LegacyLockGuard lk(m_mutex);
    if (!m_running) return;
    if (dt <= 0.0) dt = 0.001;

    double maxFreq = 0.0;
    for (size_t i = 0; i < m_elements.size(); ++i) {
        if ((m_elements[i].kind == EK_VAC || m_elements[i].kind == EK_VPULSE) && m_elements[i].secondaryValue > maxFreq) {
            maxFreq = m_elements[i].secondaryValue;
        }
    }
    int subSteps = 1;
    if (maxFreq > 0.0 && maxFreq * dt >= 0.1) {
        subSteps = clampInt98(static_cast<int>(ceil(maxFreq * dt * 8.0)), 1, 16);
    }
    double subDt = dt / static_cast<double>(subSteps);

    for (int s = 0; s < subSteps; ++s) {
        for (size_t i = 0; i < m_elements.size(); ++i) {
            if (m_elements[i].kind == EK_MCU &&
                (m_elements[i].rawType == "ATMEGA328P" || m_elements[i].rawType == "ATMEGA2560")) {
                std::map<std::string, LegacyAvrVm>::iterator vmIt = m_mcuVms.find(m_elements[i].id);
                if (vmIt != m_mcuVms.end() && vmIt->second.isLoaded()) {
                    double clk = (m_elements[i].primaryValue >= 1e5) ? m_elements[i].primaryValue : 16e6;
                    unsigned long cyc = static_cast<unsigned long>(clamp98(subDt * clk, 100.0, 200000.0));
                    vmIt->second.stepCycles(cyc);
                }
            }
        }
        double prevTime = m_simTime;
        m_simTime += subDt;
        bool ok = solveMNA(subDt, false);
        if (!ok) ok = solveMNA(subDt, true);
        m_converged = ok;
        if (!ok) {
            m_simTime = prevTime;
            updateTelemetry(subDt);
            return;
        }
        updateTelemetry(subDt);
    }
}

static void formatLegacyTelJson(std::ostringstream& oss, const LegacyTelemetry& tel) {
    oss << "{\"id\":\"" << escapeJson98(tel.id)
        << "\",\"type\":\"" << escapeJson98(tel.type)
        << "\",\"status\":\"" << escapeJson98(tel.status)
        << "\",\"values\":{";
    bool first = true;
    for (std::map<std::string, double>::const_iterator it = tel.values.begin(); it != tel.values.end(); ++it) {
        if (!first) oss << ",";
        double sv = isFinite98(it->second) ? it->second : 0.0;
        oss << "\"" << escapeJson98(it->first) << "\":" << sv;
        first = false;
    }
    oss << "}}";
}

std::string LegacySpiceEngine::getComponentTelemetryJson(const std::string& compId) const {
    LegacyLockGuard lk(m_mutex);
    std::ostringstream oss;
    oss << std::fixed << std::setprecision(4);
    std::map<std::string, LegacyTelemetry>::const_iterator it = m_telemetryMap.find(compId);
    if (it != m_telemetryMap.end()) {
        formatLegacyTelJson(oss, it->second);
    } else {
        LegacyTelemetry empty;
        empty.id = compId;
        empty.type = "UNKNOWN";
        empty.status = "NOT_FOUND";
        formatLegacyTelJson(oss, empty);
    }
    return oss.str();
}

std::string LegacySpiceEngine::getAllTelemetryJson() const {
    LegacyLockGuard lk(m_mutex);
    std::ostringstream oss;
    oss << std::fixed << std::setprecision(4);
    oss << "[";
    bool first = true;
    for (std::map<std::string, LegacyTelemetry>::const_iterator it = m_telemetryMap.begin(); it != m_telemetryMap.end(); ++it) {
        if (!first) oss << ",";
        formatLegacyTelJson(oss, it->second);
        first = false;
    }
    oss << "]";
    return oss.str();
}

} /* namespace nex98 */
