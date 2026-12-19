#include "../include/nex_spice_c_api.h"
#include "../include/NexJsonLegacy.h"
#include <stdio.h>
#include <string.h>
#include <math.h>

static int g_pass = 0;
static int g_fail = 0;

#define ASSERT_TRUE(cond, msg) do { \
    if (!(cond)) { \
        fprintf(stderr, "[FAIL] %s (line %d)\n", (msg), __LINE__); \
        g_fail++; \
        return; \
    } \
} while (0)

#define ASSERT_NEAR(actual, expected, tol, msg) do { \
    double _a = (actual); double _e = (expected); \
    if (fabs(_a - _e) > (tol)) { \
        fprintf(stderr, "[FAIL] %s: actual=%.6f expected=%.6f tol=%.6f (line %d)\n", \
                (msg), _a, _e, (double)(tol), __LINE__); \
        g_fail++; \
        return; \
    } \
} while (0)

static void testLegacyC89JsonParserAndEscaper(void) {
    char escaped[128];
    size_t len = nex_json_escape_string("R\"1\\Test\nOK", escaped, sizeof(escaped));
    ASSERT_TRUE(len > 0 && strcmp(escaped, "R\\\"1\\\\Test\\nOK") == 0, "C89 JSON escape must handle quotes/backslash/newline");

    const char* cmd = "{ \"action\": \"loadNetlist\", \"netlist\": \"V1|VCC|5V|N1\\nR1|RES|1k|N1,0\", \"dt\": 0.0025 }";
    char action[64];
    char netlist[256];
    double dt = 0.0;

    ASSERT_TRUE(nex_json_extract_string(cmd, "action", action, sizeof(action)) == 1, "Extract action string");
    ASSERT_TRUE(strcmp(action, "loadNetlist") == 0, "Action value match");
    ASSERT_TRUE(nex_json_extract_string(cmd, "netlist", netlist, sizeof(netlist)) == 1, "Extract unescaped netlist");
    ASSERT_TRUE(strstr(netlist, "\nR1|RES|1k|N1,0") != NULL, "Unescape \\n inside netlist");
    ASSERT_TRUE(nex_json_extract_double(cmd, "dt", &dt) == 1, "Extract double dt");
    ASSERT_NEAR(dt, 0.0025, 1e-7, "Parsed double dt match");
    g_pass++;
}

static void testVoltageDividerAndTelemetryCAbi(void) {
    NexSpiceEngineRef eng = nex_spice_create();
    ASSERT_TRUE(eng != NULL, "Engine creation");

    const char* net =
        "V1|VCC|12V|N_IN\n"
        "R1|RES|1k\xCE\xA9|N_IN,N_MID\n"
        "R2|RES|2k\xCE\xA9|N_MID,0\n";
    ASSERT_TRUE(nex_spice_load_netlist(eng, net) == 1, "Divider netlist must converge");
    ASSERT_TRUE(nex_spice_has_converged(eng) == 1, "has_converged must be 1");
    ASSERT_NEAR(nex_spice_get_node_voltage(eng, "N_IN"), 12.0, 1e-3, "N_IN == 12V");
    ASSERT_NEAR(nex_spice_get_node_voltage(eng, "N_MID"), 8.0, 1e-3, "N_MID == 8V");

    char json[512];
    size_t jlen = nex_spice_copy_component_telemetry_json(eng, "R1", json, sizeof(json));
    ASSERT_TRUE(jlen > 10 && strstr(json, "\"R1\"") != NULL, "Component telemetry JSON valid");

    char allJson[1024];
    size_t alen = nex_spice_copy_all_telemetry_json(eng, allJson, sizeof(allJson));
    ASSERT_TRUE(alen > 20 && allJson[0] == '[', "All telemetry JSON array valid");

    nex_spice_destroy(eng);
    g_pass++;
}

