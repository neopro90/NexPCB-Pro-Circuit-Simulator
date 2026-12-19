#include "../SpiceEngine.h"
#include "../AvrVm.h"
#include <iostream>
#include <cmath>
#include <cassert>
#include <string>
#include <vector>
#include <thread>

static int g_passed = 0;
static int g_failed = 0;

#define CHECK(cond, msg) do { \
    if (!(cond)) { \
        std::cerr << "[FAIL] " << __func__ << ": " << (msg) << " (line " << __LINE__ << ")\n"; \
        g_failed++; \
        return; \
    } \
} while (0)

#define CHECK_NEAR(actual, expected, tol, msg) do { \
    double _a = (actual); double _e = (expected); \
    if (!std::isfinite(_a) || std::abs(_a - _e) > (tol)) { \
        std::cerr << "[FAIL] " << __func__ << ": " << (msg) \
                  << " actual=" << _a << " expected=" << _e << " tol=" << (tol) \
                  << " (line " << __LINE__ << ")\n"; \
        g_failed++; \
        return; \
    } \
} while (0)

void testParseEngineeringValues() {
    using ped::SpiceEngine;
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("16MHz", 0), 16e6, 1.0, "16MHz must be 16e6");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("1MHz TTL", 0), 1e6, 1.0, "1MHz TTL must be 1e6");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("10MΩ", 0), 10e6, 1.0, "10MΩ must be 10e6");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("10MEG", 0), 10e6, 1.0, "10MEG must be 10e6");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("4.7kΩ", 0), 4700.0, 0.1, "4.7kΩ");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("100mA", 0), 0.1, 1e-6, "100mA");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("33µH", 0), 33e-6, 1e-10, "33uH");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("100nF", 0), 100e-9, 1e-13, "100nF");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("22pF", 0), 22e-12, 1e-16, "22pF");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("1F", 0), 1.0, 1e-6, "1F must be 1 Farad, not femto");
    CHECK_NEAR(SpiceEngine::parseEngineeringValueStatic("100fF", 0), 100e-15, 1e-18, "100fF");
    g_passed++;
}

void testVoltageDividerExact() {
    ped::SpiceEngine eng;
    std::string net =
        "V1|VCC|12V|N_IN\n"
        "R1|RES|1kΩ|N_IN,N_MID\n"
        "R2|RES|2kΩ|N_MID,0\n";
    CHECK(eng.loadNetlist(net), "Divider must converge");
    CHECK_NEAR(eng.getNodeVoltage("N_IN"), 12.0, 1e-3, "Vin = 12V");
    CHECK_NEAR(eng.getNodeVoltage("N_MID"), 8.0, 1e-3, "Vmid = 8.0V (12 * 2/3)");
    auto telR1 = eng.getTelemetry("R1");
    CHECK_NEAR(telR1.values["IR(mA)"], 4.0, 0.05, "IR1 = 4mA");
    g_passed++;
}

void testRcChargingTransient() {
    ped::SpiceEngine eng;
    // R = 1k, C = 100uF => tau = 100 ms. After 100ms, Vc ≈ 10 * (1 - 1/e) = 6.321V
    std::string net =
        "V1|VCC|10V|N_IN\n"
        "R1|RES|1kΩ|N_IN,N_C\n"
        "C1|CAP|100µF|N_C,0\n";
    CHECK(eng.loadNetlist(net), "RC circuit must converge");
    eng.setRunning(true);
    for (int i = 0; i < 99; ++i) eng.step(0.001);
    double vc = eng.getNodeVoltage("N_C");
    // Backward Euler with dt=1ms at t=100ms gives 10*(1 - (1/1.01)^100) ≈ 6.303V
    CHECK_NEAR(vc, 6.303, 0.15, "RC voltage at 1 tau");
    g_passed++;
}

void testDiodeAndZenerClamp() {
    ped::SpiceEngine eng;
    std::string net =
        "V1|VCC|12V|N_IN\n"
        "R1|RES|1kΩ|N_IN,N_Z\n"
        "DZ1|ZENER|5.1V|0,N_Z\n";
    CHECK(eng.loadNetlist(net), "Zener clamp must converge");
    double vz = eng.getNodeVoltage("N_Z");
    CHECK_NEAR(vz, 5.1, 0.1, "Zener regulates near 5.1V");
    g_passed++;
}

