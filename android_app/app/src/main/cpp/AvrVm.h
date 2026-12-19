#ifndef PED_AVR_VM_H
#define PED_AVR_VM_H

#include <array>
#include <cstdint>
#include <string>
#include <vector>

namespace ped {

/**
 * Self-contained AVR (ATmega328P / Arduino Uno) Virtual Machine & Intel HEX Loader.
 * Parses standard Intel .hex records (:LLAAAATTDD...CC with checksum verification),
 * executes AVR 16-bit/32-bit machine instructions, and exposes real GPIO pin states
 * (PORTB/DDRB -> D8..D13, PORTD/DDRD -> D0..D7, PORTC/DDRC -> A0..A5) for MNA coupling.
 */
class AvrVm {
public:
    static constexpr size_t FLASH_SIZE_WORDS = 16384; // 32 KB Flash
    static constexpr size_t SRAM_SIZE_BYTES = 2304;   // 32 regs + 64 I/O + 160 ext I/O + 2048 SRAM

    AvrVm();
    void reset();

    bool loadHex(const std::string& hexContent, std::string& outError);
    bool isLoaded() const { return m_loaded; }

    void stepCycles(uint64_t cycles);

    // Pin voltages in Volts (0.0V or 5.0V if output, high-Z if input)
    double getPortBVoltage(int bit) const; // bit 0..5 -> D8..D13 (bit 5 = D13, bit 1 = D9)
    double getPortDVoltage(int bit) const; // bit 0..7 -> D0..D7 (bit 2 = D2)
    bool isPortBOutput(int bit) const;
    bool isPortDOutput(int bit) const;

    uint16_t getPc() const { return m_pc; }
    uint64_t getCycleCount() const { return m_cycles; }
    uint8_t getPortB() const { return m_mem[0x25]; }
    uint8_t getDdrB() const { return m_mem[0x24]; }
    uint8_t getPortD() const { return m_mem[0x2B]; }
    uint8_t getDdrD() const { return m_mem[0x2A]; }
    size_t getLoadedBytes() const { return m_loadedBytes; }

private:
    std::vector<uint16_t> m_flash;
    std::array<uint8_t, SRAM_SIZE_BYTES> m_mem{};
    uint16_t m_pc = 0;
    uint64_t m_cycles = 0;
    size_t m_loadedBytes = 0;
    bool m_loaded = false;

    uint16_t getSp() const;
    void setSp(uint16_t sp);
    void push16(uint16_t val);
    uint16_t pop16();
    void updateZn(uint8_t res);
    void executeOne();
};

} // namespace ped

#endif // PED_AVR_VM_H
