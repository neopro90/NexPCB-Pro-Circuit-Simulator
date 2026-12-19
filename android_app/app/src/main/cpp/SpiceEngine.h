#ifndef PED_SPICE_ENGINE_H
#define PED_SPICE_ENGINE_H

#include <vector>
#include <string>
#include <map>
#include <cmath>
#include <memory>
#include <mutex>
#include "NgSpiceBridge.h"
#include "AvrVm.h"

namespace ped {

enum class ElementType {
    RESISTOR,
    FUSE,
    PTC_POLYFUSE,
    VARISTOR,
    TVS_DIODE,
    CAPACITOR,
    CAPACITOR_POL,
    INDUCTOR,
    CRYSTAL,
    VOLTAGE_DC,
    VOLTAGE_AC,
    VOLTAGE_PULSE,
    CURRENT_DC,
    DIODE,
    LED,
    LED_RGB,
    ZENER,
    BJT_NPN,
    BJT_PNP,
    MOSFET_N,
    MOSFET_P,
    JFET_N,
    IGBT,
    SCR,
    TRIAC,
    DIAC,
    OPTOCOUPLER,
    TL431,
    MOTOR_DC,
    MOTOR_3PH,
    STEPPER_MOTOR,
    SERVO_MOTOR,
    STEP_DRIVER,
    VFD_INVERTER,
    TRANSFORMER,
    NE555,
    OPAMP,
    COMPARATOR,
    MCU,
    RELAY,
    POTENTIOMETER,
    SWITCH_SPST,
    SWITCH_SPDT,
    SWITCH_DPDT,
    BUZZER,
    REGULATOR,
    REG_LM317,
    REG_NEG,
    REG_BUCK,
    REG_BOOST,
    GATE_DRIVER,
    LOGIC_GATE,
    IC_CMOS_COMB,
    IC_74HC74,
    IC_74HC138,
    IC_74HC595,
    IC_CD4017,
    SEG7_CC,
    LCD_1602,
    SENSOR_MQ2,
    SENSOR_DHT11,
    PROBE,
    PASSIVE_CONNECTOR
};

struct CircuitElement {
    std::string id;
    std::string rawType;
    ElementType type;
    std::vector<int> nodes; // Node indices (0 = GND)
    double primaryValue = 0.0;    // R (Ohm), C (F), L (H), V (V), I (A), Gain, etc.
    double secondaryValue = 0.0;  // Freq (Hz), Beta, Vz, Duty, Wiper ratio, Vrated, etc.
    double tertiaryValue = 0.0;   // Extra param (e.g. switch closed=1/open=0, gate type)

    // Transient & Non-linear state variables
    double prevVoltage1 = 0.0; // V across pin 1-2 or Vbe / Vgs / Cap V
    double prevVoltage2 = 0.0; // Vbc / Vds / prevClk
    double nrLimV = 0.0;       // Per-iteration pnjlim limited junction voltage
    double prevCurrent = 0.0;  // Inductor current / Motor current / thermal I2t accumulator
    double motorOmega = 0.0;   // Angular velocity (rad/s) for motors
    double motorTorque = 0.0;  // Torque (Nm)
    double phaseAngle = 0.0;   // Stepper / Servo / VFD angle
    bool relayClosed = false;
    bool ne555High = false;
    bool latchedOn = false;    // SCR / TRIAC / 74HC74 Q / Fuse blown
    bool blown = false;        // Overvoltage / reverse polarity / blown fuse fault state
    int counterState = 0;      // 74HC595 shift reg / CD4017 decade / Stepper step index (0..3)
    int latchState = 0;        // 74HC595 output latch
    bool prevClk = false;      // Edge detector for clocked digital ICs & stepper
    bool prevStcp = false;     // Latch edge detector for 74HC595
};

struct ComponentTelemetry {
    std::string id;
    std::string type;
    std::map<std::string, double> values;
    std::string status;
};

class SpiceEngine {
public:
    SpiceEngine();
    ~SpiceEngine();

    void reset();
    void resetAll();
    bool loadNetlist(const std::string& netlistContent);
    void step(double dt);

    double getNodeVoltage(const std::string& nodeName) const;
    ComponentTelemetry getTelemetry(const std::string& compId) const;
    std::vector<ComponentTelemetry> getAllTelemetry() const;
    std::string getAllTelemetryJson() const;
    std::vector<std::string> getUnsupportedElements() const;
    bool isRunning() const;
    void setRunning(bool run);
    bool hasConverged() const;
    std::string getLastError() const;
    double getSimTime() const;
    std::string getComponentTelemetryJson(const std::string& compId) const;

    bool loadMcuHex(const std::string& compId, const std::string& hexContent, std::string& outError);
    bool isNgSpiceLoaded() const { return m_ngSpice.isAvailable(); }
    std::string getNgSpiceStatus() const { return m_ngSpice.getLastLog(); }

    // Exposed for unit testing
    static double parseEngineeringValueStatic(const std::string& valStr, double defaultVal);
    static double pnjlim(double vnew, double vold, double vt, double vcrit);

private:
    mutable std::mutex m_mutex;
    NgSpiceBridge m_ngSpice;
    std::map<std::string, AvrVm> m_mcuVms;
    bool m_running;
    bool m_converged;
    std::string m_lastError;
    double m_simTime;
    std::map<std::string, int> m_nodeMap;
    std::vector<double> m_nodeVoltages;
    std::vector<double> m_vSourceCurrents;
    std::vector<CircuitElement> m_elements;
    std::vector<std::string> m_unsupportedElements;
    std::map<std::string, ComponentTelemetry> m_telemetryMap;

    int getOrCreateNode(const std::string& nodeName);
    void resetUnlocked();
    double parseEngineeringValue(const std::string& valStr, double defaultVal) const;
    bool solveMNA(double dt, bool useDampedStart = false);
    bool solveLinearSystem(std::vector<std::vector<double>>& A, std::vector<double>& b, std::vector<double>& x) const;
    void updateTelemetry(double dt);
};

} // namespace ped

#endif // PED_SPICE_ENGINE_H