void testOpAmpNonInvertingClosedLoop() {
    ped::SpiceEngine eng;
    // Non-inverting gain K = 1 + Rf/Rin = 1 + 10k/1k = 11. Vin = 0.5V => Vout = 5.5V
    std::string net =
        "VCC1|VCC|12V|N_VP\n"
        "VIN|VCC|0.5V|N_IN\n"
        "U1|OPAMP|LM358|N_IN,N_FB,N_OUT,N_VP,0\n"
        "RF|RES|10kΩ|N_OUT,N_FB\n"
        "RIN|RES|1kΩ|N_FB,0\n";
    CHECK(eng.loadNetlist(net), "Closed-loop Op-Amp must converge with analytical Jacobian");
    CHECK_NEAR(eng.getNodeVoltage("N_OUT"), 5.5, 0.05, "Vout = 11 * 0.5V = 5.5V");
    CHECK_NEAR(eng.getNodeVoltage("N_FB"), 0.5, 0.02, "Virtual short V- = V+ = 0.5V");
    g_passed++;
}

void testBjtDriverWithBaseResistorAndFlyback() {
    ped::SpiceEngine eng;
    std::string net =
        "VCC1|VCC|12V|N_VCC\n"
        "RB|RES|2.2kΩ|N_VCC,N_B\n"
        "Q1|BJT_NPN|2N3904|N_B,N_C,0\n"
        "M1|MOTOR_DC|2450 RPM|N_VCC,N_C\n"
        "D1|DIODE|1N4007|N_C,N_VCC\n"
        "RLED|RES|470Ω|N_VCC,N_LA\n"
        "LED1|LED|Green|N_LA,N_C\n";
    CHECK(eng.loadNetlist(net), "Fixed BJT motor driver must converge");
    eng.setRunning(true);
    for (int i = 0; i < 40; ++i) eng.step(0.005);
    auto telQ = eng.getTelemetry("Q1");
    auto telM = eng.getTelemetry("M1");
    auto telLed = eng.getTelemetry("LED1");
    CHECK(telQ.status == "SATURATION" || telQ.status == "ACTIVE", "Q1 must conduct");
    CHECK(telM.values["RPM"] > 50.0, "Motor must spin");
    CHECK(telLed.values["IF(mA)"] > 5.0, "LED must illuminate");
    g_passed++;
}

void testNe555AstableOscillates() {
    ped::SpiceEngine eng;
    // R1=1k, R2=4.7k, C=1uF => f ≈ 1.44 / ((1k + 9.4k) * 1uF) ≈ 138 Hz (T ≈ 7.2ms)
    std::string net =
        "VCC1|VCC|9V|N_VCC\n"
        "R1|RES|1kΩ|N_VCC,N_DIS\n"
        "R2|RES|4.7kΩ|N_DIS,N_C\n"
        "C1|CAP|1µF|N_C,0\n"
        "U1|NE555|NE555|N_C,N_C,N_DIS,N_OUT,N_CTRL,N_VCC,N_VCC,0\n"
        "R3|RES|470Ω|N_OUT,N_LA\n"
        "LED1|LED|Red|N_LA,0\n";
    CHECK(eng.loadNetlist(net), "NE555 astable must converge");
    eng.setRunning(true);
    int transitions = 0;
    bool prevHigh = eng.getNodeVoltage("N_OUT") > 4.0;
    for (int i = 0; i < 50; ++i) {
        eng.step(0.0005);
        CHECK(eng.hasConverged(), "NE555 step must converge");
        bool nowHigh = eng.getNodeVoltage("N_OUT") > 4.0;
        if (nowHigh != prevHigh) {
            transitions++;
            prevHigh = nowHigh;
        }
    }
    CHECK(transitions >= 3, "NE555 output must oscillate cleanly");
    g_passed++;
}

