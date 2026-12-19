#include "SpiceEngine.h"
#include <algorithm>
#include <cmath>
#include <sstream>
#include <iomanip>
#include <cctype>
#include <set>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

namespace ped {

template <typename T>
static inline T nexClamp(T val, T lo, T hi) {
    return (val < lo) ? lo : ((val > hi) ? hi : val);
}

static std::string escapeJsonStr(const std::string& raw) {
    std::ostringstream esc;
    for (size_t i = 0; i < raw.size(); ++i) {
        unsigned char c = static_cast<unsigned char>(raw[i]);
        switch (c) {
            case '\"': esc << "\\\""; break;
            case '\\': esc << "\\\\"; break;
            case '\b': esc << "\\b"; break;
            case '\f': esc << "\\f"; break;
            case '\n': esc << "\\n"; break;
            case '\r': esc << "\\r"; break;
            case '\t': esc << "\\t"; break;
            default:
                if (c < 0x20) {
                    esc << "\\u" << std::hex << std::setw(4) << std::setfill('0')
                        << static_cast<int>(c) << std::dec;
                } else {
                    esc << static_cast<char>(c);
                }
                break;
        }
    }
    return esc.str();
}

static constexpr double VT = 0.02585;        // Thermal voltage at 300K (~25.85 mV)
static constexpr double GMIN = 1e-11;        // Minimal conductance to ground for numerical stability
static constexpr int MAX_NR_ITER = 60;       // Maximum Newton-Raphson iterations per time step
static constexpr double NR_TOLERANCE = 1e-4; // Voltage convergence tolerance (V)

SpiceEngine::SpiceEngine() : m_running(false), m_converged(true), m_simTime(0.0) {
    reset();
}

SpiceEngine::~SpiceEngine() {}

void SpiceEngine::resetUnlocked() {
    m_simTime = 0.0;
    m_converged = true;
    m_lastError.clear();
    m_nodeMap.clear();
    m_nodeVoltages.clear();
    m_vSourceCurrents.clear();
    m_elements.clear();
    m_unsupportedElements.clear();
    m_telemetryMap.clear();

    // Node 0 is always Reference Ground (0V)
    m_nodeMap["0"] = 0;
    m_nodeMap["GND"] = 0;
    m_nodeVoltages.push_back(0.0);
}

void SpiceEngine::reset() {
    std::lock_guard<std::mutex> lock(m_mutex);
    resetUnlocked();
}

void SpiceEngine::resetAll() {
    std::lock_guard<std::mutex> lock(m_mutex);
    resetUnlocked();
    m_mcuVms.clear();
    m_running = false;
}

int SpiceEngine::getOrCreateNode(const std::string& nodeName) {
    if (nodeName.empty() || nodeName == "0" || nodeName == "GND") return 0;
    auto it = m_nodeMap.find(nodeName);
    if (it != m_nodeMap.end()) {
        return it->second;
    }
    int newIdx = static_cast<int>(m_nodeVoltages.size());
    m_nodeMap[nodeName] = newIdx;
    m_nodeVoltages.push_back(0.0);
    return newIdx;
}

double SpiceEngine::pnjlim(double vnew, double vold, double vt, double vcrit) {
    if (vnew > vcrit && std::abs(vnew - vold) > 2.0 * vt) {
        if (vnew > vold) {
            if (vold > 0.0) {
                double arg = 1.0 + (vnew - vold) / vt;
                if (arg > 0.0) {
                    vnew = vold + vt * std::log(arg);
                } else {
                    vnew = vcrit;
                }
            } else {
                vnew = vt * std::log(std::max(1.0, vnew / vt));
            }
        } else {
            vnew = std::max(vnew, vold - 3.0 * vt);
        }
    }
    return vnew;
}

double SpiceEngine::parseEngineeringValueStatic(const std::string& valStr, double defaultVal) {
    if (valStr.empty()) return defaultVal;

    std::string numStr;
    size_t i = 0;
    while (i < valStr.size() && !std::isdigit(static_cast<unsigned char>(valStr[i])) &&
           valStr[i] != '-' && valStr[i] != '+' && valStr[i] != '.') {
        ++i;
    }
    while (i < valStr.size() && (std::isdigit(static_cast<unsigned char>(valStr[i])) ||
           valStr[i] == '.' || valStr[i] == '-' || valStr[i] == '+' ||
           valStr[i] == 'e' || valStr[i] == 'E')) {
        if ((valStr[i] == 'e' || valStr[i] == 'E') &&
            (i + 1 >= valStr.size() || (!std::isdigit(static_cast<unsigned char>(valStr[i + 1])) &&
             valStr[i + 1] != '-' && valStr[i + 1] != '+'))) {
            break;
        }
        if ((valStr[i] == '-' || valStr[i] == '+') && !numStr.empty() &&
            numStr.back() != 'e' && numStr.back() != 'E') {
            break;
        }
        numStr += valStr[i++];
    }
    if (numStr.empty() || numStr == "." || numStr == "-" || numStr == "+") return defaultVal;

    double val = defaultVal;
    try {
        val = std::stod(numStr);
    } catch (...) {
        return defaultVal;
    }

    std::string rest = valStr.substr(i);
    size_t firstChar = rest.find_first_not_of(" \t");
    if (firstChar == std::string::npos) return val;
    rest = rest.substr(firstChar);

    std::string upper;
    for (char c : rest) upper += static_cast<char>(std::toupper(static_cast<unsigned char>(c)));

    if (upper.rfind("MEG", 0) == 0) return val * 1e6;
    if (upper.rfind("GHZ", 0) == 0 || upper.rfind("GOHM", 0) == 0 || rest.rfind("GΩ", 0) == 0 || upper[0] == 'G') {
        return val * 1e9;
    }
    if (upper.rfind("MHZ", 0) == 0 || upper.rfind("MOHM", 0) == 0 || rest.rfind("MΩ", 0) == 0) {
        return val * 1e6;
    }
    if (upper.rfind("K", 0) == 0) return val * 1e3;
    // Lowercase 'm' is always milli (mH, mF, mA, mV, mΩ, ms, mW)
    if (rest[0] == 'm') return val * 1e-3;
    // Uppercase 'M' in EDA UI labels like "10M" or "1M" means Mega unless "MA"/"MV"/"MS"
    if (rest[0] == 'M') {
        if (rest.size() >= 2 && (rest[1] == 'A' || rest[1] == 'V' || rest[1] == 'S' || rest[1] == 'H')) {
            // Note: MHZ was already matched above
            return val * 1e-3;
        }
        return val * 1e6;
    }
    if (rest[0] == 'u' || rest[0] == 'U' ||
        (rest.size() >= 2 && static_cast<unsigned char>(rest[0]) == 0xC2 && static_cast<unsigned char>(rest[1]) == 0xB5) ||
        (rest.size() >= 2 && static_cast<unsigned char>(rest[0]) == 0xCE && static_cast<unsigned char>(rest[1]) == 0xBC)) {
        return val * 1e-6;
    }
    if (rest[0] == 'n' || rest[0] == 'N') return val * 1e-9;
    if (rest[0] == 'p' || rest[0] == 'P') return val * 1e-12;
    if (rest[0] == 'f') return val * 1e-15; // lowercase 'f' = femto; uppercase 'F' alone = Farad (1.0)

    return val;
}

double SpiceEngine::parseEngineeringValue(const std::string& valStr, double defaultVal) const {
    return parseEngineeringValueStatic(valStr, defaultVal);
}

static double parseRegulatorVoltage(const std::string& valStr, double defaultV) {
    // Prefer explicit target voltage after "->", "-", or before "V", avoiding IC part numbers like "2596" or "7805"
    std::string upper;
    for (char c : valStr) upper += static_cast<char>(std::toupper(static_cast<unsigned char>(c)));

    size_t arrow = upper.find("->");
    if (arrow != std::string::npos) {
        double v = SpiceEngine::parseEngineeringValueStatic(valStr.substr(arrow + 2), -1.0);
        if (v > 0.5 && v <= 60.0) return v;
    }
    // Check explicit suffix voltage like "5V", "3.3V", "12V", "9V", "24V", "-5.0", "-12"
    if (upper.find("3.3") != std::string::npos) return 3.3;
    if (upper.find("1.8V") != std::string::npos || upper.find("-1.8") != std::string::npos) return 1.8;
    if (upper.find("24V") != std::string::npos || upper.find("-24") != std::string::npos) return 24.0;
    if (upper.find("15V") != std::string::npos || upper.find("-15") != std::string::npos || upper.find("7815") != std::string::npos || upper.find("7915") != std::string::npos) return 15.0;
    if (upper.find("12V") != std::string::npos || upper.find("-12") != std::string::npos || upper.find("7812") != std::string::npos || upper.find("7912") != std::string::npos) return 12.0;
    if (upper.find("9V") != std::string::npos || upper.find("-9") != std::string::npos || upper.find("7809") != std::string::npos || upper.find("7909") != std::string::npos) return 9.0;
    if (upper.find("5.0") != std::string::npos || upper.find("5V") != std::string::npos || upper.find("7805") != std::string::npos || upper.find("7905") != std::string::npos) return 5.0;
    return defaultV;
}

static double parseMovClampVoltage(const std::string& valStr) {
    // Standard MOV codes like 14D471K => 47 * 10^1 = 470V, 10D271K => 270V, or explicit "275V"
    std::string upper;
    for (char c : valStr) upper += static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
    size_t dPos = upper.find('D');
    if (dPos != std::string::npos && dPos + 3 < upper.size() &&
        std::isdigit(static_cast<unsigned char>(upper[dPos + 1])) &&
        std::isdigit(static_cast<unsigned char>(upper[dPos + 2])) &&
        std::isdigit(static_cast<unsigned char>(upper[dPos + 3]))) {
        int sig = (upper[dPos + 1] - '0') * 10 + (upper[dPos + 2] - '0');
        int exp = upper[dPos + 3] - '0';
        double v = sig * std::pow(10.0, exp);
        if (v >= 5.0 && v <= 2000.0) return v;
    }
    double v = SpiceEngine::parseEngineeringValueStatic(valStr, 275.0);
    return nexClamp(v, 5.0, 2000.0);
}

static double parseSecondTokenValue(const std::string& valStr, double defaultVal) {
    size_t pos = valStr.find('/');
    if (pos != std::string::npos && pos + 1 < valStr.size()) {
        return SpiceEngine::parseEngineeringValueStatic(valStr.substr(pos + 1), defaultVal);
    }
    return defaultVal;
}

bool SpiceEngine::loadNetlist(const std::string& netlistContent) {
    std::lock_guard<std::mutex> lock(m_mutex);
    resetUnlocked();

    std::istringstream iss(netlistContent);
    std::string line;
    bool parsedAny = false;
    std::set<std::string> presentMcuIds;

    while (std::getline(iss, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty() || line[0] == '#' || line[0] == '*') continue;
        std::vector<std::string> parts;
        std::stringstream ss(line);
        std::string token;
        while (std::getline(ss, token, '|')) {
            parts.push_back(token);
        }
        if (parts.size() < 4) continue;

        CircuitElement el;
        el.id = parts[0];
        el.rawType = parts[1];
        std::string valStr = parts[2];
        std::string nodesStr = parts[3];

        std::stringstream nss(nodesStr);
        std::string nTok;
        while (std::getline(nss, nTok, ',')) {
            el.nodes.push_back(getOrCreateNode(nTok));
        }
        while (el.nodes.size() < 3) {
            el.nodes.push_back(0);
        }

        const std::string& t = el.rawType;
        if (t == "VDC" || t == "VCC" || t == "BATTERY" ||
            t == "BATTERY_18650" || t == "BATTERY_CR2032" || t == "SOLAR_PANEL" || t == "VREF_2V5") {
            bool isAcRail = (valStr.find("Hz") != std::string::npos || valStr.find("HZ") != std::string::npos);
            double defV = 12.0;
            if (t == "BATTERY_18650") defV = 3.7;
            else if (t == "BATTERY_CR2032") defV = 3.0;
            else if (t == "SOLAR_PANEL") defV = 6.0;
            else if (t == "VREF_2V5") defV = 2.5;
            if (isAcRail) {
                el.type = ElementType::VOLTAGE_AC;
                el.primaryValue = parseEngineeringValue(valStr, defV);
                size_t sp = valStr.find(' ');
                el.secondaryValue = (sp != std::string::npos)
                    ? std::max(0.1, parseEngineeringValue(valStr.substr(sp + 1), 50.0))
                    : 50.0;
            } else {
                el.type = ElementType::VOLTAGE_DC;
                el.primaryValue = parseEngineeringValue(valStr, defV);
            }
            if (t == "VCC") {
                el.nodes[1] = 0; // Single-pin VCC rail referenced to GND
            }
        } else if (t == "VAC" || t == "VSINE_GEN") {
            el.type = ElementType::VOLTAGE_AC;
            el.primaryValue = parseEngineeringValue(valStr, (t == "VSINE_GEN") ? 5.0 : 220.0);
            double freq = (t == "VSINE_GEN") ? 1000.0 : 50.0;
            size_t spacePos = valStr.find(' ');
            if (spacePos != std::string::npos) {
                // Skip prefix tokens like "AC" if present
                std::istringstream vss(valStr);
                std::string tok;
                double foundV = -1.0;
                double foundF = -1.0;
                while (vss >> tok) {
                    std::string up;
                    for (char c : tok) up += static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
                    if (up.find("HZ") != std::string::npos) {
                        foundF = parseEngineeringValue(tok, 50.0);
                    } else if (up.find('V') != std::string::npos) {
                        foundV = parseEngineeringValue(tok, el.primaryValue);
                    }
                }
                if (foundV > 0.0) el.primaryValue = foundV;
                if (foundF > 0.0) freq = foundF;
                else freq = std::max(0.1, parseEngineeringValue(valStr.substr(spacePos + 1), 50.0));
            }
            el.secondaryValue = std::max(0.1, freq);
        } else if (t == "VPULSE" || t == "VCLOCK") {
            el.type = ElementType::VOLTAGE_PULSE;
            el.primaryValue = parseEngineeringValue(valStr, 5.0);
            el.secondaryValue = 1000.0;
            el.tertiaryValue = 0.5;
            if (t == "VCLOCK") {
                el.primaryValue = 5.0;
                el.secondaryValue = std::max(0.5, parseEngineeringValue(valStr, 1000.0));
                el.nodes[1] = 0;
            } else {
                std::istringstream vss(valStr);
                std::string t1, t2, t3;
                vss >> t1 >> t2 >> t3;
                if (!t2.empty()) el.secondaryValue = std::max(0.5, parseEngineeringValue(t2, 1000.0));
                if (!t3.empty()) el.tertiaryValue = nexClamp(parseEngineeringValue(t3, 50.0) / 100.0, 0.05, 0.95);
            }
        } else if (t == "IDC") {
            el.type = ElementType::CURRENT_DC;
            el.primaryValue = parseEngineeringValue(valStr, 0.01);
        } else if (t == "JUMPER_0R") {
            el.type = ElementType::RESISTOR;
            el.primaryValue = 0.005;
        } else if (t == "FERRITE_BEAD") {
            el.type = ElementType::RESISTOR;
            el.primaryValue = std::max(0.05, parseEngineeringValue(valStr, 0.2));
        } else if (t == "RES" || t == "THERMISTOR" || t == "NTC_10K" || t == "RES_HIGH_POWER" || t == "MIC_ELECTRET") {
            el.type = ElementType::RESISTOR;
            double defR = (t == "NTC_10K") ? 10000.0 : ((t == "RES_HIGH_POWER") ? 10.0 : ((t == "MIC_ELECTRET") ? 2200.0 : 1000.0));
            double parsedR = parseEngineeringValue(valStr, defR);
            el.primaryValue = std::max(0.01, parsedR);
        } else if (t == "SHUNT_RES") {
            el.type = ElementType::RESISTOR;
            el.primaryValue = std::max(0.001, parseEngineeringValue(valStr, 0.01));
        } else if (t == "RES_ARRAY_4X") {
            // 4-channel isolated resistor array (pins: A1..A4, B1..B4); model primary section & preserve all nodes
            el.type = ElementType::RESISTOR;
            el.primaryValue = std::max(1.0, parseEngineeringValue(valStr, 10000.0));
        } else if (t == "SENSOR_LDR") {
            el.type = ElementType::RESISTOR;
            // Realistic CdS LDR inverse power law: R(Lux) = 100k * (10 / Lux)^0.7
            double lux = std::max(1.0, parseEngineeringValue(valStr, 500.0));
            el.primaryValue = nexClamp(100000.0 * std::pow(10.0 / lux, 0.7), 100.0, 1e6);
            el.secondaryValue = lux;
        } else if (t == "VARISTOR" || t == "MOV_275V" || t == "GDT_SURGE") {
            el.type = ElementType::VARISTOR;
            el.primaryValue = (t == "GDT_SURGE") ? nexClamp(parseEngineeringValue(valStr, 230.0), 50.0, 2000.0) : parseMovClampVoltage(valStr);
        } else if (t == "TVS_DIODE") {
            el.type = ElementType::TVS_DIODE;
            el.primaryValue = nexClamp(parseEngineeringValue(valStr, 15.0), 3.3, 400.0);
        } else if (t == "FUSE") {
            el.type = ElementType::FUSE;
            el.primaryValue = 0.05;
            el.secondaryValue = std::max(0.05, parseEngineeringValue(valStr, 2.0));
        } else if (t == "PTC_POLYFUSE") {
            el.type = ElementType::PTC_POLYFUSE;
            el.primaryValue = 0.25;
            el.secondaryValue = std::max(0.05, parseEngineeringValue(valStr, 0.5));
        } else if (t == "LAMP") {
            el.type = ElementType::RESISTOR;
            // Parse "12V 5W" => R = V^2 / P
            double vNom = parseEngineeringValue(valStr, 12.0);
            double pNom = 5.0;
            size_t sp = valStr.find(' ');
            if (sp != std::string::npos) {
                double pParsed = parseEngineeringValue(valStr.substr(sp + 1), 5.0);
                if (pParsed > 0.05) pNom = pParsed;
            }
            el.primaryValue = nexClamp((vNom * vNom) / pNom, 1.0, 10000.0);
        } else if (t == "POT" || t == "TRIMMER_POT") {
            el.type = ElementType::POTENTIOMETER;
            el.primaryValue = std::max(1.0, parseEngineeringValue(valStr, 10000.0));
            double ratio = 0.5;
            size_t pctPos = valStr.find('%');
            if (pctPos != std::string::npos) {
                size_t sp = valStr.rfind(' ', pctPos);
                std::string sub = (sp == std::string::npos) ? valStr : valStr.substr(sp + 1);
                ratio = nexClamp(parseEngineeringValue(sub, 50.0) / 100.0, 0.01, 0.99);
            }
            el.secondaryValue = ratio;
        } else if (t == "SWITCH_SPST" || t == "PUSH_BUTTON" || t == "TACT_SW_4P" || t == "DIP_SW_4P") {
            el.type = ElementType::SWITCH_SPST;
            bool closed = (valStr.find("CLOSED") != std::string::npos || valStr.find("PRESSED") != std::string::npos || valStr.find("ON") != std::string::npos);
            el.primaryValue = closed ? 1.0 : 0.0;
        } else if (t == "SWITCH_SPDT") {
            el.type = ElementType::SWITCH_SPDT;
            bool toNo = (valStr.find("NO") != std::string::npos || valStr.find("POS2") != std::string::npos ||
                         valStr.find("CLOSED") != std::string::npos || valStr.find("ON") != std::string::npos);
            el.primaryValue = toNo ? 1.0 : 0.0;
        } else if (t == "SWITCH_DPDT") {
            el.type = ElementType::SWITCH_DPDT;
            bool toNo = (valStr.find("POS2") != std::string::npos || valStr.find("NO") != std::string::npos ||
                         valStr.find("ON") != std::string::npos);
            el.primaryValue = toNo ? 1.0 : 0.0;
        } else if (t == "CAP_POL" || t == "CAP_TANTALUM" || t == "CAP_SUPER") {
            el.type = ElementType::CAPACITOR_POL;
            el.primaryValue = std::max(1e-12, parseEngineeringValue(valStr, (t == "CAP_SUPER") ? 1.0 : 100e-6));
            el.secondaryValue = std::max(2.5, parseSecondTokenValue(valStr, (t == "CAP_SUPER") ? 5.5 : 25.0)); // Rated voltage
        } else if (t == "CAP" || t == "CAP_CER" || t == "CAP_FILM") {
            el.type = ElementType::CAPACITOR;
            el.primaryValue = std::max(1e-12, parseEngineeringValue(valStr, 100e-9));
        } else if (t == "IND" || t == "IND_FERRITE" || t == "COMMON_MODE_CHOKE") {
            el.type = ElementType::INDUCTOR;
            el.primaryValue = std::max(1e-9, parseEngineeringValue(valStr, (t == "COMMON_MODE_CHOKE") ? 10e-3 : 33e-6));
        } else if (t == "CRYSTAL") {
            el.type = ElementType::CRYSTAL;
            el.primaryValue = std::max(32768.0, parseEngineeringValue(valStr, 16e6));
            el.secondaryValue = 18e-12; // Load/shunt capacitance
        } else if (t == "DIODE" || t == "PHOTODIODE" || t == "DIODE_1N4148" || t == "DIODE_UF4007") {
            el.type = ElementType::DIODE;
            el.primaryValue = 1e-12;
            el.secondaryValue = 1.25;
            el.prevVoltage1 = 0.65;
        } else if (t == "DIODE_SCHOTTKY" || t == "DIODE_1N5819" || t == "DIODE_1N5822" || t == "DIODE_MBR20100") {
            el.type = ElementType::DIODE;
            el.primaryValue = 1e-6;
            el.secondaryValue = 1.1;
            el.prevVoltage1 = 0.30;
        } else if (t == "LED" || t == "LED_IR") {
            el.type = ElementType::LED;
            el.primaryValue = (t == "LED_IR") ? 1e-14 : 1e-18;
            el.secondaryValue = (t == "LED_IR") ? 1.5 : 2.0;
            el.prevVoltage1 = (t == "LED_IR") ? 1.2 : 1.8;
        } else if (t == "LED_RGB" || t == "LED_WS2812B") {
            el.type = ElementType::LED_RGB;
            el.primaryValue = 1e-18;
            el.secondaryValue = 2.0;
        } else if (t == "ZENER" || t == "ZENER_3V3" || t == "ZENER_12V") {
            el.type = ElementType::ZENER;
            double defVz = (t == "ZENER_3V3") ? 3.3 : ((t == "ZENER_12V") ? 12.0 : 5.1);
            el.primaryValue = std::max(1.8, parseEngineeringValue(valStr, defVz));
            el.secondaryValue = 1.2;
        } else if (t == "BJT_NPN" || t == "BJT_BC547" || t == "BJT_2N2222" || t == "BJT_TIP122" || t == "BJT_2N3055") {
            el.type = ElementType::BJT_NPN;
            el.primaryValue = (t == "BJT_TIP122") ? 1000.0 : ((t == "BJT_2N3055") ? 50.0 : ((t == "BJT_BC547") ? 250.0 : 150.0));
            el.secondaryValue = 1e-14;
            el.prevVoltage1 = (t == "BJT_TIP122") ? 1.25 : 0.65;
        } else if (t == "BJT_PNP" || t == "BJT_BC557" || t == "BJT_TIP127") {
            el.type = ElementType::BJT_PNP;
            el.primaryValue = (t == "BJT_TIP127") ? 1000.0 : ((t == "BJT_BC557") ? 220.0 : 120.0);
            el.secondaryValue = 1e-14;
            el.prevVoltage1 = (t == "BJT_TIP127") ? 1.25 : 0.65;
        } else if (t == "MOSFET_N" || t == "MOSFET_2N7000" || t == "MOSFET_IRLZ44N" || t == "MOSFET_IRF3205" || t == "MOSFET_AO3400") {
            el.type = ElementType::MOSFET_N;
            el.primaryValue = (t == "MOSFET_IRLZ44N" || t == "MOSFET_AO3400") ? 1.4 : ((t == "MOSFET_2N7000") ? 2.0 : 2.2);
            el.secondaryValue = (t == "MOSFET_IRF3205") ? 2.5 : ((t == "MOSFET_2N7000") ? 0.15 : 0.85);
        } else if (t == "MOSFET_P" || t == "MOSFET_AO3401") {
            el.type = ElementType::MOSFET_P;
            el.primaryValue = (t == "MOSFET_AO3401") ? 1.4 : 2.2;
            el.secondaryValue = 0.65;
        } else if (t == "JFET_N" || t == "JFET_P") {
            el.type = ElementType::JFET_N;
            el.primaryValue = -3.0; // Vp (pinch-off)
            el.secondaryValue = 0.010; // Idss = 10mA
        } else if (t == "IGBT") {
            el.type = ElementType::IGBT;
            el.primaryValue = 4.5;  // Vge_th
            el.secondaryValue = 1.5; // Vce_sat
        } else if (t == "SCR") {
            el.type = ElementType::SCR;
            el.primaryValue = 0.7;   // Vgt
            el.secondaryValue = 0.005; // I_hold
        } else if (t == "TRIAC") {
            el.type = ElementType::TRIAC;
            el.primaryValue = 0.8;
            el.secondaryValue = 0.010;
        } else if (t == "DIAC") {
            el.type = ElementType::DIAC;
            el.primaryValue = nexClamp(parseEngineeringValue(valStr, 32.0), 10.0, 100.0);
        } else if (t == "OPTOCOUPLER" || t == "OPTO_4N35" || t == "OPTO_MOC3021" || t == "RELAY_SSR") {
            el.type = ElementType::OPTOCOUPLER;
            el.primaryValue = 1.0; // CTR = 100%
            el.prevVoltage1 = 1.1;
        } else if (t == "TL431") {
            el.type = ElementType::TL431;
            el.primaryValue = 2.495; // Vref
        } else if (t == "MOTOR_DC" || t == "FAN_DC_12V") {
            el.type = ElementType::MOTOR_DC;
            el.primaryValue = (t == "FAN_DC_12V") ? 48.0 : 12.0; // Armature Ra (Ohm)
            el.secondaryValue = parseEngineeringValue(valStr, 2450.0);
        } else if (t == "SOLENOID" || t == "PELTIER_TEC") {
            el.type = ElementType::RESISTOR;
            el.primaryValue = (t == "PELTIER_TEC") ? 2.2 : 12.0; // Realistic DC coil / TEC resistance
        } else if (t == "MOTOR_3PH") {
            el.type = ElementType::MOTOR_3PH;
            el.primaryValue = 15.0; // Stator phase resistance
            el.secondaryValue = parseEngineeringValue(valStr, 1500.0);
        } else if (t == "STEPPER_MOTOR") {
            el.type = ElementType::STEPPER_MOTOR;
            el.primaryValue = 10.0; // Phase coil resistance (Ohm)
            el.secondaryValue = 1.8; // Degrees per full step
        } else if (t == "SERVO_MOTOR") {
            el.type = ElementType::SERVO_MOTOR;
            el.primaryValue = 50.0; // Control impedance load
            el.phaseAngle = 90.0;
        } else if (t == "STEP_DRIVER") {
            el.type = ElementType::STEP_DRIVER;
            el.primaryValue = 12.0;
        } else if (t == "VFD_INVERTER") {
            el.type = ElementType::VFD_INVERTER;
            el.primaryValue = nexClamp(parseEngineeringValue(valStr, 50.0), 1.0, 400.0);
        } else if (t == "BUZZER" || t == "SPEAKER" || t == "PIEZO_DISC") {
            el.type = ElementType::BUZZER;
            el.primaryValue = (t == "SPEAKER") ? std::max(4.0, parseEngineeringValue(valStr, 8.0)) : ((t == "PIEZO_DISC") ? 400.0 : 150.0);
            el.secondaryValue = (t == "SPEAKER") ? 0.5 : std::max(1.5, parseEngineeringValue(valStr, 5.0));
        } else if (t == "TRANSFORMER" || t == "TRANSFORMER_CT") {
            el.type = ElementType::TRANSFORMER;
            double vPri = parseEngineeringValue(valStr, 220.0);
            double vSec = parseSecondTokenValue(valStr, (t == "TRANSFORMER_CT") ? 12.0 : 15.0);
            el.primaryValue = (vSec > 0.1) ? (vPri / vSec) : (220.0 / 15.0);
        } else if (t == "NE555" || t == "PWM_UC3842") {
            el.type = ElementType::NE555;
            el.primaryValue = parseEngineeringValue(valStr, (t == "PWM_UC3842") ? 50000.0 : 1000.0);
            el.ne555High = true; // Start charging cleanly
        } else if (t == "OPAMP" || t == "OPAMP_TL072" || t == "OPAMP_LM741" || t == "OPAMP_NE5532" ||
                   t == "OPAMP_LM324" || t == "OPAMP_MCP6002" || t == "OPAMP_OP07" || t == "OPAMP_INA128" ||
                   t == "AUDIO_LM386" || t == "AUDIO_TDA2030") {
            el.type = ElementType::OPAMP;
            el.primaryValue = (t == "AUDIO_LM386") ? 20.0 : ((t == "AUDIO_TDA2030") ? 30.0 : 20000.0);
        } else if (t == "COMP_LM393" || t == "COMP_LM339") {
            el.type = ElementType::COMPARATOR;
            el.primaryValue = 50000.0;
        } else if (t == "RELAY" || t == "RELAY_DPDT") {
            el.type = ElementType::RELAY;
            el.primaryValue = std::max(1.5, parseEngineeringValue(valStr, (t == "RELAY_DPDT") ? 12.0 : 5.0));
        } else if (t == "REG_7805" || t == "REG_7812" || t == "REG_7809" ||
                   t == "REG_AMS1117_3V3" || t == "REG_AMS1117_5V" || t == "CHARGER_TP4056") {
            el.type = ElementType::REGULATOR;
            double defReg = 5.0;
            if (t == "REG_AMS1117_3V3") defReg = 3.3;
            else if (t == "REG_7812") defReg = 12.0;
            else if (t == "REG_7809") defReg = 9.0;
            else if (t == "CHARGER_TP4056") defReg = 4.2;
            el.primaryValue = (t == "CHARGER_TP4056") ? 4.2 : parseRegulatorVoltage(valStr, defReg);
            el.secondaryValue = (t == "REG_AMS1117_3V3" || t == "REG_AMS1117_5V" || t == "CHARGER_TP4056") ? 0.8 : 1.5; // Dropout
        } else if (t == "REG_LM317") {
            el.type = ElementType::REG_LM317;
            el.primaryValue = 1.25;
        } else if (t == "REG_7905" || t == "REG_7912") {
            el.type = ElementType::REG_NEG;
            el.primaryValue = std::abs(parseRegulatorVoltage(valStr, (t == "REG_7912") ? 12.0 : 5.0));
        } else if (t == "BUCK_LM2596" || t == "BUCK_XL4015") {
            el.type = ElementType::REG_BUCK;
            el.primaryValue = parseRegulatorVoltage(valStr, 5.0);
        } else if (t == "BOOST_MT3608") {
            el.type = ElementType::REG_BOOST;
            el.primaryValue = parseRegulatorVoltage(valStr, 12.0);
        } else if (t == "IR2110" || t == "L298N" || t == "IC_ULN2003") {
            el.type = ElementType::GATE_DRIVER;
            el.primaryValue = (t == "L298N" || t == "IC_ULN2003") ? 1.0 : 0.0;
        } else if (t.rfind("GATE_", 0) == 0) {
            el.type = ElementType::LOGIC_GATE;
            if (t == "GATE_AND") el.primaryValue = 0;
            else if (t == "GATE_OR") el.primaryValue = 1;
            else if (t == "GATE_NOT") el.primaryValue = 2;
            else if (t == "GATE_NAND") el.primaryValue = 3;
            else if (t == "GATE_NOR") el.primaryValue = 4;
            else el.primaryValue = 5; // XOR
        } else if (t == "IC_74HC00" || t == "IC_74HC02" || t == "IC_74HC04" ||
                   t == "IC_74HC08" || t == "IC_74HC14" || t == "IC_74HC32" || t == "IC_74HC86" ||
                   t == "IC_CD4011" || t == "IC_74HC245" || t == "IC_74HC573" || t == "IC_CD4066") {
            el.type = ElementType::IC_CMOS_COMB;
            if (t == "IC_74HC00" || t == "IC_CD4011") el.primaryValue = 3; // NAND
            else if (t == "IC_74HC02") el.primaryValue = 4;               // NOR
            else if (t == "IC_74HC04" || t == "IC_74HC14") el.primaryValue = 2; // Dual NOT
            else if (t == "IC_74HC08" || t == "IC_74HC245" || t == "IC_74HC573" || t == "IC_CD4066") el.primaryValue = 0; // Buffer/AND
            else if (t == "IC_74HC32") el.primaryValue = 1;               // OR
            else el.primaryValue = 5;                                     // XOR
        } else if (t == "IC_74HC74" || t == "IC_CD4013") {
            el.type = ElementType::IC_74HC74;
        } else if (t == "IC_74HC138") {
            el.type = ElementType::IC_74HC138;
        } else if (t == "IC_74HC595" || t == "IC_74HC164" || t == "IC_74HC165") {
            el.type = ElementType::IC_74HC595;
        } else if (t == "IC_CD4017") {
            el.type = ElementType::IC_CD4017;
        } else if (t == "SEG7_CC" || t == "SEG7_CA") {
            el.type = ElementType::SEG7_CC;
        } else if (t == "LCD_1602" || t == "OLED_SSD1306") {
            el.type = ElementType::LCD_1602;
        } else if (t == "SENSOR_MQ2" || t == "CURR_ACS712" || t == "SENSOR_LM35") {
            el.type = ElementType::SENSOR_MQ2;
            el.primaryValue = nexClamp(parseEngineeringValue(valStr, (t == "SENSOR_LM35") ? 25.0 : 300.0), 1.0, 10000.0);
        } else if (t == "SENSOR_DHT11" || t == "SENSOR_DS18B20" || t == "SENSOR_BMP280" ||
                   t == "SENSOR_MPU6050" || t == "SENSOR_HC_SR04" || t == "SENSOR_PIR_SR501" ||
                   t == "SENSOR_HALL_A3144" || t == "SENSOR_IR_RX" || t == "CURR_INA219" ||
                   t == "DAC_MCP4725" || t == "ADC_ADS1115" ||
                   t == "IC_MAX232" || t == "IC_MAX485" || t == "IC_MCP2515" || t == "IC_CH340G" ||
                   t == "IC_PCF8574" || t == "IC_DS1307" || t == "IC_AT24C256" ||
                   t == "MODULE_NRF24L01" || t == "MODULE_HC05_BT" || t == "MODULE_LORA_SX1278" ||
                   t == "ROTARY_ENCODER") {
            el.type = ElementType::SENSOR_DHT11;
            el.primaryValue = 25.0;
            el.secondaryValue = 60.0;
        } else if (t == "ATMEGA328P" || t == "ATMEGA2560" ||
                   t == "AT89C51" || t == "ESP32" || t == "STM32F103" ||
                   t == "ATTINY85" || t == "ARDUINO_UNO" || t == "ARDUINO_NANO" ||
                   t == "ESP8266_12E" || t == "ESP32_S3" || t == "RP2040_PICO" || t == "PIC16F877A") {
            el.type = ElementType::MCU;
            el.primaryValue = parseEngineeringValue(valStr, 16e6);
            presentMcuIds.insert(el.id);
        } else if (t == "OSC_4CH" || t == "DMM" || t == "LOGIC_ANALYZER" || t == "SPECTRUM_ANALYZER" || t == "TEST_POINT") {
            el.type = ElementType::PROBE;
        } else if (t.rfind("PIN_HDR_", 0) == 0 || t.rfind("SCREW_TERM_", 0) == 0 ||
                   t.rfind("JST_", 0) == 0 || t == "USB_C" || t == "USB_MICRO_B" ||
                   t == "RJ45_ETH" || t == "DB9_RS232" || t == "AUDIO_JACK_3V5" || t == "SMA_RF" ||
                   t == "DC_BARREL_JACK" || t == "MOUNTING_HOLE_M3") {
            el.type = ElementType::PASSIVE_CONNECTOR;
        } else {
            // Never silently skip unknown types — record explicitly for honest error reporting
            m_unsupportedElements.push_back(el.id + ":" + el.rawType);
            continue;
        }

        m_elements.push_back(el);
        parsedAny = true;
    }

    // Evict stale MCU VMs from previous projects so firmware never leaks across projects
    for (auto it = m_mcuVms.begin(); it != m_mcuVms.end(); ) {
        if (presentMcuIds.find(it->first) == presentMcuIds.end()) {
            it = m_mcuVms.erase(it);
        } else {
            ++it;
        }
    }

    if (!m_unsupportedElements.empty()) {
        std::ostringstream oss;
        oss << "Unsupported component(s) in netlist: ";
        for (size_t i = 0; i < m_unsupportedElements.size(); ++i) {
            if (i > 0) oss << ", ";
            oss << m_unsupportedElements[i];
        }
        m_converged = false;
        m_lastError = oss.str();
        return false;
    }

    if (!parsedAny) {
        m_converged = false;
        m_lastError = "Empty netlist";
        return false;
    }

    // Solve initial operating point / first step
    m_converged = solveMNA(0.001, false);
    if (!m_converged) {
        m_converged = solveMNA(0.001, true);
    }
    updateTelemetry(0.001);
    return m_converged;
}

bool SpiceEngine::solveLinearSystem(
    std::vector<std::vector<double>>& A,
    std::vector<double>& b,
    std::vector<double>& x
) const {
    int n = static_cast<int>(b.size());
    if (n == 0) return true;
    x.assign(n, 0.0);

    for (int col = 0; col < n; ++col) {
        int pivotRow = col;
        double maxVal = std::abs(A[col][col]);
        for (int row = col + 1; row < n; ++row) {
            double v = std::abs(A[row][col]);
            if (v > maxVal) {
                maxVal = v;
                pivotRow = row;
            }
        }

        if (maxVal < 1e-13 || !std::isfinite(maxVal)) {
            return false;
        }

        if (pivotRow != col) {
            std::swap(A[col], A[pivotRow]);
            std::swap(b[col], b[pivotRow]);
        }

        double pivot = A[col][col];
        double invPivot = 1.0 / pivot;
        for (int j = col; j < n; ++j) {
            A[col][j] *= invPivot;
        }
        b[col] *= invPivot;

        for (int row = 0; row < n; ++row) {
            if (row != col) {
                double factor = A[row][col];
                if (std::abs(factor) > 1e-15) {
                    for (int j = col; j < n; ++j) {
                        A[row][j] -= factor * A[col][j];
                    }
                    b[row] -= factor * b[col];
                }
            }
        }
    }

    for (int i = 0; i < n; ++i) {
        if (!std::isfinite(b[i])) return false;
    }
    x = b;
    return true;
}

bool SpiceEngine::solveMNA(double dt, bool useDampedStart) {
    if (dt <= 0.0) dt = 0.001;
    int numNodes = static_cast<int>(m_nodeVoltages.size()) - 1;
    if (numNodes <= 0) {
        m_lastError = "No electrical nodes";
        return false;
    }

    std::vector<int> vSourceIndices;
    for (size_t i = 0; i < m_elements.size(); ++i) {
        if (m_elements[i].type == ElementType::VOLTAGE_DC ||
            m_elements[i].type == ElementType::VOLTAGE_AC ||
            m_elements[i].type == ElementType::VOLTAGE_PULSE) {
            vSourceIndices.push_back(static_cast<int>(i));
        }
    }

    int numVSources = static_cast<int>(vSourceIndices.size());
    int dim = numNodes + numVSources;

    std::vector<double> currentSolution(dim, 0.0);
    if (!useDampedStart) {
        for (int i = 1; i <= numNodes; ++i) {
            currentSolution[i - 1] = m_nodeVoltages[i];
        }
    }

    auto stampG = [&](std::vector<std::vector<double>>& G, int n1, int n2, double g) {
        if (n1 > 0) G[n1 - 1][n1 - 1] += g;
        if (n2 > 0) G[n2 - 1][n2 - 1] += g;
        if (n1 > 0 && n2 > 0) {
            G[n1 - 1][n2 - 1] -= g;
            G[n2 - 1][n1 - 1] -= g;
        }
    };

    auto stampI = [&](std::vector<double>& rhs, int n1, int n2, double currentFrom1To2) {
        if (n1 > 0) rhs[n1 - 1] -= currentFrom1To2;
        if (n2 > 0) rhs[n2 - 1] += currentFrom1To2;
    };

    auto stampDiodePair = [&](std::vector<std::vector<double>>& A, std::vector<double>& rhs,
                              int nA, int nK, double vdRaw, double is, double nFactor,
                              double /*vMaxClamp*/, double vZener) {
        double nVt = nFactor * VT;
        double gMax = 10.0; // Physical Rs ~ 0.1 Ohm bulk resistance ceiling (C1 continuous!)
        double vKnee = nVt * std::log(std::max(1.0, (gMax * nVt) / std::max(1e-24, is)));

        double id = 0.0;
        double gd = 1e-9;
        double vdEval = vdRaw;

        constexpr double gLeak = 1e-9;
        if (vZener > 0.0 && vdRaw < -vZener) {
            double vRev = -vdRaw - vZener;
            double gZ = 0.5;
            id = -is - gZ * vRev + gLeak * vdRaw;
            gd = gZ + gLeak;
        } else if (vdRaw <= vKnee) {
            double expArg = nexClamp(vdRaw / nVt, -80.0, 80.0);
            double expTerm = std::exp(expArg);
            id = is * (expTerm - 1.0) + gLeak * vdRaw;
            gd = (is / nVt) * expTerm + gLeak;
        } else {
            double expKnee = std::exp(std::min(vKnee / nVt, 80.0));
            double idKnee = is * (expKnee - 1.0);
            id = idKnee + gMax * (vdRaw - vKnee) + gLeak * vdRaw;
            gd = gMax + gLeak;
        }

        // Exact C1 tangent chord anchored at vdEval (leakage term cancels cleanly!)
        double iEq = id - gd * vdEval;
        stampG(A, nA, nK, gd);
        stampI(rhs, nA, nK, iEq);
    };

    // Reusable buffers to avoid per-iteration heap churn
    std::vector<std::vector<double>> A(dim, std::vector<double>(dim, 0.0));
    std::vector<double> rhs(dim, 0.0);
    for (auto& el : m_elements) {
        el.nrLimV = el.prevVoltage1;
    }

    bool nrConverged = false;
    for (int iter = 0; iter < MAX_NR_ITER; ++iter) {
        bool anyJunctionLimited = false;
        for (int r = 0; r < dim; ++r) {
            std::fill(A[r].begin(), A[r].end(), 0.0);
            rhs[r] = 0.0;
        }

        double gminStep = useDampedStart && iter < 12 ? (GMIN * std::pow(10.0, 4.0 * (12 - iter) / 12.0)) : GMIN;
        for (int i = 0; i < numNodes; ++i) {
            A[i][i] += gminStep;
        }

        auto getV = [&](int nodeIdx) -> double {
            if (nodeIdx <= 0 || nodeIdx > numNodes) return 0.0;
            return currentSolution[nodeIdx - 1];
        };

        int vSrcCounter = 0;
        for (size_t idx = 0; idx < m_elements.size(); ++idx) {
            auto& el = m_elements[idx];
            int n1 = el.nodes[0];
            int n2 = el.nodes[1];
            int n3 = el.nodes[2];

            switch (el.type) {
                case ElementType::RESISTOR: {
                    double g = 1.0 / std::max(0.005, el.primaryValue);
                    stampG(A, n1, n2, g);
                    break;
                }
                case ElementType::FUSE: {
                    double r = el.blown ? 1e9 : std::max(0.02, el.primaryValue);
                    stampG(A, n1, n2, 1.0 / r);
                    break;
                }
                case ElementType::PTC_POLYFUSE: {
                    double r = el.blown ? 5000.0 : std::max(0.1, el.primaryValue);
                    stampG(A, n1, n2, 1.0 / r);
                    break;
                }
                case ElementType::VARISTOR:
                case ElementType::TVS_DIODE: {
                    double vd = getV(n1) - getV(n2);
                    double vClamp = el.primaryValue;
                    double gLeak = 1e-8;
                    if (std::abs(vd) > vClamp) {
                        double sgn = (vd >= 0.0) ? 1.0 : -1.0;
                        double vExcess = std::abs(vd) - vClamp;
                        double gClamp = 1.0;
                        double iTotal = sgn * (gLeak * vClamp + gClamp * vExcess);
                        double gTotal = gLeak + gClamp;
                        stampG(A, n1, n2, gTotal);
                        stampI(rhs, n1, n2, iTotal - gTotal * vd);
                    } else {
                        stampG(A, n1, n2, gLeak);
                    }
                    break;
                }
                case ElementType::SWITCH_SPST: {
                    double g = (el.primaryValue >= 0.5) ? 10.0 : 1e-9;
                    stampG(A, n1, n2, g);
                    break;
                }
                case ElementType::SWITCH_SPDT: {
                    // nodes: 0=COM, 1=NO, 2=NC
                    bool toNo = (el.primaryValue >= 0.5);
                    stampG(A, n1, n2, toNo ? 10.0 : 1e-9);
                    stampG(A, n1, n3, toNo ? 1e-9 : 10.0);
                    break;
                }
                case ElementType::SWITCH_DPDT: {
                    // nodes: 0=COM1, 1=NO1, 2=NC1, 3=COM2, 4=NO2, 5=NC2
                    bool toNo = (el.primaryValue >= 0.5);
                    stampG(A, n1, n2, toNo ? 10.0 : 1e-9);
                    stampG(A, n1, n3, toNo ? 1e-9 : 10.0);
                    if (el.nodes.size() >= 6) {
                        stampG(A, el.nodes[3], el.nodes[4], toNo ? 10.0 : 1e-9);
                        stampG(A, el.nodes[3], el.nodes[5], toNo ? 1e-9 : 10.0);
                    }
                    break;
                }
                case ElementType::POTENTIOMETER: {
                    double rTotal = std::max(1.0, el.primaryValue);
                    double ratio = nexClamp(el.secondaryValue, 0.01, 0.99);
                    stampG(A, n1, n2, 1.0 / (rTotal * ratio));
                    stampG(A, n2, n3, 1.0 / (rTotal * (1.0 - ratio)));
                    break;
                }
                case ElementType::CAPACITOR:
                case ElementType::CAPACITOR_POL: {
                    if (el.type == ElementType::CAPACITOR_POL && el.blown) {
                        // Blown electrolytic behaves as degraded leaky/open element
                        stampG(A, n1, n2, 1e-4);
                    } else {
                        double gEq = el.primaryValue / dt;
                        double iEq = -gEq * el.prevVoltage1;
                        stampG(A, n1, n2, gEq);
                        stampI(rhs, n1, n2, iEq);
                    }
                    break;
                }
                case ElementType::INDUCTOR: {
                    double gEq = dt / std::max(1e-9, el.primaryValue);
                    stampG(A, n1, n2, gEq);
                    stampI(rhs, n1, n2, el.prevCurrent);
                    break;
                }
                case ElementType::CRYSTAL: {
                    // Resonator equivalent shunt capacitance C0 + motional loss conductance
                    double gC0 = el.secondaryValue / dt;
                    stampG(A, n1, n2, gC0 + 1e-6);
                    stampI(rhs, n1, n2, -gC0 * el.prevVoltage1);
                    break;
                }
                case ElementType::VOLTAGE_DC:
                case ElementType::VOLTAGE_AC:
                case ElementType::VOLTAGE_PULSE: {
                    int row = numNodes + vSrcCounter;
                    double vTarget = el.primaryValue;
                    if (el.type == ElementType::VOLTAGE_AC) {
                        double freq = (el.secondaryValue > 0.0) ? el.secondaryValue : 50.0;
                        vTarget = el.primaryValue * std::sin(2.0 * M_PI * freq * m_simTime);
                    } else if (el.type == ElementType::VOLTAGE_PULSE) {
                        double freq = std::max(0.5, el.secondaryValue);
                        double duty = nexClamp(el.tertiaryValue, 0.05, 0.95);
                        double phase = std::fmod(m_simTime * freq, 1.0);
                        if (phase < 0.0) phase += 1.0;
                        vTarget = (phase < duty) ? el.primaryValue : 0.0;
                    }
                    int posNode = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? n1 : n2;
                    int negNode = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? 0 : n1;
                    if (posNode > 0) {
                        A[posNode - 1][row] += 1.0;
                        A[row][posNode - 1] += 1.0;
                    }
                    if (negNode > 0) {
                        A[negNode - 1][row] -= 1.0;
                        A[row][negNode - 1] -= 1.0;
                    }
                    rhs[row] = vTarget;
                    vSrcCounter++;
                    break;
                }
                case ElementType::CURRENT_DC: {
                    stampI(rhs, n1, n2, el.primaryValue);
                    break;
                }
                case ElementType::DIODE:
                case ElementType::LED:
                case ElementType::ZENER: {
                    double is = (el.type == ElementType::LED) ? 1e-18 : ((el.type == ElementType::ZENER) ? 1e-12 : el.primaryValue);
                    double nFactor = el.secondaryValue;
                    double nVt = nFactor * VT;
                    double vcrit = nVt * std::log(nVt / (std::sqrt(2.0) * is));
                    double vdRaw = getV(n1) - getV(n2);
                    double vdLim = (iter == 0) ? el.nrLimV : pnjlim(vdRaw, el.nrLimV, nVt, vcrit);
                    if (std::abs(vdLim - vdRaw) > 1e-3) anyJunctionLimited = true;
                    el.nrLimV = vdLim;
                    double vMax = (el.type == ElementType::LED) ? 2.6 : 1.1;
                    double vZ = (el.type == ElementType::ZENER) ? el.primaryValue : 0.0;
                    stampDiodePair(A, rhs, n1, n2, vdLim, is, nFactor, vMax, vZ);
                    break;
                }
                case ElementType::LED_RGB: {
                    // nodes: 0=R, 1=G, 2=B, 3=COM (Common Cathode)
                    int nCom = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    const double vMaxes[3] = {2.1, 2.4, 3.1};
                    const double isArr[3] = {1e-16, 1e-18, 1e-22};
                    for (int ch = 0; ch < 3; ++ch) {
                        int nAn = el.nodes[ch];
                        double vd = getV(nAn) - getV(nCom);
                        stampDiodePair(A, rhs, nAn, nCom, vd, isArr[ch], 2.0, vMaxes[ch], 0.0);
                    }
                    break;
                }
                case ElementType::BJT_NPN:
                case ElementType::BJT_PNP: {
                    double sign = (el.type == ElementType::BJT_NPN) ? 1.0 : -1.0;
                    double vbeRaw = sign * (getV(n1) - getV(n3));
                    double vce = sign * (getV(n2) - getV(n3));
                    double beta = std::max(20.0, el.primaryValue);
                    double is = std::max(1e-15, el.secondaryValue);
                    double nVt = 1.15 * VT;
                    double vcrit = nVt * std::log(nVt / (std::sqrt(2.0) * (is / beta)));

                    double vbeLim = (iter == 0) ? el.nrLimV : pnjlim(vbeRaw, el.nrLimV, nVt, vcrit);
                    if (std::abs(vbeLim - vbeRaw) > 1e-3) anyJunctionLimited = true;
                    el.nrLimV = vbeLim;

                    // Exact C1 smooth continuation above vKnee (models ~0.5 Ohm intrinsic base bulk resistance Rb)
                    const double gBeMax = 2.0;
                    const double isBase = is / beta;
                    const double vKnee = nVt * std::log(std::max(1.0, (gBeMax * nVt) / std::max(1e-24, isBase)));
                    double ibCore = 0.0;
                    double gbeCore = 0.0;
                    if (vbeLim <= vKnee) {
                        double expArg = nexClamp(vbeLim / nVt, -60.0, 80.0);
                        double expBe = std::exp(expArg);
                        ibCore = isBase * (expBe - 1.0);
                        gbeCore = (isBase / nVt) * expBe;
                    } else {
                        double expKnee = std::exp(std::min(vKnee / nVt, 80.0));
                        double ibKnee = isBase * (expKnee - 1.0);
                        ibCore = ibKnee + gBeMax * (vbeLim - vKnee);
                        gbeCore = gBeMax;
                    }
                    double ib = ibCore + 1e-7 * vbeLim;
                    double gbe = gbeCore + 1e-7;

                    // Smooth C-infinity saturation curve across vce = 0 (eliminates 0+/0- Jacobian kink in deep saturation!)
                    double satArg = nexClamp(vce / 0.15, -15.0, 15.0);
                    double satFactor = std::tanh(satArg);
                    double sech2 = 1.0 - satFactor * satFactor;
                    double ic = beta * ibCore * satFactor + 1e-5 * vce;
                    double gm = beta * gbeCore * satFactor;
                    double gce = 1e-5 + (beta * std::max(0.0, ibCore) * sech2 / 0.15);

                    // Exact C1 chord anchored at vbeLim
                    double iBeEq = sign * (ib - gbe * vbeLim);
                    stampG(A, n1, n3, gbe);
                    stampI(rhs, n1, n3, iBeEq);

                    double iCeEq = sign * (ic - gce * vce - gm * vbeLim);
                    stampG(A, n2, n3, gce);
                    if (n2 > 0 && n1 > 0) A[n2 - 1][n1 - 1] += gm;
                    if (n2 > 0 && n3 > 0) A[n2 - 1][n3 - 1] -= gm;
                    if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] -= gm;
                    if (n3 > 0 && n3 > 0) A[n3 - 1][n3 - 1] += gm;
                    stampI(rhs, n2, n3, iCeEq);
                    break;
                }
                case ElementType::MOSFET_N:
                case ElementType::MOSFET_P: {
                    double sign = (el.type == ElementType::MOSFET_N) ? 1.0 : -1.0;
                    double vgs = sign * (getV(n1) - getV(n3));
                    double vds = sign * (getV(n2) - getV(n3));
                    double vth = el.primaryValue;
                    double kp = el.secondaryValue;

                    // Handle reverse conduction (vds < 0) symmetrically + body diode
                    int drainN = n2;
                    int srcN = n3;
                    double revSign = 1.0;
                    if (vds < 0.0) {
                        drainN = n3;
                        srcN = n2;
                        vgs = sign * (getV(n1) - getV(srcN));
                        vds = -vds;
                        revSign = -1.0;
                    }

                    double id = 0.0;
                    double gds = 1e-6;
                    double gm = 0.0;
                    if (vgs > vth) {
                        double vov = vgs - vth;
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

                    double iEq = sign * (id - gds * vds - gm * vgs);
                    stampG(A, drainN, srcN, gds);
                    if (drainN > 0 && n1 > 0) A[drainN - 1][n1 - 1] += gm;
                    if (drainN > 0 && srcN > 0) A[drainN - 1][srcN - 1] -= gm;
                    if (srcN > 0 && n1 > 0) A[srcN - 1][n1 - 1] -= gm;
                    if (srcN > 0 && srcN > 0) A[srcN - 1][srcN - 1] += gm;
                    stampI(rhs, drainN, srcN, iEq);
                    (void)revSign;

                    // Intrinsic body diode: S->D for NMOS, D->S for PMOS
                    if (el.type == ElementType::MOSFET_N) {
                        stampDiodePair(A, rhs, n3, n2, getV(n3) - getV(n2), 1e-12, 1.3, 1.0, 0.0);
                    } else {
                        stampDiodePair(A, rhs, n2, n3, getV(n2) - getV(n3), 1e-12, 1.3, 1.0, 0.0);
                    }
                    break;
                }
                case ElementType::JFET_N: {
                    // n1=G, n2=D, n3=S
                    double vgs = getV(n1) - getV(n3);
                    double vds = std::max(0.0, getV(n2) - getV(n3));
                    double vp = el.primaryValue; // -3V
                    double idss = el.secondaryValue;
                    double id = 0.0, gm = 0.0, gds = 1e-6;
                    if (vgs > vp) {
                        double norm = 1.0 - vgs / vp;
                        double vov = vgs - vp;
                        if (vds < vov) {
                            double beta = idss / (vp * vp);
                            id = beta * (2.0 * vov * vds - vds * vds);
                            gds = std::max(1e-5, 2.0 * beta * (vov - vds));
                            gm = 2.0 * beta * vds;
                        } else {
                            id = idss * norm * norm * (1.0 + 0.01 * vds);
                            gds = std::max(1e-5, 0.01 * idss * norm * norm);
                            gm = -2.0 * idss * norm / vp;
                        }
                    }
                    double iEq = id - gds * vds - gm * vgs;
                    stampG(A, n2, n3, gds);
                    if (n2 > 0 && n1 > 0) A[n2 - 1][n1 - 1] += gm;
                    if (n2 > 0 && n3 > 0) A[n2 - 1][n3 - 1] -= gm;
                    if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] -= gm;
                    if (n3 > 0 && n3 > 0) A[n3 - 1][n3 - 1] += gm;
                    stampI(rhs, n2, n3, iEq);
                    // Gate-Source junction diode
                    stampDiodePair(A, rhs, n1, n3, vgs, 1e-13, 1.2, 0.85, 0.0);
                    break;
                }
                case ElementType::IGBT: {
                    // n1=G, n2=C, n3=E
                    double vge = getV(n1) - getV(n3);
                    double vce = getV(n2) - getV(n3);
                    double vth = el.primaryValue;
                    double vsat = el.secondaryValue;
                    double gateFactor = 0.5 * (1.0 + std::tanh((vge - vth) / 0.5));
                    double gOn = 1e-6 + gateFactor * 5.0; // Up to 0.2 Ohm on-state
                    double vEff = std::max(0.0, vce - vsat);
                    double ic = (vce > vsat) ? (gOn * vEff) : (1e-6 * vce);
                    double gce = (vce > vsat) ? gOn : 1e-6;
                    double dGate = 0.5 * (1.0 - std::pow(std::tanh((vge - vth) / 0.5), 2.0)) / 0.5;
                    double gm = (vce > vsat) ? (5.0 * dGate * vEff) : 0.0;
                    double iEq = ic - gce * vce - gm * vge;
                    stampG(A, n2, n3, gce);
                    if (n2 > 0 && n1 > 0) A[n2 - 1][n1 - 1] += gm;
                    if (n2 > 0 && n3 > 0) A[n2 - 1][n3 - 1] -= gm;
                    if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] -= gm;
                    if (n3 > 0 && n3 > 0) A[n3 - 1][n3 - 1] += gm;
                    stampI(rhs, n2, n3, iEq);
                    // Anti-parallel freewheeling diode E->C
                    stampDiodePair(A, rhs, n3, n2, -vce, 1e-12, 1.3, 1.0, 0.0);
                    break;
                }
                case ElementType::SCR: {
                    // n1=A, n2=K, n3=G
                    stampDiodePair(A, rhs, n3, n2, getV(n3) - getV(n2), 1e-12, 1.2, 0.9, 0.0);
                    if (el.latchedOn) {
                        double vak = getV(n1) - getV(n2);
                        double gOn = (vak > 0.7) ? 2.0 : 1e-6;
                        double iOn = (vak > 0.7) ? gOn * (vak - 0.7) : 1e-6 * vak;
                        stampG(A, n1, n2, gOn);
                        stampI(rhs, n1, n2, iOn - gOn * vak);
                    } else {
                        stampG(A, n1, n2, 1e-7);
                    }
                    break;
                }
                case ElementType::TRIAC: {
                    // n1=MT1, n2=MT2, n3=G
                    stampG(A, n3, n1, 1.0 / 100.0); // Gate trigger input resistance
                    double gMain = el.latchedOn ? 2.0 : 1e-7;
                    stampG(A, n1, n2, gMain);
                    break;
                }
                case ElementType::DIAC: {
                    double vd = getV(n1) - getV(n2);
                    double vbo = el.primaryValue;
                    double g = (std::abs(vd) >= vbo) ? 0.5 : 1e-7;
                    stampG(A, n1, n2, g);
                    break;
                }
                case ElementType::OPTOCOUPLER: {
                    // nodes: 0=A, 1=K, 2=C, 3=E
                    int nC = n3;
                    int nE = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    double vd = nexClamp(getV(n1) - getV(n2), -5.0, 1.5);
                    double is = 1e-14;
                    double nVt = 1.6 * VT;
                    double expTerm = std::exp(vd / nVt);
                    double iLed = is * (expTerm - 1.0);
                    double gLed = (is / nVt) * expTerm + 1e-9;
                    stampG(A, n1, n2, gLed);
                    stampI(rhs, n1, n2, iLed - gLed * vd);

                    // Coupled phototransistor
                    double vce = getV(nC) - getV(nE);
                    double sat = std::tanh(std::max(0.0, vce) / 0.2);
                    double ctr = el.primaryValue;
                    double ice = ctr * std::max(0.0, iLed) * sat;
                    double gmOpto = ctr * gLed * sat;
                    double gce = 1e-6 + (vce >= 0.0 ? (ctr * std::max(0.0, iLed) * (1.0 - sat * sat) / 0.2) : 0.0);
                    double iCeEq = ice - gce * vce - gmOpto * vd;
                    stampG(A, nC, nE, gce);
                    if (nC > 0 && n1 > 0) A[nC - 1][n1 - 1] += gmOpto;
                    if (nC > 0 && n2 > 0) A[nC - 1][n2 - 1] -= gmOpto;
                    if (nE > 0 && n1 > 0) A[nE - 1][n1 - 1] -= gmOpto;
                    if (nE > 0 && n2 > 0) A[nE - 1][n2 - 1] += gmOpto;
                    stampI(rhs, nC, nE, iCeEq);
                    break;
                }
                case ElementType::TL431: {
                    // nodes: 0=REF, 1=A, 2=K
                    double vRef = getV(n1) - getV(n2);
                    double vka = getV(n3) - getV(n2);
                    double vTarget = el.primaryValue; // 2.495V
                    double excess = vRef - vTarget;
                    double gShunt = (excess > 0.0 && vka > 1.8) ? 2.0 : 1e-5;
                    double iKa = (excess > 0.0 && vka > 1.8) ? (gShunt * excess * 50.0) : (1e-5 * vka);
                    double gm = (excess > 0.0 && vka > 1.8) ? (gShunt * 50.0) : 0.0;
                    stampG(A, n3, n2, 1e-4);
                    if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] += gm;
                    if (n3 > 0 && n2 > 0) A[n3 - 1][n2 - 1] -= gm;
                    if (n2 > 0 && n1 > 0) A[n2 - 1][n1 - 1] -= gm;
                    if (n2 > 0 && n2 > 0) A[n2 - 1][n2 - 1] += gm;
                    stampI(rhs, n3, n2, iKa - gm * vRef);
                    stampG(A, n1, n2, 1e-7); // High-Z REF input
                    break;
                }
                case ElementType::OPAMP:
                case ElementType::COMPARATOR: {
                    // n1=IN+, n2=IN-, n3=OUT, nodes[3]=V+, nodes[4]=V-
                    int nOut = n3;
                    int nVp = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    int nVm = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    double vRailP = (nVp > 0) ? getV(nVp) : 12.0;
                    double vRailM = (nVm > 0) ? getV(nVm) : 0.0;
                    if (vRailP < vRailM) std::swap(vRailP, vRailM);
                    if (vRailP - vRailM < 0.5) {
                        vRailP = 12.0;
                        vRailM = 0.0;
                    }
                    double vMid = 0.5 * (vRailP + vRailM);
                    double vHalf = std::max(0.25, 0.5 * (vRailP - vRailM) - 0.15);
                    double gain = el.primaryValue;
                    double vDiff = getV(n1) - getV(n2);
                    double arg = nexClamp(gain * vDiff / vHalf, -20.0, 20.0);
                    double th = std::tanh(arg);
                    double sech2 = 1.0 - th * th;
                    double vTarget = vMid + vHalf * th;
                    double aEff = gain * sech2;

                    if (el.type == ElementType::COMPARATOR) {
                        // LM393 open-collector pull-down to V-
                        double pullDown = 0.5 * (1.0 - th); // 1 when Vdiff < 0
                        double gPull = 1e-6 + pullDown * 0.2;
                        stampG(A, nOut, nVm, gPull);
                    } else {
                        double gOut = 1.0 / 50.0;
                        double gm = gOut * aEff;
                        if (nOut > 0) {
                            A[nOut - 1][nOut - 1] += gOut;
                            if (n1 > 0) A[nOut - 1][n1 - 1] -= gm;
                            if (n2 > 0) A[nOut - 1][n2 - 1] += gm;
                            rhs[nOut - 1] += gOut * (vTarget - aEff * vDiff);
                        }
                    }
                    stampG(A, n1, n2, 1e-7); // 10 MOhm differential input impedance
                    if (nVp > 0) stampG(A, nVp, nVm, 1e-4); // Quiescent supply current
                    break;
                }
                case ElementType::TRANSFORMER: {
                    int nPriP = n1;
                    int nPriM = n2;
                    int nSecP = n3;
                    int nSecM = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    double ratio = std::max(0.05, el.primaryValue); // N1 / N2
                    double gSec = 0.25; // 4 Ohm secondary winding ESR
                    double gm = gSec / ratio;
                    stampG(A, nPriP, nPriM, 1e-3);
                    stampG(A, nSecP, nSecM, gSec);
                    // Gentle 1 MOhm isolation reference prevents secondary floating rail jumps when bridge is OFF
                    if (nSecM > 0) A[nSecM - 1][nSecM - 1] += 1e-6;
                    if (nSecP > 0 && nPriP > 0) A[nSecP - 1][nPriP - 1] -= gm;
                    if (nSecP > 0 && nPriM > 0) A[nSecP - 1][nPriM - 1] += gm;
                    if (nSecM > 0 && nPriP > 0) A[nSecM - 1][nPriP - 1] += gm;
                    if (nSecM > 0 && nPriM > 0) A[nSecM - 1][nPriM - 1] -= gm;
                    break;
                }
                case ElementType::RELAY: {
                    double gCoil = 1.0 / 100.0;
                    stampG(A, n1, n2, gCoil);
                    bool closed = el.relayClosed;
                    int nNo = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                    int nNc = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    stampG(A, n3, nNo, closed ? 10.0 : 1e-9);
                    stampG(A, n3, nNc, closed ? 1e-9 : 10.0);
                    break;
                }
                case ElementType::REGULATOR: {
                    // n1=IN, n2=GND, n3=OUT (smooth C1 dropout transition prevents NR chatter)
                    double dropout = (el.secondaryValue > 0.1) ? el.secondaryValue : 1.5;
                    double vIn = getV(n1) - getV(n2);
                    double turnOn = 0.5 * (1.0 + std::tanh((vIn - dropout) * 3.0));
                    double vAvailable = std::max(0.0, vIn - dropout * 0.75);
                    double vOutTarget = turnOn * std::min(vAvailable, el.primaryValue);
                    stampG(A, n1, n2, 1e-3);
                    stampG(A, n3, n2, 20.0);
                    stampI(rhs, n2, n3, 20.0 * vOutTarget);
                    break;
                }
                case ElementType::REG_LM317: {
                    // n1=IN, n2=ADJ, n3=OUT => Vout = Vadj + 1.25V (clamped to Vin - 1.5V)
                    double vIn = getV(n1);
                    double vAdj = getV(n2);
                    double vDesired = vAdj + 1.25;
                    double vMax = std::max(0.0, vIn - 1.5);
                    double gOut = 20.0;
                    if (vIn > 2.5 && vDesired <= vMax) {
                        if (n3 > 0) {
                            A[n3 - 1][n3 - 1] += gOut;
                            if (n2 > 0) A[n3 - 1][n2 - 1] -= gOut;
                            rhs[n3 - 1] += gOut * 1.25;
                        }
                    } else {
                        double vTarget = (vIn > 2.0) ? vMax : 0.0;
                        stampG(A, n3, 0, gOut);
                        stampI(rhs, 0, n3, gOut * vTarget);
                    }
                    stampG(A, n1, 0, 1e-3);
                    stampI(rhs, 0, n2, 50e-6); // 50 uA ADJ bias current
                    break;
                }
                case ElementType::REG_NEG: {
                    // REG_7905: n1=GND, n2=IN, n3=OUT
                    double vIn = getV(n2) - getV(n1);
                    double vOutTarget = (vIn < -2.0) ? std::max(vIn + 1.5, -el.primaryValue) : 0.0;
                    stampG(A, n2, n1, 1e-3);
                    stampG(A, n3, n1, 20.0);
                    stampI(rhs, n1, n3, 20.0 * vOutTarget);
                    break;
                }
                case ElementType::REG_BUCK: {
                    // BUCK_LM2596: 0=VIN, 1=ON(active-low), 2=OUT, 3=FB, 4=GND
                    int nGnd = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    double vIn = getV(n1) - getV(nGnd);
                    double vOn = (n2 > 0) ? (getV(n2) - getV(nGnd)) : 0.0;
                    bool enabled = (vOn < 1.3);
                    double vTarget = (enabled && vIn > 3.5) ? std::min(vIn - 0.8, el.primaryValue) : 0.0;
                    stampG(A, n1, nGnd, 2e-3);
                    stampG(A, n3, nGnd, 20.0);
                    stampI(rhs, nGnd, n3, 20.0 * vTarget);
                    if (el.nodes.size() > 3) stampG(A, el.nodes[3], nGnd, 1e-6);
                    break;
                }
                case ElementType::REG_BOOST: {
                    // BOOST_MT3608: 0=VIN, 1=EN(active-high), 2=SW, 3=FB, 4=GND
                    int nGnd = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    double vIn = getV(n1) - getV(nGnd);
                    double vEn = (n2 > 0) ? (getV(n2) - getV(nGnd)) : vIn;
                    bool enabled = (vEn >= 1.2);
                    double vTarget = (enabled && vIn >= 2.0) ? std::max(vIn, el.primaryValue) : std::max(0.0, vIn - 0.3);
                    stampG(A, n1, nGnd, 5e-3);
                    stampG(A, n3, nGnd, 20.0);
                    stampI(rhs, nGnd, n3, 20.0 * vTarget);
                    if (el.nodes.size() > 3) stampG(A, el.nodes[3], nGnd, 1e-6);
                    break;
                }
                case ElementType::GATE_DRIVER: {
                    // IR2110 / L298N behavioral output stage
                    double vSupply = (el.nodes.size() > 0) ? getV(n1) : 12.0;
                    double vIn = (el.nodes.size() > 1) ? getV(n2) : 0.0;
                    double vOut = (vIn >= 2.0) ? std::max(0.0, vSupply - 0.5) : 0.1;
                    stampG(A, n3, 0, 0.2);
                    stampI(rhs, 0, n3, 0.2 * vOut);
                    break;
                }
                case ElementType::LOGIC_GATE: {
                    int gType = static_cast<int>(el.primaryValue);
                    double va = getV(n1);
                    double vb = (gType == 2) ? 0.0 : getV(n2);
                    // Smooth CMOS transfer prevents mid-NR chatter in feedback circuits
                    double la = 0.5 * (1.0 + std::tanh((va - 2.5) * 4.0));
                    double lb = 0.5 * (1.0 + std::tanh((vb - 2.5) * 4.0));
                    double lout = 0.0;
                    switch (gType) {
                        case 0: lout = la * lb; break;                         // AND
                        case 1: lout = la + lb - la * lb; break;               // OR
                        case 2: lout = 1.0 - la; break;                        // NOT
                        case 3: lout = 1.0 - la * lb; break;                   // NAND
                        case 4: lout = 1.0 - (la + lb - la * lb); break;       // NOR
                        default: lout = la + lb - 2.0 * la * lb; break;        // XOR
                    }
                    int nOut = (gType == 2) ? n2 : n3;
                    double vOut = 0.05 + 4.95 * nexClamp(lout, 0.0, 1.0);
                    double gOut = 1.0 / 50.0;
                    stampG(A, nOut, 0, gOut);
                    stampI(rhs, 0, nOut, gOut * vOut);
                    break;
                }
                case ElementType::IC_CMOS_COMB: {
                    int gType = static_cast<int>(el.primaryValue);
                    // Dual inverter (74HC04/14): [1A, 2A, 1Y, 2Y, VCC, GND]
                    // 2-input gate (74HC00/02/08/32/86): [1A, 1B, 1Y, VCC, GND]
                    if (gType == 2 && el.nodes.size() >= 6) {
                        int nVcc = el.nodes[4], nGnd = el.nodes[5];
                        double vcc = std::max(0.0, getV(nVcc) - getV(nGnd));
                        if (vcc < 1.5) vcc = 5.0; // Allow unpowered educational schematic fallback
                        double l1 = 1.0 - 0.5 * (1.0 + std::tanh((getV(el.nodes[0]) - getV(nGnd) - 0.5 * vcc) * 4.0));
                        double l2 = 1.0 - 0.5 * (1.0 + std::tanh((getV(el.nodes[1]) - getV(nGnd) - 0.5 * vcc) * 4.0));
                        stampG(A, el.nodes[2], nGnd, 0.02);
                        stampI(rhs, nGnd, el.nodes[2], 0.02 * (vcc * l1));
                        stampG(A, el.nodes[3], nGnd, 0.02);
                        stampI(rhs, nGnd, el.nodes[3], 0.02 * (vcc * l2));
                        stampG(A, nVcc, nGnd, 1e-4);
                    } else if (el.nodes.size() >= 5) {
                        int nVcc = el.nodes[3], nGnd = el.nodes[4];
                        double vcc = std::max(0.0, getV(nVcc) - getV(nGnd));
                        if (vcc < 1.5) vcc = 5.0;
                        double la = 0.5 * (1.0 + std::tanh((getV(n1) - getV(nGnd) - 0.5 * vcc) * 4.0));
                        double lb = 0.5 * (1.0 + std::tanh((getV(n2) - getV(nGnd) - 0.5 * vcc) * 4.0));
                        double lout = 0.0;
                        switch (gType) {
                            case 0: lout = la * lb; break;
                            case 1: lout = la + lb - la * lb; break;
                            case 3: lout = 1.0 - la * lb; break;
                            case 4: lout = 1.0 - (la + lb - la * lb); break;
                            default: lout = la + lb - 2.0 * la * lb; break;
                        }
                        stampG(A, n3, nGnd, 0.02);
                        stampI(rhs, nGnd, n3, 0.02 * (vcc * nexClamp(lout, 0.0, 1.0)));
                        stampG(A, nVcc, nGnd, 1e-4);
                    }
                    break;
                }
                case ElementType::IC_74HC74: {
                    // [D, CLK, CLR, Q, QN, VCC, GND]
                    if (el.nodes.size() >= 7) {
                        int nQ = el.nodes[3], nQn = el.nodes[4], nVcc = el.nodes[5], nGnd = el.nodes[6];
                        double vcc = std::max(0.0, getV(nVcc) - getV(nGnd));
                        if (vcc < 1.5) vcc = 5.0;
                        double vQ = el.latchedOn ? (vcc - 0.05) : 0.05;
                        double vQn = el.latchedOn ? 0.05 : (vcc - 0.05);
                        stampG(A, nQ, nGnd, 0.02);
                        stampI(rhs, nGnd, nQ, 0.02 * vQ);
                        stampG(A, nQn, nGnd, 0.02);
                        stampI(rhs, nGnd, nQn, 0.02 * vQn);
                        stampG(A, nVcc, nGnd, 1e-4);
                    }
                    break;
                }
                case ElementType::IC_74HC138: {
                    // [A, B, C, Y0, Y1, Y2, Y3, VCC, GND]
                    if (el.nodes.size() >= 9) {
                        int nVcc = el.nodes[7], nGnd = el.nodes[8];
                        double vcc = std::max(0.0, getV(nVcc) - getV(nGnd));
                        if (vcc < 1.5) vcc = 5.0;
                        double vth = 0.5 * vcc;
                        int sel = ((getV(el.nodes[0]) - getV(nGnd) >= vth) ? 1 : 0) |
                                  ((getV(el.nodes[1]) - getV(nGnd) >= vth) ? 2 : 0) |
                                  ((getV(el.nodes[2]) - getV(nGnd) >= vth) ? 4 : 0);
                        for (int k = 0; k < 4; ++k) {
                            double vY = (sel == k) ? 0.05 : (vcc - 0.05); // Active-LOW
                            stampG(A, el.nodes[3 + k], nGnd, 0.02);
                            stampI(rhs, nGnd, el.nodes[3 + k], 0.02 * vY);
                        }
                        stampG(A, nVcc, nGnd, 1e-4);
                    }
                    break;
                }
                case ElementType::IC_74HC595: {
                    // [DS, SHCP, STCP, Q0, Q1, Q2, Q7S, VCC, GND]
                    if (el.nodes.size() >= 9) {
                        int nVcc = el.nodes[7], nGnd = el.nodes[8];
                        double vcc = std::max(0.0, getV(nVcc) - getV(nGnd));
                        if (vcc < 1.5) vcc = 5.0;
                        for (int b = 0; b < 3; ++b) {
                            double vOut = ((el.latchState >> b) & 1) ? (vcc - 0.05) : 0.05;
                            stampG(A, el.nodes[3 + b], nGnd, 0.02);
                            stampI(rhs, nGnd, el.nodes[3 + b], 0.02 * vOut);
                        }
                        double vQ7s = ((el.counterState >> 7) & 1) ? (vcc - 0.05) : 0.05;
                        stampG(A, el.nodes[6], nGnd, 0.02);
                        stampI(rhs, nGnd, el.nodes[6], 0.02 * vQ7s);
                        stampG(A, nVcc, nGnd, 1e-4);
                    }
                    break;
                }
                case ElementType::IC_CD4017: {
                    // [CLK, EN, RST, Q0, Q1, Q2, Q3, VCC, GND]
                    if (el.nodes.size() >= 9) {
                        int nVcc = el.nodes[7], nGnd = el.nodes[8];
                        double vcc = std::max(0.0, getV(nVcc) - getV(nGnd));
                        if (vcc < 1.5) vcc = 5.0;
                        for (int k = 0; k < 4; ++k) {
                            double vOut = (el.counterState == k) ? (vcc - 0.05) : 0.05;
                            stampG(A, el.nodes[3 + k], nGnd, 0.02);
                            stampI(rhs, nGnd, el.nodes[3 + k], 0.02 * vOut);
                        }
                        stampG(A, nVcc, nGnd, 1e-4);
                    }
                    break;
                }
                case ElementType::NE555: {
                    // [0=TRIG, 1=THRES, 2=DIS, 3=OUT, 4=CTRL, 5=VCC, 6=RST, 7=GND]
                    int nOut = (el.nodes.size() > 3) ? el.nodes[3] : n3;
                    int nVcc = (el.nodes.size() > 5) ? el.nodes[5] : 0;
                    int nGnd = (el.nodes.size() > 7) ? el.nodes[7] : 0;
                    double vGnd = getV(nGnd);
                    double vcc = (nVcc > 0) ? std::max(0.0, getV(nVcc) - vGnd) : 5.0;
                    // Use latched per-timestep state el.ne555High (ZERO mid-NR chatter!)
                    bool high = el.ne555High;
                    double vOut = high ? std::max(0.0, vcc - 1.2) : 0.1;
                    stampG(A, nOut, nGnd, 0.05);
                    stampI(rhs, nGnd, nOut, 0.05 * vOut);
                    if (!high) {
                        stampG(A, n3, nGnd, 1.0); // Discharge open-collector transistor ON
                    }
                    if (nVcc > 0) stampG(A, nVcc, nGnd, 1.0 / 15000.0); // Internal 5k+5k+5k divider
                    break;
                }
                case ElementType::MOTOR_DC: {
                    double ra = std::max(2.0, el.primaryValue);
                    double ga = 1.0 / ra;
                    double ke = 0.035;
                    double bemf = ke * el.motorOmega;
                    double iEq = -ga * bemf;
                    stampG(A, n1, n2, ga);
                    stampI(rhs, n1, n2, iEq);
                    break;
                }
                case ElementType::MOTOR_3PH: {
                    // [U, V, W] delta/star equivalent load
                    double g = 1.0 / std::max(2.0, el.primaryValue);
                    stampG(A, n1, n2, g);
                    stampG(A, n2, n3, g);
                    stampG(A, n3, n1, g);
                    break;
                }
                case ElementType::STEPPER_MOTOR: {
                    // [A+, A-, B+, B-] 2 bipolar stator windings
                    double gCoil = 1.0 / std::max(1.0, el.primaryValue);
                    stampG(A, n1, n2, gCoil);
                    if (el.nodes.size() >= 4) {
                        stampG(A, n3, el.nodes[3], gCoil);
                    }
                    break;
                }
                case ElementType::SERVO_MOTOR: {
                    // [PWM, VCC, GND]
                    stampG(A, n2, n3, 1.0 / 50.0); // 100 mA quiescent/servo load at 5V
                    stampG(A, n1, n3, 1e-5);       // 100k PWM input
                    break;
                }
                case ElementType::STEP_DRIVER: {
                    // [0=EN, 1=DIR, 2=STP, 3=VDD, 4=GND, 5=VM, 6=1A, 7=1B, 8=2A, 9=2B]
                    int nGnd = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                    int nVm = (el.nodes.size() > 5) ? el.nodes[5] : 0;
                    double vm = (nVm > 0) ? std::max(0.0, getV(nVm) - getV(nGnd)) : 0.0;
                    double vEn = (n1 > 0) ? (getV(n1) - getV(nGnd)) : 0.0;
                    bool enabled = (vm >= 4.0) && (vEn < 2.0); // Active-LOW EN
                    if (nVm > 0) stampG(A, nVm, nGnd, 1e-3);
                    if (el.nodes.size() >= 10) {
                        // Full-step 2-phase drive sequence (0..3)
                        int st = el.counterState & 3;
                        double vA = enabled ? ((st == 0 || st == 3) ? vm : 0.0) : 0.0;
                        double vAb = enabled ? ((st == 1 || st == 2) ? vm : 0.0) : 0.0;
                        double vB = enabled ? ((st == 0 || st == 1) ? vm : 0.0) : 0.0;
                        double vBb = enabled ? ((st == 2 || st == 3) ? vm : 0.0) : 0.0;
                        double gDrv = 0.5;
                        stampG(A, el.nodes[6], nGnd, gDrv); stampI(rhs, nGnd, el.nodes[6], gDrv * vA);
                        stampG(A, el.nodes[7], nGnd, gDrv); stampI(rhs, nGnd, el.nodes[7], gDrv * vAb);
                        stampG(A, el.nodes[8], nGnd, gDrv); stampI(rhs, nGnd, el.nodes[8], gDrv * vB);
                        stampG(A, el.nodes[9], nGnd, gDrv); stampI(rhs, nGnd, el.nodes[9], gDrv * vBb);
                    }
                    break;
                }
                case ElementType::VFD_INVERTER: {
                    // [0=DC+, 1=DC-, 2=FWD, 3=U, 4=V, 5=W, 6=GND]
                    int nGnd = (el.nodes.size() > 6) ? el.nodes[6] : 0;
                    double vBus = std::max(0.0, getV(n1) - getV(n2));
                    double vAmp = (vBus > 10.0) ? (vBus * 0.45) : 0.0;
                    double theta = 2.0 * M_PI * el.primaryValue * m_simTime;
                    if (el.nodes.size() >= 6) {
                        double gOut = 0.5;
                        double vu = vAmp * std::sin(theta);
                        double vv = vAmp * std::sin(theta - 2.0 * M_PI / 3.0);
                        double vw = vAmp * std::sin(theta + 2.0 * M_PI / 3.0);
                        stampG(A, el.nodes[3], nGnd, gOut); stampI(rhs, nGnd, el.nodes[3], gOut * vu);
                        stampG(A, el.nodes[4], nGnd, gOut); stampI(rhs, nGnd, el.nodes[4], gOut * vv);
                        stampG(A, el.nodes[5], nGnd, gOut); stampI(rhs, nGnd, el.nodes[5], gOut * vw);
                    }
                    stampG(A, n1, n2, 1e-4);
                    break;
                }
                case ElementType::BUZZER: {
                    double g = 1.0 / std::max(4.0, el.primaryValue);
                    stampG(A, n1, n2, g);
                    break;
                }
                case ElementType::SEG7_CC: {
                    // [A..G, COM] (8 pins)
                    int nCom = (el.nodes.size() > 7) ? el.nodes[7] : 0;
                    for (int s = 0; s < 7 && s < static_cast<int>(el.nodes.size()); ++s) {
                        double vd = getV(el.nodes[s]) - getV(nCom);
                        stampDiodePair(A, rhs, el.nodes[s], nCom, vd, 1e-17, 2.0, 2.2, 0.0);
                    }
                    break;
                }
                case ElementType::LCD_1602: {
                    // [VCC, GND, SDA, SCL, D4..D7]
                    stampG(A, n1, n2, 1.0 / 250.0); // ~20mA at 5V
                    break;
                }
                case ElementType::SENSOR_MQ2: {
                    // [VCC, GND, AO, DO]
                    double vcc = std::max(0.0, getV(n1) - getV(n2));
                    double ppm = el.primaryValue;
                    double vAo = vcc * nexClamp(ppm / 2000.0, 0.05, 0.95);
                    double vDo = (ppm >= 500.0) ? (vcc * 0.95) : 0.1;
                    stampG(A, n1, n2, 1.0 / 33.0); // Heater coil
                    if (el.nodes.size() >= 4) {
                        stampG(A, el.nodes[2], n2, 1e-3);
                        stampI(rhs, n2, el.nodes[2], 1e-3 * vAo);
                        stampG(A, el.nodes[3], n2, 0.01);
                        stampI(rhs, n2, el.nodes[3], 0.01 * vDo);
                    }
                    break;
                }
                case ElementType::SENSOR_DHT11: {
                    // [VCC, DATA, GND]
                    double vcc = std::max(0.0, getV(n1) - getV(n3));
                    stampG(A, n1, n3, 1.0 / 2500.0);
                    stampG(A, n2, n3, 1e-4);
                    stampI(rhs, n3, n2, 1e-4 * vcc); // Idle HIGH data line
                    break;
                }
                case ElementType::MCU: {
                    bool isAvr = (el.rawType == "ATMEGA328P" || el.rawType == "ATMEGA2560");
                    auto vmIt = m_mcuVms.find(el.id);
                    if (isAvr && vmIt != m_mcuVms.end() && vmIt->second.isLoaded()) {
                        const auto& vm = vmIt->second;
                        double gOut = 1.0 / 50.0;
                        if (el.rawType == "ATMEGA328P") {
                            // 0:IN, 1:RX, 2:TX, 3:PWM(PB1), 4:D13(PB5), 5:D2(PD2)
                            if (el.nodes.size() > 3 && vm.isPortBOutput(1)) {
                                stampG(A, el.nodes[3], 0, gOut);
                                stampI(rhs, 0, el.nodes[3], gOut * vm.getPortBVoltage(1));
                            }
                            if (el.nodes.size() > 4 && vm.isPortBOutput(5)) {
                                stampG(A, el.nodes[4], 0, gOut);
                                stampI(rhs, 0, el.nodes[4], gOut * vm.getPortBVoltage(5));
                            }
                            if (el.nodes.size() > 5 && vm.isPortDOutput(2)) {
                                stampG(A, el.nodes[5], 0, gOut);
                                stampI(rhs, 0, el.nodes[5], gOut * vm.getPortDVoltage(2));
                            }
                        } else {
                            // ATMEGA2560 QFP-16: index 12=D9(PB1), 13=D13(PB5), 4=D2(PD2)
                            if (el.nodes.size() > 12 && vm.isPortBOutput(1)) {
                                stampG(A, el.nodes[12], 0, gOut);
                                stampI(rhs, 0, el.nodes[12], gOut * vm.getPortBVoltage(1));
                            }
                            if (el.nodes.size() > 13 && vm.isPortBOutput(5)) {
                                stampG(A, el.nodes[13], 0, gOut);
                                stampI(rhs, 0, el.nodes[13], gOut * vm.getPortBVoltage(5));
                            }
                            if (el.nodes.size() > 4 && vm.isPortDOutput(2)) {
                                stampG(A, el.nodes[4], 0, gOut);
                                stampI(rhs, 0, el.nodes[4], gOut * vm.getPortDVoltage(2));
                            }
                        }
                    } else {
                        // Gentle quiescent rail load without perturbing signals
                        stampG(A, n1, 0, 1e-6);
                    }
                    break;
                }
                case ElementType::PROBE:
                case ElementType::PASSIVE_CONNECTOR: {
                    // Non-intrusive 10MOhm / 1GOhm pin anchor
                    for (int pn : el.nodes) {
                        if (pn > 0) A[pn - 1][pn - 1] += 1e-9;
                    }
                    break;
                }
                default: {
                    stampG(A, n1, n2, 1e-7);
                    break;
                }
            }
        }

        std::vector<double> nextSolution;
        if (!solveLinearSystem(A, rhs, nextSolution)) {
            m_lastError = "Singular matrix: check for floating nodes, missing GND, or shorted voltage sources";
            return false;
        }

        double maxDiff = 0.0;
        for (int i = 0; i < numNodes; ++i) {
            double diff = nextSolution[i] - currentSolution[i];
            if (iter >= 22 && std::abs(diff) > 1.0) {
                nextSolution[i] = currentSolution[i] + 0.5 * diff;
            }
            maxDiff = std::max(maxDiff, std::abs(nextSolution[i] - currentSolution[i]));
        }
        currentSolution = nextSolution;
        if (maxDiff < NR_TOLERANCE && !anyJunctionLimited && iter >= 1) {
            nrConverged = true;
            break;
        }
    }

    if (!nrConverged) {
        m_lastError = "Newton-Raphson did not converge within max iterations";
        return false;
    }

    for (int i = 1; i <= numNodes; ++i) {
        m_nodeVoltages[i] = currentSolution[i - 1];
    }
    m_vSourceCurrents.clear();
    for (int i = numNodes; i < dim; ++i) {
        m_vSourceCurrents.push_back(currentSolution[i]);
    }

    auto getSolvedV = [&](int nodeIdx) -> double {
        if (nodeIdx <= 0 || nodeIdx > numNodes) return 0.0;
        return m_nodeVoltages[nodeIdx];
    };

    for (auto& el : m_elements) {
        double v1 = getSolvedV(el.nodes[0]);
        double v2 = getSolvedV(el.nodes[1]);
        if (el.type == ElementType::CAPACITOR) {
            el.prevVoltage1 = v1 - v2;
        } else if (el.type == ElementType::CAPACITOR_POL) {
            double vc = v1 - v2;
            el.prevVoltage1 = vc;
            if (vc < -1.0 || vc > el.secondaryValue * 1.25) {
                el.blown = true;
            }
        } else if (el.type == ElementType::CRYSTAL) {
            el.prevVoltage1 = v1 - v2;
        } else if (el.type == ElementType::INDUCTOR) {
            el.prevCurrent += ((v1 - v2) / std::max(1e-9, el.primaryValue)) * dt;
        } else if (el.type == ElementType::DIODE || el.type == ElementType::LED || el.type == ElementType::ZENER) {
            el.prevVoltage1 = v1 - v2;
        } else if (el.type == ElementType::BJT_NPN || el.type == ElementType::BJT_PNP) {
            double sign = (el.type == ElementType::BJT_NPN) ? 1.0 : -1.0;
            el.prevVoltage1 = sign * (v1 - getSolvedV(el.nodes[2]));
        } else if (el.type == ElementType::FUSE || el.type == ElementType::PTC_POLYFUSE) {
            double r = el.blown ? (el.type == ElementType::FUSE ? 1e9 : 5000.0) : std::max(0.02, el.primaryValue);
            double iNow = std::abs((v1 - v2) / r);
            if (!el.blown && iNow > el.secondaryValue * 1.15) {
                el.blown = true;
            } else if (el.type == ElementType::PTC_POLYFUSE && el.blown && iNow < el.secondaryValue * 0.25) {
                el.blown = false; // Self-resetting PTC
            }
        } else if (el.type == ElementType::RELAY) {
            double vCoil = std::abs(v1 - v2);
            if (!el.relayClosed && vCoil >= el.primaryValue * 0.7) el.relayClosed = true;
            else if (el.relayClosed && vCoil < el.primaryValue * 0.35) el.relayClosed = false;
        } else if (el.type == ElementType::NE555) {
            int nCtrl = (el.nodes.size() > 4) ? el.nodes[4] : 0;
            int nVcc = (el.nodes.size() > 5) ? el.nodes[5] : 0;
            int nRst = (el.nodes.size() > 6) ? el.nodes[6] : 0;
            int nGnd = (el.nodes.size() > 7) ? el.nodes[7] : 0;
            double vGnd = getSolvedV(nGnd);
            double vcc = (nVcc > 0) ? std::max(0.0, getSolvedV(nVcc) - vGnd) : 5.0;
            bool resetActive = (nRst > 0) && ((getSolvedV(nRst) - vGnd) < 0.7);
            double vUpper = (nCtrl > 0 && getSolvedV(nCtrl) > vGnd + 0.5) ? (getSolvedV(nCtrl) - vGnd) : ((2.0 * vcc) / 3.0);
            double vLower = 0.5 * vUpper;
            double vTrig = v1 - vGnd;
            double vThres = v2 - vGnd;
            if (resetActive) {
                el.ne555High = false;
            } else if (vTrig < vLower) {
                el.ne555High = true;
            } else if (vThres > vUpper) {
                el.ne555High = false;
            }
        } else if (el.type == ElementType::SCR) {
            double vak = v1 - v2;
            double vgk = getSolvedV(el.nodes[2]) - v2;
            if (!el.latchedOn && vgk > el.primaryValue && vak > 0.7) el.latchedOn = true;
            else if (el.latchedOn && vak <= 0.7) el.latchedOn = false;
        } else if (el.type == ElementType::TRIAC) {
            double vmt = std::abs(v1 - v2);
            double vg = std::abs(getSolvedV(el.nodes[2]) - v1);
            if (!el.latchedOn && vg > el.primaryValue && vmt > 0.8) el.latchedOn = true;
            else if (el.latchedOn && vmt < 0.4) el.latchedOn = false;
        } else if (el.type == ElementType::IC_74HC74 && el.nodes.size() >= 7) {
            double vGnd = getSolvedV(el.nodes[6]);
            double vVcc = std::max(1.5, getSolvedV(el.nodes[5]) - vGnd);
            bool clrLow = (el.nodes[2] > 0) && ((getSolvedV(el.nodes[2]) - vGnd) < 0.3 * vVcc);
            bool clkHigh = (getSolvedV(el.nodes[1]) - vGnd) >= 0.5 * vVcc;
            if (clrLow) {
                el.latchedOn = false;
            } else if (clkHigh && !el.prevClk) {
                el.latchedOn = (getSolvedV(el.nodes[0]) - vGnd) >= 0.5 * vVcc;
            }
            el.prevClk = clkHigh;
        } else if (el.type == ElementType::IC_74HC595 && el.nodes.size() >= 9) {
            double vGnd = getSolvedV(el.nodes[8]);
            double vVcc = std::max(1.5, getSolvedV(el.nodes[7]) - vGnd);
            bool shcpHigh = (getSolvedV(el.nodes[1]) - vGnd) >= 0.5 * vVcc;
            bool stcpHigh = (getSolvedV(el.nodes[2]) - vGnd) >= 0.5 * vVcc;
            if (shcpHigh && !el.prevClk) {
                int bit = ((getSolvedV(el.nodes[0]) - vGnd) >= 0.5 * vVcc) ? 1 : 0;
                el.counterState = ((el.counterState << 1) | bit) & 0xFF;
            }
            if (stcpHigh && !el.prevStcp) {
                el.latchState = el.counterState;
            }
            el.prevClk = shcpHigh;
            el.prevStcp = stcpHigh;
        } else if (el.type == ElementType::IC_CD4017 && el.nodes.size() >= 9) {
            double vGnd = getSolvedV(el.nodes[8]);
            double vVcc = std::max(1.5, getSolvedV(el.nodes[7]) - vGnd);
            bool rstHigh = (getSolvedV(el.nodes[2]) - vGnd) >= 0.5 * vVcc;
            bool enLow = (el.nodes[1] == 0) || ((getSolvedV(el.nodes[1]) - vGnd) < 0.5 * vVcc);
            bool clkHigh = (getSolvedV(el.nodes[0]) - vGnd) >= 0.5 * vVcc;
            if (rstHigh) {
                el.counterState = 0;
            } else if (enLow && clkHigh && !el.prevClk) {
                el.counterState = (el.counterState + 1) % 10;
            }
            el.prevClk = clkHigh;
        } else if (el.type == ElementType::STEP_DRIVER && el.nodes.size() >= 6) {
            double vGnd = getSolvedV(el.nodes[4]);
            bool stpHigh = (getSolvedV(el.nodes[2]) - vGnd) >= 2.0;
            bool dirFwd = (getSolvedV(el.nodes[1]) - vGnd) >= 2.0;
            if (stpHigh && !el.prevClk) {
                el.counterState = (el.counterState + (dirFwd ? 1 : 3)) & 3;
            }
            el.prevClk = stpHigh;
        }
    }

    m_lastError.clear();
    return true;
}

