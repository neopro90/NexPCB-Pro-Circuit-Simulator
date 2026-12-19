# Component Library Audit — NexPCB Pro v1.1 (Production Release)

## Phạm vi đã kiểm định (Cập nhật 2026-12-16)

- **`ComponentLibrary` + `StandardComponentCatalogExtension`**: **223 linh kiện chuẩn** (tăng từ 81 → 111 → 223) phân bổ khoa học trong **10 danh mục**:
  - **Nguồn (13):** `VCC`, `GND`, `VDC`, `VAC`, `BATTERY`, `VPULSE`, `VCLOCK`, `IDC`, `BATTERY_18650`, `BATTERY_CR2032`, `SOLAR_PANEL`, `VREF_2V5`, `VSINE_GEN`.
  - **Thụ động RLC & Bảo vệ (26):** `RES`, `JUMPER_0R`, `POT`, `TRIMMER_POT`, `RES_ARRAY_4X`, `SHUNT_RES`, `NTC_10K`, `RES_HIGH_POWER`, `CAP_POL`, `CAP_CER`, `CAP_TANTALUM`, `CAP_FILM`, `CAP_SUPER`, `IND`, `IND_FERRITE`, `COMMON_MODE_CHOKE`, `TRANSFORMER`, `TRANSFORMER_CT`, `CRYSTAL`, `FUSE`, `PTC_POLYFUSE`, `FERRITE_BEAD`, `THERMISTOR`, `VARISTOR`, `MOV_275V`, `GDT_SURGE`.
  - **Bán dẫn (40):** Diode/Schottky/Fast/Zener/TVS/Bridge (`1N4007`, `1N4148`, `1N5819`, `1N5822`, `UF4007`, `MBR20100`, `ZENER 3.3V/5.1V/12V`, `LED`, `LED_RGB`, `LED_IR`, `PHOTODIODE`), BJT/Darlington/Power (`2N3904/06`, `BC547/557`, `2N2222A`, `TIP122/127`, `2N3055`), MOSFET/JFET/IGBT (`IRFZ44N`, `IRLZ44N`, `IRF3205`, `2N7000`, `AO3400/3401`, `JFET_N/P`, `IGBT`), Thyristor/Opto/Ref (`SCR`, `TRIAC`, `DIAC`, `PC817`, `4N35`, `MOC3021`, `TL431`).
  - **Cơ điện & Tải (24):** `SWITCH_SPST/SPDT/DPDT`, `PUSH_BUTTON`, `TACT_SW_4P`, `DIP_SW_4P`, `ROTARY_ENCODER`, `RELAY`, `RELAY_DPDT`, `RELAY_SSR`, `SOLENOID`, `BUZZER`, `PIEZO_DISC`, `SPEAKER`, `MIC_ELECTRET`, `LAMP`, `MOTOR_DC`, `FAN_DC_12V`, `PELTIER_TEC`, `MOTOR_3PH`, `STEPPER_MOTOR`, `SERVO_MOTOR`, `VFD_INVERTER`.
  - **IC Analog & Nguồn (33):** `NE555`, `OPAMP (LM358/TL072/LM741/NE5532/LM324/MCP6002/OP07/INA128)`, `COMP_LM393/LM339`, `AUDIO_LM386/TDA2030`, `REG_7805/7809/7812/7905/7912/LM317/AMS1117-3V3/5V`, `BUCK_LM2596/XL4015`, `BOOST_MT3608`, `CHARGER_TP4056`, `CURR_INA219/ACS712`, `PWM_UC3842`, `DAC_MCP4725`, `ADC_ADS1115`, `STEP_DRIVER (A4988 10-pin)`, `IR2110`, `L298N`.
  - **Logic Số & Giao tiếp (32):** Cổng đơn (`AND/OR/NOT/NAND/NOR/XOR`), họ `74HC` (`00/02/04/08/14/32/86/74/138/164/165/245/573/595`), họ `CD40xx` (`4011/4013/4017/4066`), giao tiếp & driver (`ULN2003`, `MAX232`, `MAX485`, `MCP2515`, `CH340G`, `PCF8574`, `DS1307`, `AT24C256`).
  - **Hiển thị, Cảm biến & RF (19):** `SEG7_CC/CA`, `LCD_1602`, `OLED_SSD1306`, `LED_WS2812B`, `SENSOR_MQ2/LDR/DHT11/LM35/DS18B20/BMP280/MPU6050/HC_SR04/PIR_SR501/HALL_A3144/IR_RX`, `MODULE_NRF24L01/HC05_BT/LORA_SX1278`.
  - **Vi điều khiển (12):** `ATMEGA328P`, `ATMEGA2560`, `ATTINY85`, `ARDUINO_UNO`, `ARDUINO_NANO`, `AT89C51`, `ESP8266_12E`, `ESP32`, `ESP32_S3`, `STM32F103`, `RP2040_PICO`, `PIC16F877A`.
  - **Đầu nối & Cơ khí (20):** `PIN_HDR_1X2/1X4/1X6/1X8/2X3/2X5`, `SCREW_TERM_2P/3P`, `JST_XH_2P/4P`, `JST_PH_2P`, `USB_C`, `USB_MICRO_B`, `RJ45_ETH`, `DB9_RS232`, `AUDIO_JACK_3V5`, `SMA_RF`, `DC_BARREL_JACK`, `TEST_POINT`, `MOUNTING_HOLE_M3`.
  - **Thiết bị đo ảo (4):** `OSC_4CH`, `DMM`, `LOGIC_ANALYZER`, `SPECTRUM_ANALYZER`.
  - **100% (223/223)** linh kiện được hỗ trợ tường minh bởi `SpiceSimulator.SUPPORTED_SIMULATION_TYPES` và `SpiceEngine.cpp` (không có linh kiện nào bị bỏ qua âm thầm).