void testRegulatorsLm317BuckBoost() {
    // 1. LM317: R1=240, R2=720 => Vout = 1.25 * (1 + 720/240) ≈ 5.03V
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|12V|N_IN\n"
            "U1|REG_LM317|LM317|N_IN,N_ADJ,N_OUT\n"
            "R1|RES|240Ω|N_OUT,N_ADJ\n"
            "R2|RES|720Ω|N_ADJ,0\n"
            "RL|RES|100Ω|N_OUT,0\n";
        CHECK(eng.loadNetlist(net), "LM317 must converge");
        CHECK_NEAR(eng.getNodeVoltage("N_OUT"), 5.036, 0.15, "LM317 Vout ≈ 5.04V");
    }
    // 2. BUCK_LM2596-5.0 must output 5.0V (NOT 9V from substring '9' in 2596!)
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|15V|N_IN\n"
            "U1|BUCK_LM2596|LM2596-5.0|N_IN,0,N_OUT,N_OUT,0\n"
            "RL|RES|100Ω|N_OUT,0\n";
        CHECK(eng.loadNetlist(net), "LM2596-5.0 must converge");
        CHECK_NEAR(eng.getNodeVoltage("N_OUT"), 5.0, 0.1, "LM2596-5.0 outputs 5.0V");
    }
    // 3. BOOST_MT3608 5V -> 12V must boost above Vin!
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|5V|N_IN\n"
            "U1|BOOST_MT3608|MT3608 12V|N_IN,N_IN,N_OUT,N_OUT,0\n"
            "RL|RES|240Ω|N_OUT,0\n";
        CHECK(eng.loadNetlist(net), "MT3608 boost must converge");
        CHECK_NEAR(eng.getNodeVoltage("N_OUT"), 12.0, 0.15, "MT3608 boosts 5V -> 12V");
    }
    g_passed++;
}

void testProtectionFaultsCapPolAndFuse() {
    // 1. Reverse-polarized CAP_POL must blow
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|24V|N_IN\n"
            "R1|RES|10Ω|N_IN,N_C\n"
            "C1|CAP_POL|1000µF/16V|0,N_C\n"; // Pin1(+) on GND, Pin2(-) on +24V => reverse!
        CHECK(eng.loadNetlist(net), "Overload fault netlist must converge");
        eng.setRunning(true);
        for (int i = 0; i < 15; ++i) eng.step(0.002);
        auto tel = eng.getTelemetry("C1");
        CHECK(tel.status == "BLOWN", "Reverse-polarized capacitor must report BLOWN");
    }
    // 2. Overcurrent FUSE must blow and open circuit
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|12V|N_IN\n"
            "F1|FUSE|1A|N_IN,N_LOAD\n"
            "R1|RES|2Ω|N_LOAD,0\n"; // 6A >> 1A rated
        CHECK(eng.loadNetlist(net), "Fuse overload must converge");
        eng.setRunning(true);
        eng.step(0.001);
        eng.step(0.001);
        auto tel = eng.getTelemetry("F1");
        CHECK(tel.status == "BLOWN", "Overloaded fuse must blow");
        CHECK_NEAR(eng.getNodeVoltage("N_LOAD"), 0.0, 0.05, "Blown fuse isolates load");
    }
    g_passed++;
}

void testPreviouslySkippedComponentsNowWork() {
    // IGBT, Optocoupler, Switch SPDT, 74HC00, Buzzer, Varistor, Stepper+Driver, VFD+3phMotor
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|12V|N_VCC\n"
            "SW1|SWITCH_SPDT|POS2_NO|N_VCC,N_G,N_NC\n"
            "Q1|IGBT|FGA25N120|N_G,N_C,0\n"
            "RL|RES|100Ω|N_VCC,N_C\n"
            "BZ1|BUZZER|5V|N_VCC,N_C\n"
            "MV1|VARISTOR|14D471K|N_VCC,0\n";
        CHECK(eng.loadNetlist(net), "IGBT+SPDT+Buzzer+Varistor must converge");
        CHECK(eng.getUnsupportedElements().empty(), "No unsupported elements");
        CHECK(eng.getNodeVoltage("N_C") < 3.0, "IGBT turned ON by SPDT pulls collector low");
        CHECK(eng.getTelemetry("MV1").status == "STANDBY", "470V MOV must be high-Z STANDBY at 12V, NOT 14 Ohm short!");
    }
    // Optocoupler PC817 isolation transfer
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|5V|N_IN\n"
            "R1|RES|330Ω|N_IN,N_A\n"
            "OP1|OPTOCOUPLER|PC817|N_A,0,N_C,0\n"
            "V2|VCC|12V|N_V2\n"
            "R2|RES|1kΩ|N_V2,N_C\n";
        CHECK(eng.loadNetlist(net), "Optocoupler must converge");
        CHECK(eng.getTelemetry("OP1").status == "COUPLED_ON", "Optocoupler LED ON couples phototransistor");
        CHECK(eng.getNodeVoltage("N_C") < 3.0, "Phototransistor pulls collector down");
    }
    // Unknown component must be explicitly rejected, NEVER silently skipped!
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|5V|N_IN\n"
            "X1|MYSTERY_PART|123|N_IN,0\n";
        CHECK(!eng.loadNetlist(net), "Unknown component must fail loadNetlist explicitly");
        CHECK(!eng.getUnsupportedElements().empty(), "Unsupported element must be recorded");
    }
    g_passed++;
}