static void testSemiconductorsOpAmpNe555AndRegulators(void) {
    NexSpiceEngineRef eng = nex_spice_create();
    const char* net =
        "V1|VCC|15V|N_15\n"
        "REG1|REG_7812|12V|N_15,0,N_12\n"
        "RZ|RES|1k|N_12,N_Z\n"
        "DZ1|ZENER_3V3|3.3V|0,N_Z\n"
        "RB|RES|2.2k|N_12,N_B\n"
        "Q1|BJT_BC547|BC547|N_B,N_C,0\n"
        "RC|RES|470|N_12,N_C\n"
        "M1|MOTOR_DC|12V|N_12,N_C\n"
        "D1|DIODE_1N5819|1N5819|N_C,N_12\n"
        "R5A|RES|1k|N_12,N_DIS\n"
        "R5B|RES|2.2k|N_DIS,N_CAP\n"
        "C5|CAP|100nF|N_CAP,0\n"
        "U555|NE555|1kHz|N_CAP,N_CAP,N_DIS,N_OUT,0,N_12,N_12,0\n";
    int loaded = nex_spice_load_netlist(eng, net);
    if (!loaded) {
        char ebuf[256];
        nex_spice_copy_last_error(eng, ebuf, sizeof(ebuf));
        fprintf(stderr, "DEBUG loadNetlist error: %s\n", ebuf);
    }
    ASSERT_TRUE(loaded == 1, "Mixed analog/power/NE555/BJT/Motor netlist must converge");
    ASSERT_NEAR(nex_spice_get_node_voltage(eng, "N_12"), 12.0, 0.35, "7812 regulates ~12V");
    double vz = nex_spice_get_node_voltage(eng, "N_Z");
    ASSERT_TRUE(vz > 3.0 && vz < 3.65, "3.3V Zener clamps ~3.3V");

    nex_spice_set_running(eng, 1);
    int sawHigh = 0, sawLow = 0;
    int i;
    for (i = 0; i < 30; ++i) {
        nex_spice_step(eng, 0.0002);
        double vo = nex_spice_get_node_voltage(eng, "N_OUT");
        if (vo > 5.0) sawHigh = 1;
        if (vo < 1.0) sawLow = 1;
    }
    ASSERT_TRUE(sawHigh && sawLow, "NE555 astable must oscillate between HIGH and LOW");
    nex_spice_destroy(eng);
    g_pass++;
}

static void testAvrHexExecutionAndNonAvrGuard(void) {
    NexSpiceEngineRef eng = nex_spice_create();
    const char* net =
        "V1|VCC|5V|N_5V\n"
        "MCU1|ATMEGA328P|16MHz|N_5V,0,0,N_D9,N_D13,N_D2\n"
        "R1|RES|330|N_D13,N_LED\n"
        "LED1|LED|Red|N_LED,0\n"
        "ESP1|ESP32|240MHz|N_5V,0,N_IO\n";
    ASSERT_TRUE(nex_spice_load_netlist(eng, net) == 1, "MCU netlist loads");

    const char* blinkHex =
        ":10000000259A219A2D9A299A0FEF0A95F1F72D98A2\n"
        ":0A00100029980FEF0A95F1F7F5CFDC\n"
        ":00000001FF\n";
    char err[256];
    ASSERT_TRUE(nex_spice_load_mcu_hex(eng, "ESP1", blinkHex, err, sizeof(err)) == 0, "ESP32 must reject AVR .HEX");
    ASSERT_TRUE(nex_spice_load_mcu_hex(eng, "MCU1", blinkHex, err, sizeof(err)) == 1, "ATMEGA328P must load valid Intel .HEX");

    nex_spice_set_running(eng, 1);
    int sawH = 0, sawL = 0, s;
    for (s = 0; s < 25; ++s) {
        nex_spice_step(eng, 0.00002);
        double vd13 = nex_spice_get_node_voltage(eng, "N_D13");
        if (vd13 > 4.0) sawH = 1;
        if (vd13 < 0.5) sawL = 1;
    }
    ASSERT_TRUE(sawH && sawL, "AVR ATMEGA328P VM must toggle D13 pin voltage via MNA");
    nex_spice_destroy(eng);
    g_pass++;
}

int main(void) {
    int tier = nex_spice_get_tier_abi_version();
    testLegacyC89JsonParserAndEscaper();
    testVoltageDividerAndTelemetryCAbi();
    testSemiconductorsOpAmpNe555AndRegulators();
    testAvrHexExecutionAndNonAvrGuard();
    printf("=== iOS SharedCore C-ABI (C++%d Tier) Tests: %d PASSED, %d FAILED ===\n", tier, g_pass, g_fail);
    return (g_fail == 0) ? 0 : 1;
}