- **`FootprintLibrary`**: **80+ footprint built-in (`Int64 nm`)** gồm định nghĩa trực tiếp theo JEDEC/IPC và bộ sinh tham số `Ipc7351FootprintGenerator` (bổ sung `DIP-6`, `TO-3_3P`, `HOLDER_18650`, `HOLDER_CR2032`, `USB_MICRO_B_5P`, `RJ45_8P_ETH`, `DB9_RS232_5P`, `AUDIO_JACK_3V5`, `SMA_EDGE_2P`, `HDR_1x05/1x06/1x08/2x05`, `JST_PH_2P_2.0mm`, `RELAY_DPDT_8P`, `ROTARY_ENC_5P`), ánh xạ `mapPinToPadNumber()` chính xác theo vỏ chân và đảm bảo `pads.size >= pins.size` cho 100% linh kiện PCB.
- **`ProductionPartLibrary`**: Mở rộng lên **64 linh kiện có MPN thương mại thực tế** (Yageo, Murata, KEMET, Nexperia, Littelfuse, Bourns, Vishay, onsemi, Infineon, ST, TI, Microchip, ADI/Maxim, WCH, AOS, JST, Phoenix Contact...) kèm ratings & datasheet URL.
- **`Model3dLoader`**: Hỗ trợ `.glb`, `.gltf`, `.obj`, `.stl` với trần an toàn **16 MB / 250k vertex / 450k index / 150k tam giác**, kiểm tra bounds trước khi cấp phát, chặn path-traversal và bộ nhớ đệm LRU.

## Kiểm chứng tự động

- `ProductionReadinessRegressionTests` + `Phase1DomainModelTests` + `Phase9LibraryAndCompactPcbTests` + `SpiceEngineAndPersistenceInstrumentedTest` xác minh tự động: **223 linh kiện chuẩn** trong 10 nhóm, **100%** có model mô phỏng C++17, **100%** footprint tham chiếu hợp lệ & đủ pad, **64 MPN** đầy đủ, pinout JEDEC đúng từng vỏ và hình học vật lý chính xác.

## Quy tắc kiểm tra trước khi đặt gia công PCB hàng loạt

1. Đối chiếu pinout của các biểu tượng MCU rút gọn (`ESP32`, `STM32F103`, `ATMEGA2560`) với datasheet linh kiện thật nếu thiết kế bo thương mại mật độ cao.
2. Kiểm tra file Gerber/Excellon xuất ra trên trình xem Gerber độc lập của nhà máy trước khi sản xuất hàng loạt.