void testHighFreqPulseNoAliasing() {
    ped::SpiceEngine eng;
    // 1kHz VPULSE with dt=1ms MUST NOT alias to constant HIGH due to adaptive sub-stepping!
    std::string net =
        "VP1|VPULSE|5V 1kHz 50%|0,N_P\n"
        "R1|RES|1kΩ|N_P,0\n";
    CHECK(eng.loadNetlist(net), "1kHz VPULSE must converge");
    eng.setRunning(true);
    bool sawHigh = false, sawLow = false;
    for (int i = 0; i < 20; ++i) {
        eng.step(0.00025); // quarter ms steps
        double v = eng.getNodeVoltage("N_P");
        if (v > 4.0) sawHigh = true;
        if (v < 0.5) sawLow = true;
    }
    CHECK(sawHigh && sawLow, "1kHz VPULSE must toggle HIGH and LOW");
    g_passed++;
}

void testAvrVmAndNonAvrRestriction() {
    ped::SpiceEngine eng;
    const std::string hex =
        ":10000000259A219A2D9A299A0FEF0A95F1F72D98A2\n"
        ":0A00100029980FEF0A95F1F7F5CFDC\n"
        ":00000001FF\n";
    std::string net =
        "VCC1|VCC|5V|N_VCC\n"
        "U1|ATMEGA328P|16MHz|N_A0,N_RX,N_TX,N_D9,N_D13,N_D2,N_VCC,0\n"
        "U2|STM32F103|72MHz|N_PA0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0\n"
        "R1|RES|1kΩ|N_D13,0\n";
    CHECK(eng.loadNetlist(net), "MCU netlist must load");
    std::string err;
    CHECK(!eng.loadMcuHex("U2", hex, err), "STM32F103 must reject AVR HEX firmware");
    CHECK(eng.loadMcuHex("U1", hex, err), "ATMEGA328P must accept AVR HEX firmware");
    eng.setRunning(true);
    eng.step(0.0001);
    auto tel = eng.getTelemetry("U1");
    CHECK(tel.status == "HEX_RUNNING", "ATMEGA328P must execute HEX");
    CHECK(tel.values["Cycles"] >= 1000.0, "16MHz AVR must execute realistic clock cycles");
    g_passed++;
}

void testSingularMatrixDetection() {
    ped::SpiceEngine eng;
    // Two different voltage sources directly in parallel => singular matrix
    std::string net =
        "V1|VCC|5V|N1\n"
        "V2|VCC|12V|N1\n";
    CHECK(!eng.loadNetlist(net), "Shorted voltage sources must fail convergence");
    CHECK(!eng.hasConverged(), "hasConverged must be false");
    CHECK(!eng.getLastError().empty(), "lastError must explain failure");
    g_passed++;
}