void SpiceEngine::updateTelemetry(double dt) {
    if (dt <= 0.0) dt = 0.001;

    auto getV = [&](int nodeIdx) -> double {
        if (nodeIdx <= 0 || nodeIdx >= static_cast<int>(m_nodeVoltages.size())) return 0.0;
        return m_nodeVoltages[nodeIdx];
    };

    int vSrcIdx = 0;
    for (auto& el : m_elements) {
        int n1 = el.nodes[0];
        int n2 = el.nodes[1];
        int n3 = el.nodes[2];

        double v1 = getV(n1);
        double v2 = getV(n2);
        double v3 = getV(n3);

        ComponentTelemetry tel;
        tel.id = el.id;
        tel.type = el.rawType;

        switch (el.type) {
            case ElementType::RESISTOR:
            case ElementType::SWITCH_SPST: {
                double vr = v1 - v2;
                double r = (el.type == ElementType::SWITCH_SPST)
                           ? ((el.primaryValue >= 0.5) ? 0.1 : 1e9)
                           : std::max(0.005, el.primaryValue);
                double ir = vr / r;
                double pr = std::abs(vr * ir);
                tel.status = (pr > 0.5 && el.rawType == "RES") ? "OVERHEAT" : "NOMINAL";
                tel.values["VR(V)"] = std::abs(vr);
                tel.values["IR(mA)"] = ir * 1000.0;
                tel.values["P(mW)"] = pr * 1000.0;
                tel.values["R(Ω)"] = r;
                break;
            }
            case ElementType::FUSE:
            case ElementType::PTC_POLYFUSE: {
                double vr = v1 - v2;
                double r = el.blown ? (el.type == ElementType::FUSE ? 1e9 : 5000.0) : el.primaryValue;
                double ir = vr / r;
                tel.status = el.blown ? "BLOWN" : "INTACT";
                tel.values["I(A)"] = std::abs(ir);
                tel.values["I_rated(A)"] = el.secondaryValue;
                break;
            }
            case ElementType::VARISTOR:
            case ElementType::TVS_DIODE: {
                double vd = std::abs(v1 - v2);
                tel.status = (vd > el.primaryValue) ? "CLAMPING" : "STANDBY";
                tel.values["V(V)"] = vd;
                tel.values["Vclamp(V)"] = el.primaryValue;
                break;
            }
            case ElementType::SWITCH_SPDT:
            case ElementType::SWITCH_DPDT: {
                bool toNo = (el.primaryValue >= 0.5);
                tel.status = toNo ? "POS_NO" : "POS_NC";
                tel.values["Vcom(V)"] = v1;
                tel.values["Vno(V)"] = v2;
                tel.values["Vnc(V)"] = v3;
                break;
            }
            case ElementType::POTENTIOMETER: {
                double rTotal = std::max(1.0, el.primaryValue);
                double ratio = nexClamp(el.secondaryValue, 0.01, 0.99);
                double i1 = (v1 - v2) / (rTotal * ratio);
                tel.status = "NOMINAL";
                tel.values["Vw(V)"] = v2;
                tel.values["V1-2(V)"] = v1 - v3;
                tel.values["I(mA)"] = i1 * 1000.0;
                tel.values["Wiper(%)"] = ratio * 100.0;
                break;
            }
            case ElementType::CAPACITOR:
            case ElementType::CAPACITOR_POL: {
                double vc = v1 - v2;
                double energyUj = 0.5 * el.primaryValue * vc * vc * 1e6;
                if (el.type == ElementType::CAPACITOR_POL && el.blown) {
                    tel.status = "BLOWN";
                } else {
                    tel.status = (std::abs(vc) > 0.05) ? "CHARGED" : "DISCHARGED";
                }
                tel.values["Vc(V)"] = vc;
                tel.values["E(µJ)"] = energyUj;
                tel.values["C(µF)"] = el.primaryValue * 1e6;
                if (el.type == ElementType::CAPACITOR_POL) {
                    tel.values["Vmax(V)"] = el.secondaryValue;
                }
                break;
            }
            case ElementType::INDUCTOR: {
                double vl = v1 - v2;
                tel.status = (std::abs(el.prevCurrent) > 1e-4) ? "ENERGIZED" : "IDLE";
                tel.values["VL(V)"] = vl;
                tel.values["IL(mA)"] = el.prevCurrent * 1000.0;
                tel.values["L(µH)"] = el.primaryValue * 1e6;
                break;
            }
            case ElementType::CRYSTAL: {
                tel.status = "RESONATING";
                tel.values["Freq(MHz)"] = el.primaryValue / 1e6;
                tel.values["Vpp(V)"] = std::abs(v1 - v2);
                break;
            }
            case ElementType::BJT_NPN:
            case ElementType::BJT_PNP: {
                double sign = (el.type == ElementType::BJT_NPN) ? 1.0 : -1.0;
                double vbe = sign * (v1 - v3);
                double vce = sign * (v2 - v3);
                double beta = std::max(20.0, el.primaryValue);
                double is = std::max(1e-15, el.secondaryValue);
                double nVt = 1.15 * VT;
                double ib = (is / beta) * (std::exp(nexClamp(vbe, -2.0, 0.88) / nVt) - 1.0);
                double ic = beta * ib * std::tanh(std::max(0.0, vce) / 0.15);
                if (vbe < 0.5) tel.status = "CUTOFF";
                else if (vce < 0.35) tel.status = "SATURATION";
                else tel.status = "ACTIVE";
                tel.values["Vbe(V)"] = vbe;
                tel.values["Vce(V)"] = vce;
                tel.values["Ib(mA)"] = ib * 1000.0;
                tel.values["Ic(mA)"] = ic * 1000.0;
                tel.values["Pd(mW)"] = std::abs(vce * ic + vbe * ib) * 1000.0;
                break;
            }
            case ElementType::MOSFET_N:
            case ElementType::MOSFET_P: {
                double sign = (el.type == ElementType::MOSFET_N) ? 1.0 : -1.0;
                double vgs = sign * (v1 - v3);
                double vds = sign * (v2 - v3);
                double vth = el.primaryValue;
                double kp = el.secondaryValue;
                double id = 0.0;
                if (vgs > vth && vds >= 0.0) {
                    double vov = vgs - vth;
                    id = (vds < vov) ? kp * (vov * vds - 0.5 * vds * vds)
                                     : 0.5 * kp * vov * vov * (1.0 + 0.02 * vds);
                }
                tel.status = (vgs > vth) ? ((vds < vgs - vth) ? "OHMIC_ON" : "SATURATION") : "CUTOFF";
                tel.values["Vgs(V)"] = vgs;
                tel.values["Vds(V)"] = vds;
                tel.values["Id(A)"] = id;
                break;
            }
            case ElementType::JFET_N: {
                double vgs = v1 - v3;
                double vds = v2 - v3;
                tel.status = (vgs > el.primaryValue) ? "CONDUCTING" : "PINCH_OFF";
                tel.values["Vgs(V)"] = vgs;
                tel.values["Vds(V)"] = vds;
                break;
            }
            case ElementType::IGBT: {
                double vge = v1 - v3;
                double vce = v2 - v3;
                tel.status = (vge > el.primaryValue) ? "ON" : "OFF";
                tel.values["Vge(V)"] = vge;
                tel.values["Vce(V)"] = vce;
                break;
            }
            case ElementType::SCR:
            case ElementType::TRIAC: {
                tel.status = el.latchedOn ? "LATCHED_ON" : "BLOCKING";
                tel.values["Vmain(V)"] = v1 - v2;
                tel.values["Vgate(V)"] = v3;
                break;
            }
            case ElementType::DIAC: {
                double vd = std::abs(v1 - v2);
                tel.status = (vd >= el.primaryValue) ? "TRIGGERED" : "BLOCKING";
                tel.values["V(V)"] = vd;
                break;
            }
            case ElementType::OPTOCOUPLER: {
                double vd = v1 - v2;
                int nE = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                double vce = v3 - getV(nE);
                tel.status = (vd > 0.9) ? "COUPLED_ON" : "ISOLATED_OFF";
                tel.values["Vled(V)"] = vd;
                tel.values["Vce(V)"] = vce;
                break;
            }
            case ElementType::TL431: {
                double vref = v1 - v2;
                double vka = v3 - v2;
                tel.status = (vref >= 2.45) ? "REGULATING" : "OFF";
                tel.values["Vref(V)"] = vref;
                tel.values["Vka(V)"] = vka;
                break;
            }
            case ElementType::DIODE:
            case ElementType::LED:
            case ElementType::ZENER: {
                double vd = v1 - v2;
                double is = (el.type == ElementType::LED) ? 1e-18 : ((el.type == ElementType::ZENER) ? 1e-12 : el.primaryValue);
                double nVt = el.secondaryValue * VT;
                double id = is * (std::exp(nexClamp(vd, -5.0, (el.type == ElementType::LED) ? 2.6 : 1.1) / nVt) - 1.0);
                if (el.type == ElementType::ZENER && vd < -el.primaryValue) {
                    id -= 0.5 * (-vd - el.primaryValue);
                }
                tel.status = (el.type == ElementType::LED && id > 0.035) ? "OVERCURRENT" : ((std::abs(id) > 1e-4) ? "ON" : "OFF");
                tel.values["VF(V)"] = vd;
                tel.values["IF(mA)"] = id * 1000.0;
                tel.values["Pd(mW)"] = std::abs(vd * id) * 1000.0;
                break;
            }
            case ElementType::LED_RGB: {
                int nCom = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                double vc = getV(nCom);
                double vr = v1 - vc, vg = v2 - vc, vb = v3 - vc;
                tel.status = (vr > 1.5 || vg > 1.8 || vb > 2.2) ? "LIT" : "OFF";
                tel.values["VR(V)"] = vr;
                tel.values["VG(V)"] = vg;
                tel.values["VB(V)"] = vb;
                break;
            }
            case ElementType::MOTOR_DC: {
                double vdc = v1 - v2;
                double ra = std::max(2.0, el.primaryValue);
                double ke = 0.035;
                double kt = 0.035;
                double inertiaJ = 0.00025;
                double dampingB = 0.00018;

                double bemf = ke * el.motorOmega;
                double ia = (vdc - bemf) / ra;
                double torque = kt * ia;
                double dOmega = (torque - dampingB * el.motorOmega) / inertiaJ;
                if (m_converged) {
                    el.motorOmega += dOmega * dt;
                }

                double rpm = (el.motorOmega * 60.0) / (2.0 * M_PI);
                tel.status = (std::abs(rpm) < 1.0) ? "STOPPED" : ((rpm >= 0) ? "CW_RUN" : "CCW_RUN");
                tel.values["Vdc(V)"] = vdc;
                tel.values["Idc(mA)"] = ia * 1000.0;
                tel.values["RPM"] = std::abs(rpm);
                tel.values["Torque(Nm)"] = std::abs(torque);
                break;
            }
            case ElementType::MOTOR_3PH: {
                double vll = std::sqrt(((v1 - v2)*(v1 - v2) + (v2 - v3)*(v2 - v3) + (v3 - v1)*(v3 - v1)) / 3.0);
                double rpm = (vll > 5.0) ? el.secondaryValue * std::min(1.0, vll / 150.0) : 0.0;
                tel.status = (rpm > 5.0) ? "3PH_RUN" : "STOPPED";
                tel.values["Vrms(V)"] = vll;
                tel.values["RPM"] = rpm;
                break;
            }
            case ElementType::STEPPER_MOTOR: {
                double va = v1 - v2;
                double vb = (el.nodes.size() >= 4) ? (v3 - getV(el.nodes[3])) : 0.0;
                bool energized = (std::abs(va) > 1.0 || std::abs(vb) > 1.0);
                if (energized && m_converged) {
                    el.phaseAngle = std::fmod(el.phaseAngle + el.secondaryValue, 360.0);
                }
                tel.status = energized ? "STEPPING" : "IDLE";
                tel.values["VA(V)"] = va;
                tel.values["VB(V)"] = vb;
                tel.values["Angle(deg)"] = el.phaseAngle;
                break;
            }
            case ElementType::SERVO_MOTOR: {
                double vcc = v2 - v3;
                double vpwm = v1 - v3;
                if (vcc >= 3.5) {
                    el.phaseAngle = nexClamp((vpwm / std::max(3.3, vcc)) * 180.0, 0.0, 180.0);
                }
                tel.status = (vcc >= 3.5) ? "ACTIVE" : "NO_POWER";
                tel.values["Vcc(V)"] = vcc;
                tel.values["Angle(deg)"] = el.phaseAngle;
                break;
            }
            case ElementType::STEP_DRIVER: {
                int nGnd = (el.nodes.size() > 4) ? el.nodes[4] : 0;
                int nVm = (el.nodes.size() > 5) ? el.nodes[5] : 0;
                double vm = (nVm > 0) ? (getV(nVm) - getV(nGnd)) : 0.0;
                tel.status = (vm >= 4.0) ? "DRIVING" : "UNDER_VOLTAGE";
                tel.values["VM(V)"] = vm;
                tel.values["StepIdx"] = static_cast<double>(el.counterState);
                break;
            }
            case ElementType::VFD_INVERTER: {
                double vbus = v1 - v2;
                tel.status = (vbus > 10.0) ? "INVERTING" : "STANDBY";
                tel.values["Vbus(V)"] = vbus;
                tel.values["Freq(Hz)"] = el.primaryValue;
                break;
            }
            case ElementType::BUZZER: {
                double vb = std::abs(v1 - v2);
                double ib = vb / std::max(4.0, el.primaryValue);
                tel.status = (vb >= 0.6 * el.secondaryValue) ? "SOUNDING" : "SILENT";
                tel.values["V(V)"] = vb;
                tel.values["I(mA)"] = ib * 1000.0;
                break;
            }
            case ElementType::VOLTAGE_DC:
            case ElementType::VOLTAGE_AC:
            case ElementType::VOLTAGE_PULSE: {
                double iSrc = (vSrcIdx < static_cast<int>(m_vSourceCurrents.size()))
                              ? -m_vSourceCurrents[vSrcIdx] : 0.0;
                vSrcIdx++;
                int posNode = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? n1 : n2;
                int negNode = (el.rawType == "VCC" || el.rawType == "VCLOCK") ? 0 : n1;
                tel.status = m_converged ? "SUPPLY_OK" : "ERROR";
                tel.values["Vout(V)"] = getV(posNode) - getV(negNode);
                tel.values["Iout(mA)"] = iSrc * 1000.0;
                if (el.type == ElementType::VOLTAGE_AC || el.type == ElementType::VOLTAGE_PULSE) {
                    tel.values["Freq(Hz)"] = el.secondaryValue;
                }
                break;
            }
            case ElementType::CURRENT_DC: {
                tel.status = "SOURCE_OK";
                tel.values["I(mA)"] = el.primaryValue * 1000.0;
                tel.values["V(V)"] = v2 - v1;
                break;
            }
            case ElementType::OPAMP:
            case ElementType::COMPARATOR: {
                tel.status = (el.type == ElementType::COMPARATOR) ? ((v1 >= v2) ? "COMP_HIGH" : "COMP_LOW") : "LINEAR_AMP";
                tel.values["V+(V)"] = v1;
                tel.values["V-(V)"] = v2;
                tel.values["Vout(V)"] = v3;
                break;
            }
            case ElementType::NE555: {
                int nOut = (el.nodes.size() > 3) ? el.nodes[3] : n3;
                tel.status = el.ne555High ? "OUT_HIGH" : "OUT_LOW";
                tel.values["TRIG(V)"] = v1;
                tel.values["THRES(V)"] = v2;
                tel.values["Vout(V)"] = getV(nOut);
                break;
            }
            case ElementType::LOGIC_GATE: {
                int nOut = (static_cast<int>(el.primaryValue) == 2) ? n2 : n3;
                double vOut = getV(nOut);
                tel.status = (vOut >= 2.5) ? "LOGIC_1" : "LOGIC_0";
                tel.values["VinA(V)"] = v1;
                tel.values["Vout(V)"] = vOut;
                break;
            }
            case ElementType::IC_CMOS_COMB: {
                double vOut = getV(n3);
                tel.status = (vOut >= 2.5) ? "CMOS_HIGH" : "CMOS_LOW";
                tel.values["Vout(V)"] = vOut;
                break;
            }
            case ElementType::IC_74HC74: {
                tel.status = el.latchedOn ? "Q_HIGH" : "Q_LOW";
                tel.values["Q(V)"] = (el.nodes.size() > 3) ? getV(el.nodes[3]) : 0.0;
                break;
            }
            case ElementType::IC_74HC138:
            case ElementType::IC_74HC595:
            case ElementType::IC_CD4017: {
                tel.status = "ACTIVE";
                tel.values["State"] = static_cast<double>(el.counterState);
                break;
            }
            case ElementType::SEG7_CC: {
                int nCom = (el.nodes.size() > 7) ? el.nodes[7] : 0;
                double vc = getV(nCom);
                int mask = 0;
                for (int s = 0; s < 7 && s < static_cast<int>(el.nodes.size()); ++s) {
                    if (getV(el.nodes[s]) - vc > 1.5) mask |= (1 << s);
                }
                tel.status = (mask > 0) ? "LIT" : "DARK";
                tel.values["SegMask"] = static_cast<double>(mask);
                break;
            }
            case ElementType::LCD_1602: {
                double vcc = v1 - v2;
                tel.status = (vcc >= 4.0) ? "POWERED" : "OFF";
                tel.values["Vcc(V)"] = vcc;
                break;
            }
            case ElementType::SENSOR_MQ2: {
                tel.status = (el.primaryValue >= 500.0) ? "GAS_ALERT" : "CLEAN";
                tel.values["Gas(ppm)"] = el.primaryValue;
                tel.values["AO(V)"] = (el.nodes.size() > 2) ? getV(el.nodes[2]) : 0.0;
                break;
            }
            case ElementType::SENSOR_DHT11: {
                tel.status = (v1 - v3 >= 3.0) ? "READY" : "OFF";
                tel.values["Temp(C)"] = el.primaryValue;
                tel.values["RH(%)"] = el.secondaryValue;
                break;
            }
            case ElementType::MCU: {
                bool isAvr = (el.rawType == "ATMEGA328P" || el.rawType == "ATMEGA2560");
                auto vmIt = m_mcuVms.find(el.id);
                if (isAvr && vmIt != m_mcuVms.end() && vmIt->second.isLoaded()) {
                    const auto& vm = vmIt->second;
                    tel.status = "HEX_RUNNING";
                    tel.values["PC"] = static_cast<double>(vm.getPc());
                    tel.values["PORTB"] = static_cast<double>(vm.getPortB());
                    tel.values["D13(V)"] = vm.getPortBVoltage(5);
                    tel.values["D9(V)"] = vm.getPortBVoltage(1);
                    tel.values["Cycles"] = static_cast<double>(vm.getCycleCount());
                } else {
                    tel.status = isAvr ? "NO_HEX" : "FIRMWARE_UNSUPPORTED";
                    tel.values["V1(V)"] = v1;
                    tel.values["V2(V)"] = v2;
                }
                break;
            }
            case ElementType::REGULATOR:
            case ElementType::REG_LM317:
            case ElementType::REG_NEG:
            case ElementType::REG_BUCK:
            case ElementType::REG_BOOST: {
                int nGnd = (el.type == ElementType::REG_BUCK || el.type == ElementType::REG_BOOST)
                           ? ((el.nodes.size() > 4) ? el.nodes[4] : 0)
                           : (el.type == ElementType::REG_LM317 ? 0 : (el.type == ElementType::REG_NEG ? n1 : n2));
                int nIn = (el.type == ElementType::REG_NEG) ? n2 : n1;
                double vIn = getV(nIn) - getV(nGnd);
                double vOut = v3 - getV(nGnd);
                tel.status = !m_converged ? "ERROR" : ((std::abs(vOut) > 0.5) ? "REG_OK" : "DROPOUT");
                tel.values["Vout(V)"] = vOut;
                tel.values["Vin(V)"] = vIn;
                break;
            }
            case ElementType::RELAY: {
                tel.status = el.relayClosed ? "ENERGIZED" : "IDLE";
                tel.values["Vcoil(V)"] = std::abs(v1 - v2);
                tel.values["Vcom(V)"] = v3;
                break;
            }
            case ElementType::TRANSFORMER: {
                int nSecM = (el.nodes.size() > 3) ? el.nodes[3] : 0;
                tel.status = "COUPLED";
                tel.values["Vpri(V)"] = v1 - v2;
                tel.values["Vsec(V)"] = v3 - getV(nSecM);
                tel.values["Ratio"] = el.primaryValue;
                break;
            }
            case ElementType::PROBE: {
                tel.status = "PROBING";
                tel.values["CH1(V)"] = v1;
                if (el.nodes.size() > 1) tel.values["CH2(V)"] = v2;
                if (el.nodes.size() > 2) tel.values["Vdiff(V)"] = v1 - v2;
                break;
            }
            default: {
                tel.status = m_converged ? "ACTIVE" : "ERROR";
                tel.values["V1(V)"] = v1;
                tel.values["V2(V)"] = v2;
                break;
            }
        }

        m_telemetryMap[el.id] = tel;
    }
}

