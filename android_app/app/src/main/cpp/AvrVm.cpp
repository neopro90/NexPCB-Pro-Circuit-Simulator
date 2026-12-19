#include "AvrVm.h"
#include <algorithm>
#include <cctype>
#include <sstream>

namespace ped {

namespace {
constexpr uint8_t SREG_C = 0x01;
constexpr uint8_t SREG_Z = 0x02;
constexpr uint8_t SREG_N = 0x04;
constexpr uint16_t IO_OFFSET = 0x20;
constexpr uint16_t SREG_ADDR = 0x5F;
constexpr uint16_t SPL_ADDR = 0x5D;
constexpr uint16_t SPH_ADDR = 0x5E;

int hexNibble(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return 10 + (c - 'a');
    if (c >= 'A' && c <= 'F') return 10 + (c - 'A');
    return -1;
}

bool parseHexByte(const std::string& s, size_t pos, uint8_t& out) {
    if (pos + 1 >= s.size()) return false;
    int hi = hexNibble(s[pos]);
    int lo = hexNibble(s[pos + 1]);
    if (hi < 0 || lo < 0) return false;
    out = static_cast<uint8_t>((hi << 4) | lo);
    return true;
}
} // namespace

AvrVm::AvrVm() : m_flash(FLASH_SIZE_WORDS, 0xFFFF) {
    reset();
}

void AvrVm::reset() {
    std::fill(m_flash.begin(), m_flash.end(), 0xFFFF);
    m_mem.fill(0);
    m_pc = 0;
    m_cycles = 0;
    m_loadedBytes = 0;
    m_loaded = false;
    setSp(0x08FF); // ATmega328P RAMEND
}

bool AvrVm::loadHex(const std::string& hexContent, std::string& outError) {
    reset();
    std::istringstream iss(hexContent);
    std::string line;
    uint32_t upperAddr = 0;
    bool sawEof = false;
    size_t totalBytes = 0;

    std::vector<uint8_t> byteImage(FLASH_SIZE_WORDS * 2, 0xFF);

    while (std::getline(iss, line)) {
        // Trim whitespace/CR
        while (!line.empty() && std::isspace(static_cast<unsigned char>(line.back()))) {
            line.pop_back();
        }
        size_t start = 0;
        while (start < line.size() && std::isspace(static_cast<unsigned char>(line[start]))) {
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

        uint8_t byteCount = 0, addrHi = 0, addrLo = 0, recType = 0;
        if (!parseHexByte(rec, 0, byteCount) ||
            !parseHexByte(rec, 2, addrHi) ||
            !parseHexByte(rec, 4, addrLo) ||
            !parseHexByte(rec, 6, recType)) {
            outError = "Invalid hex digits in header";
            return false;
        }
        if (rec.size() != static_cast<size_t>(10 + byteCount * 2)) {
            outError = "Intel HEX byte count mismatch";
            return false;
        }

        uint8_t sum = byteCount + addrHi + addrLo + recType;
        std::vector<uint8_t> data(byteCount);
        for (uint8_t i = 0; i < byteCount; ++i) {
            if (!parseHexByte(rec, 8 + i * 2, data[i])) {
                outError = "Invalid hex data byte";
                return false;
            }
            sum += data[i];
        }
        uint8_t checksum = 0;
        if (!parseHexByte(rec, 8 + byteCount * 2, checksum)) {
            outError = "Invalid hex checksum byte";
            return false;
        }
        if (static_cast<uint8_t>(sum + checksum) != 0) {
            outError = "Intel HEX checksum mismatch";
            return false;
        }

        uint16_t addr = static_cast<uint16_t>((addrHi << 8) | addrLo);
        if (recType == 0x00) {
            uint32_t base = upperAddr + addr;
            for (uint8_t i = 0; i < byteCount; ++i) {
                if (base + i < byteImage.size()) {
                    byteImage[base + i] = data[i];
                    totalBytes++;
                }
            }
        } else if (recType == 0x01) {
            sawEof = true;
            break;
        } else if (recType == 0x02 && byteCount == 2) {
            upperAddr = static_cast<uint32_t>((data[0] << 8) | data[1]) << 4;
        } else if (recType == 0x04 && byteCount == 2) {
            upperAddr = static_cast<uint32_t>((data[0] << 8) | data[1]) << 16;
        }
    }

    if (totalBytes == 0 && !sawEof) {
        outError = "Empty or unrecognized Intel HEX file";
        return false;
    }

    for (size_t w = 0; w < FLASH_SIZE_WORDS; ++w) {
        uint8_t lo = byteImage[w * 2];
        uint8_t hi = byteImage[w * 2 + 1];
        m_flash[w] = static_cast<uint16_t>(lo | (hi << 8));
    }

    m_loadedBytes = totalBytes;
    m_loaded = true;
    m_pc = 0;
    m_cycles = 0;
    outError.clear();
    return true;
}

uint16_t AvrVm::getSp() const {
    return static_cast<uint16_t>(m_mem[SPL_ADDR] | (m_mem[SPH_ADDR] << 8));
}

void AvrVm::setSp(uint16_t sp) {
    m_mem[SPL_ADDR] = static_cast<uint8_t>(sp & 0xFF);
    m_mem[SPH_ADDR] = static_cast<uint8_t>((sp >> 8) & 0xFF);
}

void AvrVm::push16(uint16_t val) {
    uint16_t sp = getSp();
    if (sp >= 2 && sp < SRAM_SIZE_BYTES) {
        m_mem[sp] = static_cast<uint8_t>(val & 0xFF);
        m_mem[sp - 1] = static_cast<uint8_t>((val >> 8) & 0xFF);
        setSp(sp - 2);
    }
}

uint16_t AvrVm::pop16() {
    uint16_t sp = getSp();
    if (static_cast<size_t>(sp) + 2u < SRAM_SIZE_BYTES) {
        setSp(sp + 2);
        return static_cast<uint16_t>((m_mem[sp + 1] << 8) | m_mem[sp + 2]);
    }
    return 0;
}

void AvrVm::updateZn(uint8_t res) {
    uint8_t sreg = m_mem[SREG_ADDR] & ~(SREG_Z | SREG_N);
    if (res == 0) sreg |= SREG_Z;
    if (res & 0x80) sreg |= SREG_N;
    m_mem[SREG_ADDR] = sreg;
}

void AvrVm::stepCycles(uint64_t cycles) {
    if (!m_loaded) return;
    uint64_t target = m_cycles + cycles;
    while (m_cycles < target) {
        executeOne();
    }
}

void AvrVm::executeOne() {
    if (m_pc >= FLASH_SIZE_WORDS) {
        m_pc = 0;
    }
    uint16_t op = m_flash[m_pc++];
    m_cycles += 1;

    // NOP (0x0000) or unprogrammed flash (0xFFFF)
    if (op == 0x0000 || op == 0xFFFF) {
        return;
    }

    // LDI Rd, K: 1110 KKKK dddd KKKK (R16..R31)
    if ((op & 0xF000) == 0xE000) {
        uint8_t d = 16 + ((op >> 4) & 0x0F);
        uint8_t k = static_cast<uint8_t>(((op >> 4) & 0xF0) | (op & 0x0F));
        m_mem[d] = k;
        return;
    }

    // RJMP k: 1100 kkkk kkkk kkkk
    if ((op & 0xF000) == 0xC000) {
        int16_t k = static_cast<int16_t>(op & 0x0FFF);
        if (k & 0x0800) k |= static_cast<int16_t>(0xF000);
        m_pc = static_cast<uint16_t>((static_cast<int32_t>(m_pc) + k) & 0x3FFF);
        m_cycles += 1;
        return;
    }

    // RCALL k: 1101 kkkk kkkk kkkk
    if ((op & 0xF000) == 0xD000) {
        int16_t k = static_cast<int16_t>(op & 0x0FFF);
        if (k & 0x0800) k |= static_cast<int16_t>(0xF000);
        push16(m_pc);
        m_pc = static_cast<uint16_t>((static_cast<int32_t>(m_pc) + k) & 0x3FFF);
        m_cycles += 2;
        return;
    }

    // RET: 1001 0101 0000 1000
    if (op == 0x9508 || op == 0x9518) {
        m_pc = pop16();
        m_cycles += 3;
        return;
    }

    // OUT A, Rr: 1011 1AAd dddd AAAA
    if ((op & 0xF800) == 0xB800) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        uint8_t a = static_cast<uint8_t>(((op >> 5) & 0x30) | (op & 0x0F));
        m_mem[IO_OFFSET + a] = m_mem[d];
        return;
    }

    // IN Rd, A: 1011 0AAd dddd AAAA
    if ((op & 0xF800) == 0xB000) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        uint8_t a = static_cast<uint8_t>(((op >> 5) & 0x30) | (op & 0x0F));
        m_mem[d] = m_mem[IO_OFFSET + a];
        return;
    }