void testRectifierFilter220VBridgeToLM7805() {
    ped::SpiceEngine eng;
    std::string net =
        "AC1|VAC|220V 50Hz|0,N_ACL\n"
        "TR1|TRANSFORMER|220V/15V|N_ACL,0,N_SEC1,N_SEC2\n"
        "BR1_D1|DIODE|1N4007|N_SEC1,N_RAW\n"
        "BR1_D2|DIODE|1N4007|N_SEC2,N_RAW\n"
        "BR1_D3|DIODE|1N4007|0,N_SEC1\n"
        "BR1_D4|DIODE|1N4007|0,N_SEC2\n"
        "C1|CAP_POL|2200uF/35V|N_RAW,0\n"
        "REG1|REG_7805|LM7805 (5V)|N_RAW,0,N_5V\n"
        "C2|CAP|100nF|N_5V,0\n"
        "R1|RES|330Ω|N_5V,N_LED\n"
        "LED1|LED|Green 5V|N_LED,0\n";
    CHECK(eng.loadNetlist(net), "220V->15V bridge rectifier + LM7805 must load");
    eng.setRunning(true);
    for (int i = 0; i < 40; ++i) {
        eng.step(0.001);
        CHECK(eng.hasConverged(), "Rectifier filter must converge on every 1ms AC step");
    }
    double vRaw = eng.getNodeVoltage("N_RAW");
    double v5 = eng.getNodeVoltage("N_5V");
    CHECK(vRaw > 8.0 && vRaw < 20.0, "Filtered bridge DC rail must charge to ~10-15V");
    CHECK(v5 > 4.5 && v5 < 5.3, "LM7805 output must regulate cleanly at ~5.0V");
    g_passed++;
}

void testStm32Qfp555WithFloatingLedConverges() {
    ped::SpiceEngine eng;
    std::string net =
        "VCC1|VCC|9V|N_9V\n"
        "REG1|REG_AMS1117_3V3|3.3V 800mA|N_9V,0,N_3V3\n"
        "R1|RES|10kΩ|N_3V3,N_DIS\n"
        "R1B|RES|47kΩ|N_DIS,N_TRG\n"
        "C1|CAP|100nF|N_TRG,0\n"
        "U1|NE555|NE555 2-Row|N_TRG,N_TRG,N_DIS,N_CLK,N_CTRL,N_3V3,N_3V3,0\n"
        "STM1|STM32F103|STM32 LQFP-16|N_CLK,N_P1,N_P2,N_P3,N_P4,N_P5,N_P6,N_P7,N_P8,N_P9,N_P10,N_P11,N_P12,N_3V3,0,N_TX\n"
        "R2|RES|330Ω|N_TX,N_LA\n"
        "LED1|LED|Green|N_LA,0\n";
    CHECK(eng.loadNetlist(net), "STM32+NE555+AMS1117+undriven LED must converge cleanly");
    CHECK(std::abs(eng.getNodeVoltage("N_3V3") - 3.3) < 0.25, "AMS1117 must regulate at ~3.3V");
    CHECK(std::abs(eng.getNodeVoltage("N_LA")) < 0.05, "Undriven LED anode must settle at ~0V (no leakage drift)");
    g_passed++;
}

void testExtended223PartLibraryDevicesConverge() {
    // Verify extended library families: LM7812, TP4056, IRLZ44N, TIP122, 1N5819, ZENER_3V3, 4N35, LM386, MAX485, LM35, OLED, ATtiny85
    {
        ped::SpiceEngine eng;
        std::string net =
            "V1|VCC|16V|N_IN\n"
            "REG1|REG_7812|12V 1.5A|N_IN,0,N_12V\n"
            "R1|RES|1kΩ|N_12V,N_Z\n"
            "DZ1|ZENER_3V3|3.3V|0,N_Z\n"
            "D1|DIODE_1N5819|1N5819|N_12V,N_S\n"
            "RL|RES|100Ω|N_S,0\n"
            "VG|VCC|5V|N_G\n"
            "Q1|MOSFET_IRLZ44N|IRLZ44N|N_G,N_D,0\n"
            "RD|RES|10Ω|N_12V,N_D\n";
        CHECK(eng.loadNetlist(net), "Extended power/semiconductor parts must load & converge");
        CHECK(eng.getUnsupportedElements().empty(), "No unsupported extended elements");
        CHECK(std::abs(eng.getNodeVoltage("N_12V") - 12.0) < 0.3, "LM7812 must regulate at ~12.0V");
        CHECK(eng.getNodeVoltage("N_Z") > 3.0 && eng.getNodeVoltage("N_Z") < 3.6, "ZENER_3V3 must clamp around ~3.3V");
        CHECK(eng.getNodeVoltage("N_D") < 2.0, "Logic-level IRLZ44N must switch ON cleanly at 5V gate");
    }
    {
        ped::SpiceEngine eng;
        std::string net =
            "V5|VCC|5V|N_5V\n"
            "U1|CHARGER_TP4056|4.2V 1A|N_5V,0,N_BAT,N_PROG,N_CHRG\n"
            "RB|RES|100Ω|N_BAT,0\n"
            "U2|IC_MAX485|MAX485|N_RO,0,0,0,N_5V,N_A,N_B,0\n"
            "S1|SENSOR_LM35|25°C|N_5V,0,N_TEMP\n"
            "D1|OLED_SSD1306|128x64 OLED|N_5V,0,N_SCL,N_SDA\n"
            "M1|ATTINY85|ATtiny85 8MHz|N_RST,N_PB3,N_PB4,0,N_5V,N_PB2,N_PB1,N_PB0\n"
            "J1|USB_MICRO_B|USB Micro-B|N_5V,N_DM,N_DP,0,0\n";
        CHECK(eng.loadNetlist(net), "Extended IC/Sensor/MCU/Connector netlist must load & converge");
        CHECK(eng.getUnsupportedElements().empty(), "Zero unsupported extended IC/Sensor/MCU elements");
        double vBat = eng.getNodeVoltage("N_BAT");
        CHECK(vBat > 3.9 && vBat < 4.4, "TP4056 charger must regulate battery terminal around ~4.2V");
    }
    g_passed++;
}

