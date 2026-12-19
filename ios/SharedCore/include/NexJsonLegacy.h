#ifndef NEX_JSON_LEGACY_H
#define NEX_JSON_LEGACY_H

#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Pure ANSI C89 Lightweight JSON Escape & Key-Value Extractor for iOS 4.0 - 4.3 Compatibility.
 *
 * Rationale: Apple introduced NSJSONSerialization in iOS 5.0. Calling NSJSONSerialization on
 * iOS 4.0 - 4.3.5 (iPhone 3G, iPhone 3GS, iPhone 4, iPad 1st Gen on iOS 4.2) causes an immediate
 * dyld / unrecognized class crash. This C89 helper guarantees zero-dependency JSON bridge message
 * decoding and safe string escaping across iOS 4.0 through iOS 18+.
 */

/**
 * Escapes raw UTF-8 string into JSON string body (without surrounding quotes).
 * Returns total escaped length (excluding NUL). If out_buf != NULL and out_size > 0, writes NUL-terminated result.
 */
size_t nex_json_escape_string(const char* raw_utf8, char* out_buf, size_t out_size);

/**
 * Extracts a top-level string field `"key": "value"` from a flat JSON command payload, unescaping
 * `\"`, `\\`, `\n`, `\r`, `\t`, `\/`.
 * Returns 1 if key was found and extracted into out_buf, 0 otherwise.
 */
int nex_json_extract_string(
    const char* json_utf8,
    const char* key_utf8,
    char* out_buf,
    size_t out_size
);

/**
 * Extracts a top-level numeric field `"key": 123.45` from a flat JSON command payload.
 * Returns 1 if key was found and parsed into *out_val, 0 otherwise.
 */
int nex_json_extract_double(
    const char* json_utf8,
    const char* key_utf8,
    double* out_val
);

#ifdef __cplusplus
}
#endif

#endif /* NEX_JSON_LEGACY_H */