    // SBI A, b: 1001 1010 AAAA Abbb
    if ((op & 0xFF00) == 0x9A00) {
        uint8_t a = static_cast<uint8_t>((op >> 3) & 0x1F);
        uint8_t b = static_cast<uint8_t>(op & 0x07);
        m_mem[IO_OFFSET + a] |= static_cast<uint8_t>(1u << b);
        m_cycles += 1;
        return;
    }

    // CBI A, b: 1001 1000 AAAA Abbb
    if ((op & 0xFF00) == 0x9800) {
        uint8_t a = static_cast<uint8_t>((op >> 3) & 0x1F);
        uint8_t b = static_cast<uint8_t>(op & 0x07);
        m_mem[IO_OFFSET + a] &= static_cast<uint8_t>(~(1u << b));
        m_cycles += 1;
        return;
    }

    // MOV Rd, Rr: 0010 11rd dddd rrrr
    if ((op & 0xFC00) == 0x2C00) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        uint8_t r = static_cast<uint8_t>(((op >> 5) & 0x10) | (op & 0x0F));
        m_mem[d] = m_mem[r];
        return;
    }

    // ADD Rd, Rr: 0000 11rd dddd rrrr
    if ((op & 0xFC00) == 0x0C00) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        uint8_t r = static_cast<uint8_t>(((op >> 5) & 0x10) | (op & 0x0F));
        uint16_t sum = static_cast<uint16_t>(m_mem[d]) + static_cast<uint16_t>(m_mem[r]);
        m_mem[d] = static_cast<uint8_t>(sum & 0xFF);
        updateZn(m_mem[d]);
        if (sum > 0xFF) m_mem[SREG_ADDR] |= SREG_C; else m_mem[SREG_ADDR] &= ~SREG_C;
        return;
    }

    // SUB Rd, Rr: 0001 10rd dddd rrrr
    if ((op & 0xFC00) == 0x1800) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        uint8_t r = static_cast<uint8_t>(((op >> 5) & 0x10) | (op & 0x0F));
        uint8_t diff = static_cast<uint8_t>(m_mem[d] - m_mem[r]);
        if (m_mem[r] > m_mem[d]) m_mem[SREG_ADDR] |= SREG_C; else m_mem[SREG_ADDR] &= ~SREG_C;
        m_mem[d] = diff;
        updateZn(diff);
        return;
    }

    // EOR Rd, Rr: 0010 01rd dddd rrrr
    if ((op & 0xFC00) == 0x2400) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        uint8_t r = static_cast<uint8_t>(((op >> 5) & 0x10) | (op & 0x0F));
        m_mem[d] ^= m_mem[r];
        updateZn(m_mem[d]);
        return;
    }

    // CPI Rd, K: 0011 KKKK dddd KKKK
    if ((op & 0xF000) == 0x3000) {
        uint8_t d = 16 + ((op >> 4) & 0x0F);
        uint8_t k = static_cast<uint8_t>(((op >> 4) & 0xF0) | (op & 0x0F));
        uint8_t diff = static_cast<uint8_t>(m_mem[d] - k);
        updateZn(diff);
        return;
    }

    // DEC Rd: 1001 010d dddd 1010 | INC Rd: 1001 010d dddd 0011
    if ((op & 0xFE0F) == 0x940A) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        m_mem[d] = static_cast<uint8_t>(m_mem[d] - 1);
        updateZn(m_mem[d]);
        return;
    }
    if ((op & 0xFE0F) == 0x9403) {
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        m_mem[d] = static_cast<uint8_t>(m_mem[d] + 1);
        updateZn(m_mem[d]);
        return;
    }

    // BRNE k: 1111 01kk kkkk k001 | BREQ k: 1111 00kk kkkk k001
    if ((op & 0xFC07) == 0xF401 || (op & 0xFC07) == 0xF001) {
        bool isBrne = (op & 0x0400) != 0;
        bool zero = (m_mem[SREG_ADDR] & SREG_Z) != 0;
        if ((isBrne && !zero) || (!isBrne && zero)) {
            int8_t k = static_cast<int8_t>((op >> 3) & 0x7F);
            if (k & 0x40) k |= static_cast<int8_t>(0x80);
            m_pc = static_cast<uint16_t>((static_cast<int32_t>(m_pc) + k) & 0x3FFF);
            m_cycles += 1;
        }
        return;
    }

    // 32-bit JMP/CALL: 1001 010k kkkk 110k (JMP) | 111k (CALL)
    if ((op & 0xFE0C) == 0x940C) {
        uint16_t low = (m_pc < FLASH_SIZE_WORDS) ? m_flash[m_pc++] : 0;
        bool isCall = (op & 0x0002) != 0;
        if (isCall) {
            push16(m_pc);
            m_cycles += 2;
        }
        m_pc = static_cast<uint16_t>(low & 0x3FFF);
        m_cycles += 2;
        return;
    }

    // 32-bit STS/LDS: 1001 001d dddd 0000 (STS) | 1001 000d dddd 0000 (LDS)
    if ((op & 0xFC0F) == 0x9000) {
        uint16_t addr = (m_pc < FLASH_SIZE_WORDS) ? m_flash[m_pc++] : 0;
        uint8_t d = static_cast<uint8_t>((op >> 4) & 0x1F);
        bool isSts = (op & 0x0200) != 0;
        if (addr < SRAM_SIZE_BYTES) {
            if (isSts) m_mem[addr] = m_mem[d];
            else m_mem[d] = m_mem[addr];
        }
        m_cycles += 1;
        return;
    }
}

bool AvrVm::isPortBOutput(int bit) const {
    return (m_mem[0x24] & (1u << bit)) != 0;
}

bool AvrVm::isPortDOutput(int bit) const {
    return (m_mem[0x2A] & (1u << bit)) != 0;
}

double AvrVm::getPortBVoltage(int bit) const {
    if (!isPortBOutput(bit)) return 0.0;
    return ((m_mem[0x25] & (1u << bit)) != 0) ? 5.0 : 0.0;
}

double AvrVm::getPortDVoltage(int bit) const {
    if (!isPortDOutput(bit)) return 0.0;
    return ((m_mem[0x2B] & (1u << bit)) != 0) ? 5.0 : 0.0;
}

} // namespace ped