bool SpiceEngine::loadMcuHex(const std::string& compId, const std::string& hexContent, std::string& outError) {
    std::lock_guard<std::mutex> lock(m_mutex);
    for (const auto& el : m_elements) {
        if (el.id == compId) {
            if (el.rawType != "ATMEGA328P" && el.rawType != "ATMEGA2560") {
                outError = "AVR .HEX firmware is only supported on ATmega328P / ATmega2560 (not " + el.rawType + ")";
                return false;
            }
            break;
        }
    }
    AvrVm& vm = m_mcuVms[compId];
    return vm.loadHex(hexContent, outError);
}

void SpiceEngine::step(double dt) {
    std::lock_guard<std::mutex> lock(m_mutex);
    if (!m_running) return;
    if (dt <= 0.0) dt = 0.001;

    // Determine adaptive sub-stepping so high-frequency AC/Pulse sources don't alias (e.g. 1kHz at dt=1ms)
    double maxFreq = 0.0;
    for (const auto& el : m_elements) {
        if (el.type == ElementType::VOLTAGE_AC || el.type == ElementType::VOLTAGE_PULSE) {
            maxFreq = std::max(maxFreq, el.secondaryValue);
        }
    }
    int subSteps = 1;
    if (maxFreq > 0.0 && maxFreq * dt >= 0.1) {
        subSteps = nexClamp(static_cast<int>(std::ceil(maxFreq * dt * 8.0)), 1, 16);
    }
    double subDt = dt / static_cast<double>(subSteps);

    for (int s = 0; s < subSteps; ++s) {
        // Step each AVR MCU according to its configured clock frequency (e.g. 16 MHz)
        for (const auto& el : m_elements) {
            if (el.type == ElementType::MCU && (el.rawType == "ATMEGA328P" || el.rawType == "ATMEGA2560")) {
                auto vmIt = m_mcuVms.find(el.id);
                if (vmIt != m_mcuVms.end() && vmIt->second.isLoaded()) {
                    double clkHz = (el.primaryValue >= 1e5) ? el.primaryValue : 16e6;
                    uint64_t cycles = static_cast<uint64_t>(nexClamp(subDt * clkHz, 100.0, 200000.0));
                    vmIt->second.stepCycles(cycles);
                }
            }
        }

        double prevTime = m_simTime;
        m_simTime += subDt;
        bool ok = solveMNA(subDt, false);
        if (!ok) {
            ok = solveMNA(subDt, true);
        }
        m_converged = ok;
        if (!ok) {
            m_simTime = prevTime; // Never advance sim clock on failed convergence
            updateTelemetry(subDt);
            return;
        }
        updateTelemetry(subDt);
    }
}