void testTelemetryJsonEscapingAndSafety() {
    ped::SpiceEngine eng;
    std::string net =
        "V1|VCC|5V|N1\n"
        "R\"1\\X|RES|1kΩ|N1,0\n";
    CHECK(eng.loadNetlist(net), "Netlist with quote/backslash in ID must load");
    std::string singleJson = eng.getComponentTelemetryJson("R\"1\\X");
    CHECK(singleJson.find("R\\\"1\\\\X") != std::string::npos, "Single telemetry JSON must escape quotes and backslashes");
    std::string allJson = eng.getAllTelemetryJson();
    CHECK(allJson.find("R\\\"1\\\\X") != std::string::npos, "All telemetry JSON must escape quotes and backslashes");
    g_passed++;
}

void testConcurrentThreadSafety() {
    ped::SpiceEngine eng;
    std::string net =
        "V1|VAC|12V 200Hz|0,N1\n"
        "R1|RES|1kΩ|N1,N2\n"
        "C1|CAP|1uF|N2,0\n";
    CHECK(eng.loadNetlist(net), "Concurrent test netlist must load");
    eng.setRunning(true);

    std::thread stepper([&eng]() {
        for (int i = 0; i < 120; ++i) {
            eng.step(0.0005);
        }
    });
    std::thread reader([&eng]() {
        for (int i = 0; i < 200; ++i) {
            (void)eng.isRunning();
            (void)eng.hasConverged();
            (void)eng.getSimTime();
            std::string err = eng.getLastError();
            std::string json = eng.getComponentTelemetryJson("R1");
            (void)err;
            (void)json;
        }
    });
    stepper.join();
    reader.join();
    CHECK(eng.hasConverged(), "Engine must remain converged and race-free after concurrent stepping/polling");
    CHECK(eng.getSimTime() > 0.05, "Sim time must advance deterministically under concurrent reads");
    g_passed++;
}

int main() {
    testParseEngineeringValues();
    testVoltageDividerExact();
    testRcChargingTransient();
    testDiodeAndZenerClamp();
    testOpAmpNonInvertingClosedLoop();
    testBjtDriverWithBaseResistorAndFlyback();
    testNe555AstableOscillates();
    testRegulatorsLm317BuckBoost();
    testProtectionFaultsCapPolAndFuse();
    testPreviouslySkippedComponentsNowWork();
    testHighFreqPulseNoAliasing();
    testAvrVmAndNonAvrRestriction();
    testSingularMatrixDetection();
    testRectifierFilter220VBridgeToLM7805();
    testStm32Qfp555WithFloatingLedConverges();
    testExtended223PartLibraryDevicesConverge();
    testTelemetryJsonEscapingAndSafety();
    testConcurrentThreadSafety();

    std::cout << "=== Native C++17 SpiceEngine Tests: "
              << g_passed << " PASSED, " << g_failed << " FAILED ===\n";
    return g_failed == 0 ? 0 : 1;
}
