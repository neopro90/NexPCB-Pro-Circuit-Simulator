#ifndef NEX_SPICE_C_API_H
#define NEX_SPICE_C_API_H

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Portable C89/C99 ABI for the NexPCB Pro Embedded MNA SPICE Solver & AVR 8-bit VM.
 *
 * Firmware Compatibility Matrix:
 *   - Tier 1 (iOS 4.0 - 8.4.1): armv6 / armv7 / arm64, compiled as ANSI C++98 (-std=c++98, libstdc++)
 *   - Tier 2 (iOS 9.0 - 12.5.7): armv7 / armv7s / arm64, compiled as C++11 (-std=c++11, libc++)
 *   - Tier 3 (iOS 13.0 - 18.0+): arm64 / simulator-arm64, compiled as C++17 (-std=c++17, libc++, Swift Module)
 *
 * Thread-safety: Every function acquires the instance's internal mutex (pthread_mutex_t on C++98/POSIX,
 * std::mutex on C++11/17) and escapes all JSON output strings safely.
 */
typedef struct NexSpiceEngineOpaque* NexSpiceEngineRef;

/** Returns 98 for C++98 Legacy Tier 1 build, 11 for C++11 Tier 2 build, or 17 for C++17 Tier 3 build. */
int nex_spice_get_tier_abi_version(void);

/** Allocates and initializes an isolated SPICE MNA solver instance. */
NexSpiceEngineRef nex_spice_create(void);

/** Destroys a solver instance and releases all associated AVR VM & matrix memory. */
void nex_spice_destroy(NexSpiceEngineRef engine);

/** Resets transient state, nodes, and elements while preserving loaded MCU firmware if any. */
void nex_spice_reset(NexSpiceEngineRef engine);

/** Full reset including all loaded AVR .HEX virtual machines. */
void nex_spice_reset_all(NexSpiceEngineRef engine);

/**
 * Loads a pipe-delimited netlist ("ID|TYPE|VALUE|n1,n2,...") and solves the initial DC operating point.
 * Returns 1 if converged, 0 on error/non-convergence (inspect via nex_spice_copy_last_error).
 */
int nex_spice_load_netlist(NexSpiceEngineRef engine, const char* netlist_utf8);

/** Enables (1) or pauses (0) transient simulation stepping. */
void nex_spice_set_running(NexSpiceEngineRef engine, int running);

/** Returns 1 if simulation stepping is active, 0 otherwise. */
int nex_spice_is_running(NexSpiceEngineRef engine);

/** Advances transient MNA + AVR MCU co-simulation by dt seconds (with adaptive anti-aliasing sub-steps). */
void nex_spice_step(NexSpiceEngineRef engine, double dt);

/** Returns 1 if the most recent MNA Newton-Raphson step converged, 0 otherwise. */
int nex_spice_has_converged(NexSpiceEngineRef engine);

/** Returns current simulated time in seconds. */
double nex_spice_get_sim_time(NexSpiceEngineRef engine);

/** Returns solved node voltage (in Volts) relative to Node 0 / GND. */
double nex_spice_get_node_voltage(NexSpiceEngineRef engine, const char* node_name_utf8);

/**
 * Copies the last diagnostic error message as NUL-terminated UTF-8 into out_buf.
 * Returns total byte length of the error string (excluding NUL). Pass out_buf=NULL to query required size.
 */
size_t nex_spice_copy_last_error(NexSpiceEngineRef engine, char* out_buf, size_t out_buf_size);

/**
 * Serializes telemetry for a single component ID as escaped UTF-8 JSON into out_buf.
 * Returns total byte length of JSON (excluding NUL). Pass out_buf=NULL to query required size.
 */
size_t nex_spice_copy_component_telemetry_json(
    NexSpiceEngineRef engine,
    const char* comp_id_utf8,
    char* out_buf,
    size_t out_buf_size
);

/**
 * Serializes telemetry for all loaded components as an escaped UTF-8 JSON array into out_buf.
 * Returns total byte length of JSON (excluding NUL). Pass out_buf=NULL to query required size.
 */
size_t nex_spice_copy_all_telemetry_json(
    NexSpiceEngineRef engine,
    char* out_buf,
    size_t out_buf_size
);

/**
 * Loads and validates Intel .HEX firmware into an ATMEGA328P / ATMEGA2560 component instance.
 * Returns 1 on success, 0 on checksum/format/unsupported-MCU error (message written to err_buf).
 */
int nex_spice_load_mcu_hex(
    NexSpiceEngineRef engine,
    const char* comp_id_utf8,
    const char* hex_content_utf8,
    char* err_buf,
    size_t err_buf_size
);

#ifdef __cplusplus
}
#endif

#endif /* NEX_SPICE_C_API_H */