double SpiceEngine::getNodeVoltage(const std::string& nodeName) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_nodeMap.find(nodeName);
    if (it != m_nodeMap.end() && it->second < static_cast<int>(m_nodeVoltages.size())) {
        return m_nodeVoltages[it->second];
    }
    return 0.0;
}

ComponentTelemetry SpiceEngine::getTelemetry(const std::string& compId) const {
    std::lock_guard<std::mutex> lock(m_mutex);
    auto it = m_telemetryMap.find(compId);
    if (it != m_telemetryMap.end()) {
        return it->second;
    }
    ComponentTelemetry empty;
    empty.id = compId;
    empty.type = "UNKNOWN";
    empty.status = "NOT_FOUND";
    return empty;
}

std::vector<ComponentTelemetry> SpiceEngine::getAllTelemetry() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::vector<ComponentTelemetry> list;
    for (const auto& pair : m_telemetryMap) {
        list.push_back(pair.second);
    }
    return list;
}

std::vector<std::string> SpiceEngine::getUnsupportedElements() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_unsupportedElements;
}

bool SpiceEngine::isRunning() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_running;
}

void SpiceEngine::setRunning(bool run) {
    std::lock_guard<std::mutex> lock(m_mutex);
    m_running = run;
}

bool SpiceEngine::hasConverged() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_converged;
}

