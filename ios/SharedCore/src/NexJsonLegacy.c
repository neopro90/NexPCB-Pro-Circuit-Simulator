#include "NexJsonLegacy.h"
#include <stdlib.h>
#include <string.h>
#include <stdio.h>

size_t nex_json_escape_string(const char* raw_utf8, char* out_buf, size_t out_size) {
    size_t written = 0;
    const unsigned char* p;
    if (!raw_utf8) {
        if (out_buf && out_size > 0) out_buf[0] = '\0';
        return 0;
    }
    for (p = (const unsigned char*)raw_utf8; *p != '\0'; ++p) {
        unsigned char c = *p;
        const char* rep = NULL;
        char hexBuf[7];
        size_t repLen = 0;

        if (c == '\"') { rep = "\\\""; repLen = 2; }
        else if (c == '\\') { rep = "\\\\"; repLen = 2; }
        else if (c == '\b') { rep = "\\b"; repLen = 2; }
        else if (c == '\f') { rep = "\\f"; repLen = 2; }
        else if (c == '\n') { rep = "\\n"; repLen = 2; }
        else if (c == '\r') { rep = "\\r"; repLen = 2; }
        else if (c == '\t') { rep = "\\t"; repLen = 2; }
        else if (c < 0x20) {
            sprintf(hexBuf, "\\u%04x", (unsigned int)c);
            rep = hexBuf;
            repLen = 6;
        }

        if (rep) {
            if (out_buf && out_size > 0) {
                size_t i;
                for (i = 0; i < repLen; ++i) {
                    if (written + 1 < out_size) {
                        out_buf[written] = rep[i];
                    }
                    ++written;
                }
            } else {
                written += repLen;
            }
        } else {
            if (out_buf && out_size > 0 && written + 1 < out_size) {
                out_buf[written] = (char)c;
            }
            ++written;
        }
    }
    if (out_buf && out_size > 0) {
        size_t termPos = (written < out_size - 1) ? written : (out_size - 1);
        out_buf[termPos] = '\0';
    }
    return written;
}

static const char* nex_find_json_key_value(const char* json_utf8, const char* key_utf8) {
    char pattern[128];
    size_t keyLen;
    const char* pos;
    if (!json_utf8 || !key_utf8) return NULL;
    keyLen = strlen(key_utf8);
    if (keyLen == 0 || keyLen + 3 >= sizeof(pattern)) return NULL;

    pattern[0] = '\"';
    memcpy(pattern + 1, key_utf8, keyLen);
    pattern[keyLen + 1] = '\"';
    pattern[keyLen + 2] = '\0';

    pos = json_utf8;
    while ((pos = strstr(pos, pattern)) != NULL) {
        const char* after = pos + keyLen + 2;
        while (*after == ' ' || *after == '\t' || *after == '\r' || *after == '\n') {
            ++after;
        }
        if (*after == ':') {
            ++after;
            while (*after == ' ' || *after == '\t' || *after == '\r' || *after == '\n') {
                ++after;
            }
            return after;
        }
        pos += keyLen + 2;
    }
    return NULL;
}

int nex_json_extract_string(
    const char* json_utf8,
    const char* key_utf8,
    char* out_buf,
    size_t out_size
) {
    const char* valStart;
    size_t w = 0;
    if (!out_buf || out_size == 0) return 0;
    out_buf[0] = '\0';

    valStart = nex_find_json_key_value(json_utf8, key_utf8);
    if (!valStart || *valStart != '\"') return 0;
    ++valStart;

    while (*valStart != '\0') {
        char c = *valStart++;
        if (c == '\"') {
            out_buf[w] = '\0';
            return 1;
        }
        if (c == '\\') {
            char esc = *valStart;
            if (esc == '\0') break;
            ++valStart;
            if (esc == '\"') c = '\"';
            else if (esc == '\\') c = '\\';
            else if (esc == '/') c = '/';
            else if (esc == 'n') c = '\n';
            else if (esc == 'r') c = '\r';
            else if (esc == 't') c = '\t';
            else if (esc == 'b') c = '\b';
            else if (esc == 'f') c = '\f';
            else c = esc;
        }
        if (w + 1 < out_size) {
            out_buf[w++] = c;
        }
    }
    out_buf[w] = '\0';
    return 0;
}

int nex_json_extract_double(
    const char* json_utf8,
    const char* key_utf8,
    double* out_val
) {
    const char* valStart;
    char* endPtr = NULL;
    double parsed;
    if (!out_val) return 0;
    valStart = nex_find_json_key_value(json_utf8, key_utf8);
    if (!valStart) return 0;
    if (*valStart == '\"') ++valStart;
    parsed = strtod(valStart, &endPtr);
    if (endPtr == valStart) return 0;
    *out_val = parsed;
    return 1;
}