std::string SpiceEngine::getLastError() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_lastError;
}

double SpiceEngine::getSimTime() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    return m_simTime;
}

static void appendTelemetryJsonObject(std::ostringstream& oss, const ComponentTelemetry& tel) {
    oss << "{\"id\":\"" << escapeJsonStr(tel.id)
        << "\",\"type\":\"" << escapeJsonStr(tel.type)
        << "\",\"status\":\"" << escapeJsonStr(tel.status)
        << "\",\"values\":{";
    bool firstVal = true;
    for (const auto& vPair : tel.values) {
        if (!firstVal) oss << ",";
        double safeVal = std::isfinite(vPair.second) ? vPair.second : 0.0;
        oss << "\"" << escapeJsonStr(vPair.first) << "\":" << safeVal;
        firstVal = false;
    }
    oss << "}}";
}

std::string SpiceEngine::getComponentTelemetryJson(const std::string& compId) const {
    ComponentTelemetry tel = getTelemetry(compId);
    std::ostringstream oss;
    oss << std::fixed << std::setprecision(4);
    appendTelemetryJsonObject(oss, tel);
    return oss.str();
}

std::string SpiceEngine::getAllTelemetryJson() const {
    std::lock_guard<std::mutex> lock(m_mutex);
    std::ostringstream oss;
    oss << std::fixed << std::setprecision(4);
    oss << "[";
    bool firstComp = true;
    for (const auto& pair : m_telemetryMap) {
        if (!firstComp) oss << ",";
        appendTelemetryJsonObject(oss, pair.second);
        firstComp = false;
    }
    oss << "]";
    return oss.str();
}

} // namespace ped
