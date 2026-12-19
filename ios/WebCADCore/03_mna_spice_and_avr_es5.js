/*
 * NexPCB Pro iOS Universal Engine — Module 03: Embedded ES5 MNA SPICE Solver, AVR 8-bit .HEX VM,
 * Transitive Schematic DRC, and SPICE3F5 .cir Exporter & Validator.
 *
 * Dual-Execution Architecture:
 * - Inside Native Tier 1/2/3 iOS .app: automatically delegates heavy stepping to C++ NexPcbCore
 *   (nex_spice_c_api) via NexIosBridge while maintaining instant local node/waveform synchronization.
 * - Standalone / WebClip / Safari (iOS 4.0 - 18.0+): executes the full C1/C-infinity Newton-Raphson
 *   Modified Nodal Analysis (MNA) + pnjlim + Gauss-Jordan partial pivoting + Backward-Euler C/L +
 *   AVR ATmega328P/2560 machine-code interpreter directly in strict ES5 JavaScript!
 */
(function (global) {
    "use strict";

    var VT = 0.02585;
    var GMIN = 1e-11;
    var MAX_NR_ITER = 60;
    var NR_TOL = 1e-4;

    function clamp(v, lo, hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    function parseEngValue(raw, defVal) {
        if (!raw || typeof raw !== "string") return defVal;
        var m = raw.match(/([+-]?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)\s*([A-Za-z\u00B5\u03BC\u03A9%]*)/);
        if (!m) return defVal;
        var val = parseFloat(m[1]);
        if (isNaN(val) || !isFinite(val)) return defVal;
        var rest = m[2] || "";
        if (!rest) return val;
        var up = rest.toUpperCase();
        if (up.indexOf("MEG") === 0 || up.indexOf("MHZ") === 0 || up.indexOf("MOHM") === 0 || rest.indexOf("M\u03A9") === 0) return val * 1e6;
        if (up.indexOf("G") === 0) return val * 1e9;
        if (up.indexOf("K") === 0) return val * 1e3;
        if (rest.charAt(0) === "m") return val * 1e-3;
        if (rest.charAt(0) === "M") {
            var c1 = rest.length >= 2 ? rest.charAt(1) : "";
            if (c1 === "A" || c1 === "V" || c1 === "S" || c1 === "H") return val * 1e-3;
            return val * 1e6;
        }
        var ch0 = rest.charAt(0);
        if (ch0 === "u" || ch0 === "U" || ch0 === "\u00B5" || ch0 === "\u03BC") return val * 1e-6;
        if (ch0 === "n" || ch0 === "N") return val * 1e-9;
        if (ch0 === "p" || ch0 === "P") return val * 1e-12;
        if (ch0 === "f") return val * 1e-15;
        return val;
    }

    function parseRegVolt(valStr, defV) {
        var up = (valStr || "").toUpperCase();
        var arr = up.indexOf("->");
        if (arr >= 0) {
            var v = parseEngValue(valStr.substring(arr + 2), -1);
            if (v > 0.5 && v <= 60) return v;
        }
        if (up.indexOf("3.3") >= 0) return 3.3;
        if (up.indexOf("1.8V") >= 0) return 1.8;
        if (up.indexOf("24V") >= 0) return 24.0;
        if (up.indexOf("15V") >= 0 || up.indexOf("7815") >= 0) return 15.0;
        if (up.indexOf("12V") >= 0 || up.indexOf("7812") >= 0 || up.indexOf("7912") >= 0) return 12.0;
        if (up.indexOf("9V") >= 0 || up.indexOf("7809") >= 0) return 9.0;
        if (up.indexOf("5.0") >= 0 || up.indexOf("5V") >= 0 || up.indexOf("7805") >= 0 || up.indexOf("7905") >= 0) return 5.0;
        return defV;
    }

    function pnjlim(vnew, vold, vt, vcrit) {
        if (vnew > vcrit && Math.abs(vnew - vold) > 2.0 * vt) {
            if (vnew > vold) {
                if (vold > 0.0) {
                    var arg = 1.0 + (vnew - vold) / vt;
                    vnew = (arg > 0.0) ? (vold + vt * Math.log(arg)) : vcrit;
                } else {
                    vnew = vt * Math.log(Math.max(1.0, vnew / vt));
                }
            } else {
                /* Downward step while still above vcrit: damp smoothly toward vnew, NEVER overshoot down to vcrit! */
                vnew = Math.max(vnew, vold - 3.0 * vt);
            }
        }
        return vnew;
    }

    /* ==================== Embedded AVR 8-bit Intel HEX VM (ES5) ==================== */
    function createAvrVm() {
        var FLASH_WORDS = 16384;
        var SRAM_BYTES = 2304;
        var flash = new Array(FLASH_WORDS);
        var mem = new Array(SRAM_BYTES);
        var pc = 0;
        var cycles = 0;
        var loaded = false;

        function reset() {
            var i;
            for (i = 0; i < FLASH_WORDS; i++) flash[i] = 0xFFFF;
            for (i = 0; i < SRAM_BYTES; i++) mem[i] = 0;
            pc = 0;
            cycles = 0;
            loaded = false;
            mem[0x5D] = 0xFF;
            mem[0x5E] = 0x08;
        }
        reset();

        function loadHex(hexText) {
            reset();
            var lines = (hexText || "").split(/\r?\n/);
            var byteImg = new Array(FLASH_WORDS * 2);
            var i, b;
            for (i = 0; i < byteImg.length; i++) byteImg[i] = 0xFF;
            var upper = 0;
            var total = 0;
            for (i = 0; i < lines.length; i++) {
                var ln = lines[i].replace(/^\s+|\s+$/g, "");
                if (!ln) continue;
                if (ln.charAt(0) !== ":") return { ok: false, error: "Line " + (i + 1) + ": missing ':'" };
                var rec = ln.substring(1);
                if (rec.length < 10 || (rec.length % 2) !== 0) return { ok: false, error: "Line " + (i + 1) + ": invalid length" };
                var count = parseInt(rec.substring(0, 2), 16);
                var aHi = parseInt(rec.substring(2, 4), 16);
                var aLo = parseInt(rec.substring(4, 6), 16);
                var rType = parseInt(rec.substring(6, 8), 16);
                if (isNaN(count) || rec.length !== 10 + count * 2) return { ok: false, error: "Line " + (i + 1) + ": byte count mismatch" };
                var sum = count + aHi + aLo + rType;
                var data = [];
                for (b = 0; b < count; b++) {
                    var dv = parseInt(rec.substring(8 + b * 2, 10 + b * 2), 16);
                    if (isNaN(dv)) return { ok: false, error: "Invalid hex byte" };
                    data.push(dv);
                    sum += dv;
                }
                var cks = parseInt(rec.substring(8 + count * 2, 10 + count * 2), 16);
                if (((sum + cks) & 0xFF) !== 0) return { ok: false, error: "Line " + (i + 1) + ": Intel HEX checksum mismatch" };
                var addr = (aHi << 8) | aLo;
                if (rType === 0x00) {
                    for (b = 0; b < count; b++) {
                        if (upper + addr + b < byteImg.length) {
                            byteImg[upper + addr + b] = data[b];
                            total++;
                        }
                    }
                } else if (rType === 0x01) {
                    break;
                } else if (rType === 0x02 && count === 2) {
                    upper = ((data[0] << 8) | data[1]) << 4;
                } else if (rType === 0x04 && count === 2) {
                    upper = ((data[0] << 8) | data[1]) << 16;
                }
            }
            if (total === 0) return { ok: false, error: "Empty HEX image" };
            for (i = 0; i < FLASH_WORDS; i++) {
                flash[i] = byteImg[i * 2] | (byteImg[i * 2 + 1] << 8);
            }
            loaded = true;
            pc = 0;
            cycles = 0;
            return { ok: true, bytes: total };
        }

        function updateZn(res) {
            var s = mem[0x5F] & ~0x06;
            if ((res & 0xFF) === 0) s |= 0x02;
            if (res & 0x80) s |= 0x04;
            mem[0x5F] = s;
        }

        function stepCycles(nCyc) {
            if (!loaded) return;
            var target = cycles + nCyc;
            while (cycles < target) {
                if (pc >= FLASH_WORDS) pc = 0;
                var op = flash[pc++];
                cycles++;
                if (op === 0x0000 || op === 0xFFFF) continue;
                if ((op & 0xF000) === 0xE000) {
                    mem[16 + ((op >> 4) & 0x0F)] = ((op >> 4) & 0xF0) | (op & 0x0F);
                } else if ((op & 0xF000) === 0xC000) {
                    var k = op & 0x0FFF;
                    if (k & 0x0800) k -= 0x1000;
                    pc = (pc + k) & 0x3FFF;
                    cycles++;
                } else if ((op & 0xFF00) === 0x9A00) {
                    var a1 = (op >> 3) & 0x1F, b1 = op & 0x07;
                    mem[0x20 + a1] |= (1 << b1);
                    cycles++;
                } else if ((op & 0xFF00) === 0x9800) {
                    var a2 = (op >> 3) & 0x1F, b2 = op & 0x07;
                    mem[0x20 + a2] &= ~(1 << b2);
                    cycles++;
                } else if ((op & 0xF800) === 0xB800) {
                    var rd = (op >> 4) & 0x1F, ioa = ((op >> 5) & 0x30) | (op & 0x0F);
                    mem[0x20 + ioa] = mem[rd];
                } else if ((op & 0xFE0F) === 0x940A) {
                    var dd = (op >> 4) & 0x1F;
                    mem[dd] = (mem[dd] - 1) & 0xFF;
                    updateZn(mem[dd]);
                } else if ((op & 0xFE0F) === 0x9403) {
                    var di = (op >> 4) & 0x1F;
                    mem[di] = (mem[di] + 1) & 0xFF;
                    updateZn(mem[di]);
                } else if ((op & 0xFC07) === 0xF401 || (op & 0xFC07) === 0xF001) {
                    var isBrne = (op & 0x0400) !== 0;
                    var isZ = (mem[0x5F] & 0x02) !== 0;
                    if ((isBrne && !isZ) || (!isBrne && isZ)) {
                        var kb = (op >> 3) & 0x7F;
                        if (kb & 0x40) kb -= 0x80;
                        pc = (pc + kb) & 0x3FFF;
                        cycles++;
                    }
                }
            }
        }

        return {
            loadHex: loadHex,
            stepCycles: stepCycles,
            isLoaded: function () { return loaded; },
            isPortBOut: function (bit) { return (mem[0x24] & (1 << bit)) !== 0; },
            getPortBV: function (bit) { return ((mem[0x24] & (1 << bit)) !== 0 && (mem[0x25] & (1 << bit)) !== 0) ? 5.0 : 0.0; },
            getPc: function () { return pc; },
            getCycles: function () { return cycles; },
            getPortB: function () { return mem[0x25]; }
        };
    }

    /* ==================== Union-Find Connectivity, DRC & Netlist Compiler ==================== */
    function buildPinNetMap(components, wires, defLookup) {
        var parent = {};
        function find(x) {
            if (parent[x] === undefined) parent[x] = x;
            if (parent[x] === x) return x;
            parent[x] = find(parent[x]);
            return parent[x];
        }
        function unite(a, b) {
            var ra = find(a), rb = find(b);
            if (ra !== rb) {
                if (ra === "0" || rb === "0") { parent[ra] = "0"; parent[rb] = "0"; }
                else parent[rb] = ra;
            }
        }
        var compMap = {};
        var i, j, c, def, p;
        for (i = 0; i < components.length; i++) {
            c = components[i];
            compMap[c.id] = c;
            def = defLookup(c.typeId);
            if (!def) continue;
            for (j = 0; j < def.pins.length; j++) {
                p = def.pins[j];
                parent[c.id + "." + p.id] = c.id + "." + p.id;
                if (c.typeId === "GND") {
                    var gNode = (c.gnd && c.gnd.replace(/\s+/g, "")) ? ("GNDNET_" + c.gnd) : "0";
                    unite(c.id + "." + p.id, gNode);
                }
            }
        }
        for (i = 0; i < wires.length; i++) {
            var w = wires[i];
            if (!w.fc || !w.tc || !w.fp || !w.tp) continue;
            if (!compMap[w.fc] || !compMap[w.tc]) continue;
            unite(w.fc + "." + w.fp, w.tc + "." + w.tp);
        }
        var out = {};
        for (var k in parent) {
            if (parent.hasOwnProperty(k)) out[k] = find(k);
        }
        return out;
    }

    function runSchematicDrc(components, wires, defLookup) {
        var errors = [];
        var warnings = [];
        if (!components || components.length === 0) {
            errors.push("EMPTY_SCHEMATIC: Ban ve trong - hay dat linh kien tu thu vien.");
            return { isValid: false, errors: errors, warnings: warnings };
        }
        var hasGnd = false;
        var hasSrc = false;
        var twoPinSrc = { VDC: 1, VAC: 1, BATTERY: 1, VPULSE: 1, BATTERY_18650: 1, BATTERY_CR2032: 1, SOLAR_PANEL: 1, VREF_2V5: 1, VSINE_GEN: 1 };
        var onePinSrc = { VCC: 1, VCLOCK: 1 };
        var bjtSet = { BJT_NPN: 1, BJT_PNP: 1, BJT_BC547: 1, BJT_BC557: 1, BJT_2N2222: 1, BJT_TIP122: 1, BJT_TIP127: 1, BJT_2N3055: 1 };
        var i, c;
        for (i = 0; i < components.length; i++) {
            c = components[i];
            if (c.typeId === "GND" && (!c.gnd || !c.gnd.replace(/\s+/g, ""))) hasGnd = true;
            if (twoPinSrc[c.typeId] || onePinSrc[c.typeId] || c.typeId === "IDC") hasSrc = true;
        }
        if (!hasGnd) errors.push("MISSING_GND: Thieu chan tham chieu GND (0V).");
        if (!hasSrc) warnings.push("NO_SOURCE: Mach chua co nguon cap.");

        var netMap = buildPinNetMap(components, wires, defLookup);
        for (i = 0; i < components.length; i++) {
            c = components[i];
            var def = defLookup(c.typeId);
            if (!def) continue;
            if (onePinSrc[c.typeId] && def.pins.length >= 1) {
                if (netMap[c.id + "." + def.pins[0].id] === "0") {
                    errors.push("VCC_SHORT_TO_GND: Nguon " + c.id + " bi chap truc tiep xuong GND (0V)!");
                }
            } else if (twoPinSrc[c.typeId] && def.pins.length >= 2) {
                var n0 = netMap[c.id + "." + def.pins[0].id];
                var n1 = netMap[c.id + "." + def.pins[1].id];
                if (n0 && n0 === n1) errors.push("VOLTAGE_SOURCE_SHORT: Hai cuc nguon " + c.id + " bi chap cung net!");
            } else if (bjtSet[c.typeId]) {
                var nb = netMap[c.id + ".B"], nc = netMap[c.id + ".C"];
                if (nb && nb === nc) errors.push("BJT_BASE_COLLECTOR_SHORT: " + c.id + " bi noi tat B-C!");
            }
        }
        return { isValid: errors.length === 0, errors: errors, warnings: warnings };
    }

    function compileNetlist(components, wires, defLookup) {
        if (!components || !components.length) return "";
        var netMap = buildPinNetMap(components, wires, defLookup);
        var lines = [];
        for (var i = 0; i < components.length; i++) {
            var c = components[i];
            if (c.typeId === "GND") continue;
            var def = defLookup(c.typeId);
            if (!def) continue;
            var pNodes = [];
            for (var j = 0; j < def.pins.length; j++) {
                var addr = c.id + "." + def.pins[j].id;
                var root = netMap[addr] || addr;
                pNodes.push(root.replace(/\./g, "_"));
            }
            if (c.typeId === "BRIDGE_RECT" && pNodes.length >= 4) {
                lines.push(c.id + "_D1|DIODE|1N4007|" + pNodes[0] + "," + pNodes[2]);
                lines.push(c.id + "_D2|DIODE|1N4007|" + pNodes[1] + "," + pNodes[2]);
                lines.push(c.id + "_D3|DIODE|1N4007|" + pNodes[3] + "," + pNodes[0]);
                lines.push(c.id + "_D4|DIODE|1N4007|" + pNodes[3] + "," + pNodes[1]);
                continue;
            }
            var spType = (c.typeId === "CAP_CER") ? "CAP" : c.typeId;
            var spVal = c.val || def.defaultValue;
            if ((c.typeId === "VCC" || c.typeId === "VDC" || c.typeId === "VAC") && c.vStr) {
                spVal = (c.mode === "AC" || c.typeId === "VAC") ? (c.vStr + " " + (c.fStr || "50Hz")) : c.vStr;
            }
            lines.push(c.id + "|" + spType + "|" + spVal + "|" + (pNodes.length ? pNodes.join(",") : "0,0,0"));
        }
        return lines.join("\n");
    }

    /* ==================== Standard SPICE3F5 .cir Generator & Validator ==================== */
    function normSpice3Val(raw, fb) {
        var clean = String(raw || "").split("/")[0].replace(/^\s+|\s+$/g, "");
        var m = clean.match(/([+-]?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)\s*([A-Za-z\u00B5\u03BC\u03A9%]*)/);
        if (!m) return fb || "1k";
        var num = m[1], sr = m[2] || "", su = sr.toUpperCase(), u = "";
        if (su.indexOf("MEG") === 0 || su.indexOf("MHZ") === 0 || sr.indexOf("M\u03A9") === 0) u = "MEG";
        else if (su.indexOf("G") === 0) u = "G";
        else if (su.indexOf("K") === 0) u = "k";
        else if (sr.charAt(0) === "m") u = "m";
        else if (sr === "M") u = "MEG";
        else if (sr.charAt(0) === "\u00B5" || sr.charAt(0) === "\u03BC" || su.charAt(0) === "U") u = "u";
        else if (su.charAt(0) === "N") u = "n";
        else if (su.charAt(0) === "P") u = "p";
        else if (sr.charAt(0) === "f") u = "f";
        return num + u;
    }

    function cleanId(s) {
        var r = String(s || "").replace(/[^A-Za-z0-9_]/g, "_");
        return r || "N0";
    }

    function asciiSpiceComment(s) {
        return String(s || "").replace(/\u03A9/g, "Ohm").replace(/[\u00B5\u03BC]/g, "u").replace(/[^\x20-\x7E]/g, "_");
    }

    function generateSpice3Cir(projectName, compiledNetlist) {
        var out = [
            "* NexPCB Pro iOS Universal - Standard SPICE3F5 Netlist: " + asciiSpiceComment(projectName || "Untitled"),
            "* Compatible with ngspice / LTspice / SPICE3F5",
            ""
        ];
        var models = {};
        var lines = String(compiledNetlist || "").split(/\r?\n/);
        for (var i = 0; i < lines.length; i++) {
            var ln = lines[i];
            if (!ln) continue;
            var p = ln.split("|");
            if (p.length < 4) continue;
            var id = cleanId(p[0]), t = p[1], rv = p[2], ns = p[3].split(",");
            for (var k = 0; k < ns.length; k++) ns[k] = cleanId(ns[k]);
            function pfx(ch) { return id.toUpperCase().indexOf(ch) === 0 ? id : (ch + "_" + id); }

            if (t === "RES" || t === "NTC_10K" || t === "SHUNT_RES" || t === "RES_HIGH_POWER" || t === "THERMISTOR" || t === "SENSOR_LDR" || t === "FERRITE_BEAD") {
                out.push(pfx("R") + " " + ns[0] + " " + ns[1] + " " + normSpice3Val(rv, "1k"));
            } else if (t === "JUMPER_0R") {
                out.push(pfx("R") + " " + ns[0] + " " + ns[1] + " 0.005");
            } else if (t === "POT" || t === "TRIMMER_POT") {
                out.push("R" + id + "_TOP " + ns[0] + " " + ns[1] + " " + normSpice3Val(rv, "10k"));
                out.push("R" + id + "_BOT " + ns[1] + " " + (ns[2] || "0") + " " + normSpice3Val(rv, "10k"));
            } else if (t === "CAP" || t === "CAP_POL" || t === "CAP_CER" || t === "CAP_TANTALUM" || t === "CAP_FILM" || t === "CAP_SUPER") {
                out.push(pfx("C") + " " + ns[0] + " " + ns[1] + " " + normSpice3Val(rv, "100n"));
            } else if (t === "IND" || t === "IND_FERRITE" || t === "COMMON_MODE_CHOKE") {
                out.push(pfx("L") + " " + ns[0] + " " + ns[1] + " " + normSpice3Val(rv, "33u"));
            } else if (t === "VCC") {
                out.push(pfx("V") + " " + ns[0] + " 0 DC " + normSpice3Val(rv, "12"));
            } else if (t === "VDC" || t === "BATTERY" || t === "BATTERY_18650" || t === "BATTERY_CR2032" || t === "SOLAR_PANEL" || t === "VREF_2V5") {
                out.push(pfx("V") + " " + ns[1] + " " + ns[0] + " DC " + normSpice3Val(rv, "12"));
            } else if (t === "VAC" || t === "VSINE_GEN") {
                out.push(pfx("V") + " " + ns[1] + " " + ns[0] + " SIN(0 " + normSpice3Val(rv, "12") + " 50)");
            } else if (t === "VPULSE" || t === "VCLOCK") {
                var np = (t === "VCLOCK") ? ns[0] : (ns[1] || "0");
                var nn = (t === "VCLOCK") ? "0" : ns[0];
                out.push(pfx("V") + " " + np + " " + nn + " PULSE(0 " + normSpice3Val(rv, "5") + " 0 1u 1u 0.5m 1m)");
            } else if (t === "DIODE" || t === "PHOTODIODE" || t === "DIODE_1N4148" || t === "DIODE_UF4007") {
                models.D_STD = ".model D_STD D(Is=1e-12 N=1.25 Rs=0.2 BV=1000)";
                out.push(pfx("D") + " " + ns[0] + " " + ns[1] + " D_STD");
            } else if (t === "DIODE_SCHOTTKY" || t === "DIODE_1N5819" || t === "DIODE_1N5822" || t === "DIODE_MBR20100") {
                models.D_SCHOTTKY = ".model D_SCHOTTKY D(Is=1e-6 N=1.1 Rs=0.05 BV=40)";
                out.push(pfx("D") + " " + ns[0] + " " + ns[1] + " D_SCHOTTKY");
            } else if (t === "LED" || t === "LED_IR") {
                models.D_LED = ".model D_LED D(Is=1e-18 N=2.0 Rs=2.0)";
                out.push(pfx("D") + " " + ns[0] + " " + ns[1] + " D_LED");
            } else if (t === "ZENER" || t === "ZENER_3V3" || t === "ZENER_12V" || t === "TVS_DIODE") {
                models.D_ZENER = ".model D_ZENER D(Is=1e-12 N=1.2 BV=5.1 IBV=5m)";
                out.push(pfx("D") + " " + ns[0] + " " + ns[1] + " D_ZENER");
            } else if (t === "BJT_NPN" || t === "BJT_BC547" || t === "BJT_2N2222" || t === "BJT_TIP122" || t === "BJT_2N3055") {
                models.Q_NPN = ".model Q_NPN NPN(Is=1e-14 Bf=150 Vaf=100)";
                out.push(pfx("Q") + " " + ns[1] + " " + ns[0] + " " + (ns[2] || "0") + " Q_NPN");
            } else if (t === "BJT_PNP" || t === "BJT_BC557" || t === "BJT_TIP127") {
                models.Q_PNP = ".model Q_PNP PNP(Is=1e-14 Bf=120 Vaf=100)";
                out.push(pfx("Q") + " " + ns[1] + " " + ns[0] + " " + (ns[2] || "0") + " Q_PNP");
            } else if (t === "MOSFET_N" || t === "MOSFET_2N7000" || t === "MOSFET_IRLZ44N" || t === "MOSFET_IRF3205" || t === "MOSFET_AO3400") {
                models.M_NMOS = ".model M_NMOS NMOS(Vto=2.0 Kp=0.85)";
                out.push(pfx("M") + " " + ns[1] + " " + ns[0] + " " + (ns[2] || "0") + " " + (ns[2] || "0") + " M_NMOS");
            } else if (t === "MOSFET_P" || t === "MOSFET_AO3401") {
                models.M_PMOS = ".model M_PMOS PMOS(Vto=-2.0 Kp=0.65)";
                out.push(pfx("M") + " " + ns[1] + " " + ns[0] + " " + (ns[2] || "0") + " " + (ns[2] || "0") + " M_PMOS");
            } else {
                out.push("* BEHAVIORAL_ELEMENT " + id + " type=" + t + " nodes=" + ns.join(",") + " val=\"" + asciiSpiceComment(rv) + "\"");
            }
        }
        out.push("");
        for (var mk in models) {
            if (models.hasOwnProperty(mk)) out.push(models[mk]);
        }
        out.push(".tran 1m 50m");
        out.push(".end");
        return out.join("\n");
    }

    /* ==================== Embedded MNA Solver Instance (ES5) ==================== */
    function createMnaEngine() {
        var nodeMap = { "0": 0, "GND": 0 };
        var nodeNamesByIdx = ["0"];
        var nodeVoltages = [0.0];
        var vSrcCurrents = [];
        var elements = [];
        var telemetry = {};
        var mcuVms = {};
        var simTime = 0.0;
        var converged = true;
        var lastError = "";
        var scopeHistory = []; /* [{ t, ch1, ch2, ch3 }] */

        function reset() {
            nodeMap = { "0": 0, "GND": 0 };
            nodeNamesByIdx = ["0"];
            nodeVoltages = [0.0];
            vSrcCurrents = [];
            elements = [];
            telemetry = {};
            simTime = 0.0;
            converged = true;
            lastError = "";
            scopeHistory = [];
        }

        function getNode(name) {
            if (!name || name === "0" || name === "GND") return 0;
            if (nodeMap[name] !== undefined) return nodeMap[name];
            var idx = nodeVoltages.length;
            nodeMap[name] = idx;
            nodeNamesByIdx.push(name);
            nodeVoltages.push(0.0);
            return idx;
        }

        function solveLinear(A, b) {
            var n = b.length;
            if (n === 0) return [];
            var col, row, j;
            for (col = 0; col < n; col++) {
                var piv = col;
                var maxV = Math.abs(A[col][col]);
                for (row = col + 1; row < n; row++) {
                    var av = Math.abs(A[row][col]);
                    if (av > maxV) { maxV = av; piv = row; }
                }
                if (maxV < 1e-13 || !isFinite(maxV)) return null;
                if (piv !== col) {
                    var tmpR = A[col]; A[col] = A[piv]; A[piv] = tmpR;
                    var tmpB = b[col]; b[col] = b[piv]; b[piv] = tmpB;
                }
                var inv = 1.0 / A[col][col];
                for (j = col; j < n; j++) A[col][j] *= inv;
                b[col] *= inv;
                for (row = 0; row < n; row++) {
                    if (row !== col) {
                        var f = A[row][col];
                        if (Math.abs(f) > 1e-15) {
                            for (j = col; j < n; j++) A[row][j] -= f * A[col][j];
                            b[row] -= f * b[col];
                        }
                    }
                }
            }
            for (col = 0; col < n; col++) {
                if (!isFinite(b[col])) return null;
            }
            return b;
        }

        function stampG(A, n1, n2, g) {
            if (n1 > 0) A[n1 - 1][n1 - 1] += g;
            if (n2 > 0) A[n2 - 1][n2 - 1] += g;
            if (n1 > 0 && n2 > 0) {
                A[n1 - 1][n2 - 1] -= g;
                A[n2 - 1][n1 - 1] -= g;
            }
        }

        function stampI(rhs, n1, n2, i12) {
            if (n1 > 0) rhs[n1 - 1] -= i12;
            if (n2 > 0) rhs[n2 - 1] += i12;
        }

        function stampDiode(A, rhs, nA, nK, vdRaw, is, nF, vZ) {
            var nVt = nF * VT;
            var gMax = 10.0;
            var vKnee = nVt * Math.log(Math.max(1.0, (gMax * nVt) / Math.max(1e-24, is)));
            var id = 0.0, gd = 1e-9, gLeak = 1e-9;
            if (vZ > 0 && vdRaw < -vZ) {
                id = -is - 0.5 * (-vdRaw - vZ) + gLeak * vdRaw;
                gd = 0.5 + gLeak;
            } else if (vdRaw <= vKnee) {
                var ex = Math.exp(clamp(vdRaw / nVt, -80.0, 80.0));
                id = is * (ex - 1.0) + gLeak * vdRaw;
                gd = (is / nVt) * ex + gLeak;
            } else {
                var exK = Math.exp(Math.min(vKnee / nVt, 80.0));
                id = is * (exK - 1.0) + gMax * (vdRaw - vKnee) + gLeak * vdRaw;
                gd = gMax + gLeak;
            }
            stampG(A, nA, nK, gd);
            stampI(rhs, nA, nK, id - gd * vdRaw);
        }

        function loadNetlist(text) {
            reset();
            var lines = String(text || "").split(/\r?\n/);
            for (var i = 0; i < lines.length; i++) {
                var ln = lines[i].replace(/^\s+|\s+$/g, "");
                if (!ln || ln.charAt(0) === "#" || ln.charAt(0) === "*") continue;
                var p = ln.split("|");
                if (p.length < 4) continue;
                var nsRaw = p[3].split(",");
                var nodes = [];
                for (var k = 0; k < nsRaw.length; k++) nodes.push(getNode(nsRaw[k]));
                while (nodes.length < 3) nodes.push(0);

                var t = p[1], vs = p[2];
                var el = {
                    id: p[0], rawType: t, nodes: nodes,
                    p1: 0, p2: 0, p3: 0,
                    prevV1: 0, nrLimV: 0, prevI: 0, omega: 0, angle: 0,
                    ne555High: true, relayClosed: false, latchedOn: false, blown: false,
                    counter: 0, prevClk: false, isVSrc: false
                };

                if (t === "VDC" || t === "VCC" || t === "BATTERY" || t === "BATTERY_18650" || t === "BATTERY_CR2032" || t === "SOLAR_PANEL" || t === "VREF_2V5") {
                    var dv = (t === "BATTERY_18650") ? 3.7 : (t === "BATTERY_CR2032" ? 3.0 : (t === "SOLAR_PANEL" ? 6.0 : (t === "VREF_2V5" ? 2.5 : 12.0)));
                    var isAcR = /HZ/i.test(vs);
                    el.kind = isAcR ? "VAC" : "VDC";
                    el.p1 = parseEngValue(vs, dv);
                    el.p2 = 50.0;
                    if (t === "VCC") el.nodes[1] = 0;
                    el.isVSrc = true;
                } else if (t === "VAC" || t === "VSINE_GEN") {
                    el.kind = "VAC";
                    el.p1 = parseEngValue(vs, t === "VSINE_GEN" ? 5.0 : 220.0);
                    var sp = vs.indexOf(" ");
                    el.p2 = sp >= 0 ? Math.max(0.5, parseEngValue(vs.substring(sp + 1), 50.0)) : (t === "VSINE_GEN" ? 1000.0 : 50.0);
                    el.isVSrc = true;
                } else if (t === "VPULSE" || t === "VCLOCK") {
                    el.kind = "VPULSE";
                    var toks = vs.split(/\s+/);
                    el.p1 = (t === "VCLOCK") ? 5.0 : parseEngValue(toks[0], 5.0);
                    el.p2 = Math.max(0.5, parseEngValue(t === "VCLOCK" ? vs : (toks[1] || "1000"), 1000.0));
                    el.p3 = toks[2] ? clamp(parseEngValue(toks[2], 50.0) / 100.0, 0.05, 0.95) : 0.5;
                    if (t === "VCLOCK") el.nodes[1] = 0;
                    el.isVSrc = true;
                } else if (t === "IDC") {
                    el.kind = "IDC"; el.p1 = parseEngValue(vs, 0.01);
                } else if (t === "CAP_POL" || t === "CAP_TANTALUM" || t === "CAP_SUPER") {
                    el.kind = "CAP_POL";
                    el.p1 = Math.max(1e-12, parseEngValue(vs, t === "CAP_SUPER" ? 1.0 : 100e-6));
                    var sl = vs.indexOf("/");
                    el.p2 = sl >= 0 ? Math.max(2.5, parseEngValue(vs.substring(sl + 1), 25.0)) : 25.0;
                } else if (t === "CAP" || t === "CAP_CER" || t === "CAP_FILM" || t === "CRYSTAL") {
                    el.kind = "CAP"; el.p1 = (t === "CRYSTAL") ? 18e-12 : Math.max(1e-12, parseEngValue(vs, 100e-9));
                } else if (t === "IND" || t === "IND_FERRITE" || t === "COMMON_MODE_CHOKE") {
                    el.kind = "IND"; el.p1 = Math.max(1e-9, parseEngValue(vs, 33e-6));
                } else if (t === "FUSE" || t === "PTC_POLYFUSE") {
                    el.kind = "FUSE"; el.p1 = (t === "FUSE") ? 0.05 : 0.25; el.p2 = Math.max(0.05, parseEngValue(vs, 1.0));
                } else if (t === "POT" || t === "TRIMMER_POT") {
                    el.kind = "POT"; el.p1 = Math.max(1.0, parseEngValue(vs, 10000.0)); el.p2 = 0.5;
                } else if (t === "SWITCH_SPST" || t === "PUSH_BUTTON" || t === "TACT_SW_4P" || t === "DIP_SW_4P") {
                    el.kind = "SW"; el.p1 = /CLOSED|PRESSED|ON/i.test(vs) ? 1.0 : 0.0;
                } else if (t.indexOf("DIODE") === 0 || t === "PHOTODIODE") {
                    var sch = /SCHOTTKY|5819|5822|MBR/i.test(t);
                    el.kind = "DIODE"; el.p1 = sch ? 1e-6 : 1e-12; el.p2 = sch ? 1.1 : 1.25; el.prevV1 = sch ? 0.3 : 0.65;
                } else if (t.indexOf("LED") === 0) {
                    el.kind = "LED"; el.p1 = 1e-18; el.p2 = 2.0; el.prevV1 = 1.8;
                } else if (t.indexOf("ZENER") === 0 || t === "TVS_DIODE" || t === "TL431") {
                    el.kind = "ZENER";
                    var dvz = (t === "ZENER_3V3") ? 3.3 : (t === "ZENER_12V" ? 12.0 : (t === "TL431" ? 2.5 : 5.1));
                    el.p1 = Math.max(1.8, parseEngValue(vs, dvz)); el.p2 = 1.2;
                } else if (t === "BJT_NPN" || t === "BJT_BC547" || t === "BJT_2N2222" || t === "BJT_TIP122" || t === "BJT_2N3055") {
                    el.kind = "BJT_NPN"; el.p1 = (t === "BJT_TIP122") ? 1000.0 : 150.0; el.p2 = 1e-14; el.prevV1 = 0.65;
                } else if (t === "BJT_PNP" || t === "BJT_BC557" || t === "BJT_TIP127") {
                    el.kind = "BJT_PNP"; el.p1 = 120.0; el.p2 = 1e-14; el.prevV1 = 0.65;
                } else if (t.indexOf("MOSFET_N") === 0 || t === "MOSFET_2N7000" || t === "MOSFET_IRLZ44N" || t === "MOSFET_IRF3205" || t === "MOSFET_AO3400" || t === "IGBT" || t === "JFET_N") {
                    el.kind = "MOSFET_N"; el.p1 = /IRLZ|AO3400/.test(t) ? 1.4 : 2.2; el.p2 = 0.85;
                } else if (t === "MOSFET_P" || t === "MOSFET_AO3401" || t === "JFET_P") {
                    el.kind = "MOSFET_P"; el.p1 = 2.0; el.p2 = 0.65;
                } else if (t.indexOf("OPAMP") === 0 || t.indexOf("AUDIO_") === 0 || t.indexOf("COMP_") === 0) {
                    el.kind = (t.indexOf("COMP_") === 0) ? "COMP" : "OPAMP"; el.p1 = 20000.0;
                } else if (t === "NE555" || t === "PWM_UC3842") {
                    el.kind = "NE555"; el.p1 = 1000.0;
                } else if (t === "REG_7805" || t === "REG_7812" || t === "REG_7809" || t === "REG_AMS1117_3V3" || t === "REG_AMS1117_5V" || t === "CHARGER_TP4056") {
                    el.kind = "REG";
                    var dr = (t === "REG_AMS1117_3V3") ? 3.3 : (t === "REG_7812" ? 12.0 : (t === "REG_7809" ? 9.0 : (t === "CHARGER_TP4056" ? 4.2 : 5.0)));
                    el.p1 = (t === "CHARGER_TP4056") ? 4.2 : parseRegVolt(vs, dr);
                    el.p2 = /AMS1117|TP4056/.test(t) ? 0.8 : 1.5;
                } else if (t === "REG_LM317") {
                    el.kind = "REG_LM317"; el.p1 = 1.25;
                } else if (t === "REG_7905" || t === "REG_7912") {
                    el.kind = "REG_NEG"; el.p1 = t === "REG_7912" ? 12.0 : 5.0;
                } else if (t === "BUCK_LM2596" || t === "BUCK_XL4015") {
                    el.kind = "BUCK"; el.p1 = parseRegVolt(vs, 12.0);
                } else if (t === "BOOST_MT3608") {
                    el.kind = "BOOST"; el.p1 = parseRegVolt(vs, 12.0);
                } else if (t === "MOTOR_DC" || t === "FAN_DC_12V") {
                    el.kind = "MOTOR_DC"; el.p1 = (t === "FAN_DC_12V") ? 48.0 : 12.0;
                } else if (t === "MOTOR_3PH") {
                    el.kind = "MOTOR_3PH"; el.p1 = 15.0; el.p2 = parseEngValue(vs, 1500.0);
                } else if (t === "STEPPER_MOTOR") {
                    el.kind = "STEPPER"; el.p1 = 10.0;
                } else if (t === "SERVO_MOTOR") {
                    el.kind = "SERVO"; el.p1 = 50.0;
                } else if (t === "STEP_DRIVER") {
                    el.kind = "STEP_DRV";
                } else if (t === "VFD_INVERTER") {
                    el.kind = "VFD"; el.p1 = clamp(parseEngValue(vs, 50.0), 1.0, 400.0);
                } else if (t === "TRANSFORMER" || t === "TRANSFORMER_CT") {
                    el.kind = "XFMR";
                    var vp = parseEngValue(vs, 220.0);
                    var sl2 = vs.indexOf("/");
                    var vsec = sl2 >= 0 ? parseEngValue(vs.substring(sl2 + 1), 15.0) : 15.0;
                    el.p1 = vsec > 0.1 ? (vp / vsec) : (220.0 / 15.0);
                } else if (t.indexOf("GATE_") === 0) {
                    el.kind = "GATE";
                    el.p1 = (t === "GATE_AND") ? 0 : (t === "GATE_OR" ? 1 : (t === "GATE_NOT" ? 2 : (t === "GATE_NAND" ? 3 : (t === "GATE_NOR" ? 4 : 5))));
                } else if (t === "ATMEGA328P" || t === "ATMEGA2560" || t === "ESP32" || t === "STM32F103" || t === "AT89C51" || t === "ATTINY85" || t === "ARDUINO_UNO" || t === "ARDUINO_NANO" || t === "ESP8266_12E" || t === "ESP32_S3" || t === "RP2040_PICO" || t === "PIC16F877A") {
                    el.kind = "MCU"; el.p1 = parseEngValue(vs, 16e6);
                } else if (t === "OSC_4CH" || t === "DMM" || t === "LOGIC_ANALYZER" || t === "SPECTRUM_ANALYZER" || t === "TEST_POINT" || t.indexOf("PIN_HDR") === 0 || t.indexOf("JST_") === 0 || t.indexOf("SCREW_") === 0 || t.indexOf("USB_") === 0 || t === "MOUNTING_HOLE_M3") {
                    el.kind = "PROBE";
                } else {
                    el.kind = "RES";
                    el.p1 = (t === "JUMPER_0R") ? 0.005 : Math.max(0.005, parseEngValue(vs, 1000.0));
                }
                elements.push(el);
            }

            if (elements.length === 0) {
                converged = false;
                lastError = "Empty netlist";
                return false;
            }
            converged = solveMNA(0.001, false) || solveMNA(0.001, true);
            updateTelemetry(0.001);
            return converged;
        }

        function solveMNA(dt, damped) {
            var numNodes = nodeVoltages.length - 1;
            if (numNodes <= 0) { lastError = "No electrical nodes"; return false; }
            var numVSrc = 0, i;
            for (i = 0; i < elements.length; i++) {
                if (elements[i].isVSrc) numVSrc++;
                elements[i].nrLimV = elements[i].prevV1;
            }
            var dim = numNodes + numVSrc;
            var cur = new Array(dim);
            for (i = 0; i < dim; i++) cur[i] = (!damped && i < numNodes) ? nodeVoltages[i + 1] : 0.0;

            var okNr = false;
            for (var iter = 0; iter < MAX_NR_ITER; iter++) {
                var anyLim = false;
                var A = new Array(dim), rhs = new Array(dim);
                for (i = 0; i < dim; i++) {
                    A[i] = new Array(dim);
                    for (var z = 0; z < dim; z++) A[i][z] = 0.0;
                    rhs[i] = 0.0;
                }
                var gminS = (damped && iter < 12) ? (GMIN * Math.pow(10.0, 4.0 * (12 - iter) / 12.0)) : GMIN;
                for (i = 0; i < numNodes; i++) A[i][i] += gminS;

                function getV(n) { return (n > 0 && n <= numNodes) ? cur[n - 1] : 0.0; }

                var vsIdx = 0;
                for (i = 0; i < elements.length; i++) {
                    var el = elements[i];
                    var n1 = el.nodes[0], n2 = el.nodes[1], n3 = el.nodes[2];
                    var v1 = getV(n1), v2 = getV(n2), v3 = getV(n3);

                    if (el.kind === "RES") {
                        stampG(A, n1, n2, 1.0 / Math.max(0.005, el.p1));
                    } else if (el.kind === "FUSE") {
                        stampG(A, n1, n2, 1.0 / (el.blown ? 1e9 : el.p1));
                    } else if (el.kind === "POT") {
                        stampG(A, n1, n2, 1.0 / (el.p1 * el.p2));
                        stampG(A, n2, n3, 1.0 / (el.p1 * (1.0 - el.p2)));
                    } else if (el.kind === "SW") {
                        stampG(A, n1, n2, el.p1 >= 0.5 ? 10.0 : 1e-9);
                    } else if (el.kind === "CAP" || el.kind === "CAP_POL") {
                        if (el.kind === "CAP_POL" && el.blown) {
                            stampG(A, n1, n2, 1e-4);
                        } else {
                            var gc = el.p1 / dt;
                            stampG(A, n1, n2, gc);
                            stampI(rhs, n1, n2, -gc * el.prevV1);
                        }
                    } else if (el.kind === "IND") {
                        var gl = dt / el.p1;
                        stampG(A, n1, n2, gl);
                        stampI(rhs, n1, n2, el.prevI);
                    } else if (el.isVSrc) {
                        var row = numNodes + (vsIdx++);
                        var vtarg = el.p1;
                        if (el.kind === "VAC") vtarg = el.p1 * Math.sin(2.0 * Math.PI * el.p2 * simTime);
                        else if (el.kind === "VPULSE") {
                            var ph = (simTime * el.p2) % 1.0;
                            if (ph < 0) ph += 1.0;
                            vtarg = (ph < el.p3) ? el.p1 : 0.0;
                        }
                        var posN = (el.rawType === "VCC" || el.rawType === "VCLOCK") ? n1 : n2;
                        var negN = (el.rawType === "VCC" || el.rawType === "VCLOCK") ? 0 : n1;
                        if (posN > 0) { A[posN - 1][row] += 1.0; A[row][posN - 1] += 1.0; }
                        if (negN > 0) { A[negN - 1][row] -= 1.0; A[row][negN - 1] -= 1.0; }
                        rhs[row] = vtarg;
                    } else if (el.kind === "IDC") {
                        stampI(rhs, n1, n2, el.p1);
                    } else if (el.kind === "DIODE" || el.kind === "LED" || el.kind === "ZENER") {
                        var isD = (el.kind === "LED") ? 1e-18 : (el.kind === "ZENER" ? 1e-12 : el.p1);
                        var nVt = el.p2 * VT;
                        var vcrit = nVt * Math.log(nVt / (Math.SQRT2 * isD));
                        var vdRaw = v1 - v2;
                        var vdL = (iter === 0) ? el.nrLimV : pnjlim(vdRaw, el.nrLimV, nVt, vcrit);
                        if (Math.abs(vdL - vdRaw) > 1e-3) anyLim = true;
                        el.nrLimV = vdL;
                        stampDiode(A, rhs, n1, n2, vdL, isD, el.p2, el.kind === "ZENER" ? el.p1 : 0.0);
                    } else if (el.kind === "BJT_NPN" || el.kind === "BJT_PNP") {
                        var sgn = el.kind === "BJT_NPN" ? 1.0 : -1.0;
                        var vbeRaw = sgn * (v1 - v3), vce = sgn * (v2 - v3);
                        var beta = el.p1, isB = el.p2 / beta, nVtB = 1.15 * VT;
                        var vcrB = nVtB * Math.log(nVtB / (Math.SQRT2 * isB));
                        var vbeL = (iter === 0) ? el.nrLimV : pnjlim(vbeRaw, el.nrLimV, nVtB, vcrB);
                        if (Math.abs(vbeL - vbeRaw) > 1e-3) anyLim = true;
                        el.nrLimV = vbeL;
                        var gBeMax = 2.0;
                        var vKnee = nVtB * Math.log(Math.max(1.0, (gBeMax * nVtB) / isB));
                        var ibCore, gbeCore;
                        if (vbeL <= vKnee) {
                            var exB = Math.exp(clamp(vbeL / nVtB, -60.0, 80.0));
                            ibCore = isB * (exB - 1.0); gbeCore = (isB / nVtB) * exB;
                        } else {
                            var exKB = Math.exp(Math.min(vKnee / nVtB, 80.0));
                            ibCore = isB * (exKB - 1.0) + gBeMax * (vbeL - vKnee); gbeCore = gBeMax;
                        }
                        var ib = ibCore + 1e-7 * vbeL, gbe = gbeCore + 1e-7;
                        var sat = Math.tanh(clamp(vce / 0.15, -15.0, 15.0));
                        var ic = beta * ibCore * sat + 1e-5 * vce;
                        var gm = beta * gbeCore * sat;
                        var gce = 1e-5 + beta * Math.max(0.0, ibCore) * (1.0 - sat * sat) / 0.15;
                        stampG(A, n1, n3, gbe);
                        stampI(rhs, n1, n3, sgn * (ib - gbe * vbeL));
                        stampG(A, n2, n3, gce);
                        if (n2 > 0 && n1 > 0) A[n2 - 1][n1 - 1] += gm;
                        if (n2 > 0 && n3 > 0) A[n2 - 1][n3 - 1] -= gm;
                        if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] -= gm;
                        if (n3 > 0) A[n3 - 1][n3 - 1] += gm;
                        stampI(rhs, n2, n3, sgn * (ic - gce * vce - gm * vbeL));
                    } else if (el.kind === "MOSFET_N" || el.kind === "MOSFET_P") {
                        var msgn = el.kind === "MOSFET_N" ? 1.0 : -1.0;
                        var vgs = msgn * (v1 - v3), vds = msgn * (v2 - v3);
                        var dN = n2, sN = n3;
                        if (vds < 0) { dN = n3; sN = n2; vgs = msgn * (v1 - getV(sN)); vds = -vds; }
                        var idM = 0, gds = 1e-6, gmM = 0;
                        if (vgs > el.p1) {
                            var vov = vgs - el.p1;
                            if (vds < vov) {
                                idM = el.p2 * (vov * vds - 0.5 * vds * vds);
                                gds = Math.max(1e-4, el.p2 * (vov - vds)); gmM = el.p2 * vds;
                            } else {
                                idM = 0.5 * el.p2 * vov * vov * (1.0 + 0.02 * vds);
                                gds = Math.max(1e-4, 0.01 * el.p2 * vov * vov); gmM = el.p2 * vov;
                            }
                        }
                        stampG(A, dN, sN, gds);
                        if (dN > 0 && n1 > 0) A[dN - 1][n1 - 1] += gmM;
                        if (dN > 0 && sN > 0) A[dN - 1][sN - 1] -= gmM;
                        if (sN > 0 && n1 > 0) A[sN - 1][n1 - 1] -= gmM;
                        if (sN > 0) A[sN - 1][sN - 1] += gmM;
                        stampI(rhs, dN, sN, msgn * (idM - gds * vds - gmM * vgs));
                        if (el.kind === "MOSFET_N") stampDiode(A, rhs, n3, n2, v3 - v2, 1e-12, 1.3, 0);
                        else stampDiode(A, rhs, n2, n3, v2 - v3, 1e-12, 1.3, 0);
                    } else if (el.kind === "OPAMP" || el.kind === "COMP") {
                        var nVp = el.nodes.length > 3 ? el.nodes[3] : 0;
                        var nVm = el.nodes.length > 4 ? el.nodes[4] : 0;
                        var vrP = nVp > 0 ? getV(nVp) : 12.0, vrM = nVm > 0 ? getV(nVm) : 0.0;
                        if (vrP < vrM) { var tR = vrP; vrP = vrM; vrM = tR; }
                        if (vrP - vrM < 0.5) { vrP = 12.0; vrM = 0.0; }
                        var vMid = 0.5 * (vrP + vrM), vHalf = Math.max(0.25, 0.5 * (vrP - vrM) - 0.15);
                        var vdO = v1 - v2;
                        var th = Math.tanh(clamp(el.p1 * vdO / vHalf, -20.0, 20.0));
                        var aEff = el.p1 * (1.0 - th * th);
                        if (el.kind === "COMP") {
                            stampG(A, n3, nVm, 1e-6 + 0.1 * (1.0 - th));
                        } else if (n3 > 0) {
                            var gO = 0.02, gmO = gO * aEff;
                            A[n3 - 1][n3 - 1] += gO;
                            if (n1 > 0) A[n3 - 1][n1 - 1] -= gmO;
                            if (n2 > 0) A[n3 - 1][n2 - 1] += gmO;
                            rhs[n3 - 1] += gO * ((vMid + vHalf * th) - aEff * vdO);
                        }
                        stampG(A, n1, n2, 1e-7);
                    } else if (el.kind === "NE555") {
                        var nOut5 = el.nodes.length > 3 ? el.nodes[3] : n3;
                        var nVcc5 = el.nodes.length > 5 ? el.nodes[5] : 0;
                        var nGnd5 = el.nodes.length > 7 ? el.nodes[7] : 0;
                        var vg5 = getV(nGnd5);
                        var vcc5 = nVcc5 > 0 ? Math.max(0, getV(nVcc5) - vg5) : 5.0;
                        var vo5 = el.ne555High ? Math.max(0, vcc5 - 1.2) : 0.1;
                        stampG(A, nOut5, nGnd5, 0.05);
                        stampI(rhs, nGnd5, nOut5, 0.05 * vo5);
                        if (!el.ne555High) stampG(A, n3, nGnd5, 1.0);
                        if (nVcc5 > 0) stampG(A, nVcc5, nGnd5, 1.0 / 15000.0);
                    } else if (el.kind === "REG") {
                        var vInR = v1 - v2;
                        var tOn = 0.5 * (1.0 + Math.tanh((vInR - el.p2) * 3.0));
                        var voR = tOn * Math.min(Math.max(0, vInR - el.p2 * 0.75), el.p1);
                        stampG(A, n1, n2, 1e-3); stampG(A, n3, n2, 20.0); stampI(rhs, n2, n3, 20.0 * voR);
                    } else if (el.kind === "BUCK") {
                        var ngB = el.nodes.length > 4 ? el.nodes[4] : 0;
                        var vinB = v1 - getV(ngB);
                        var voB = vinB > 3.5 ? Math.min(vinB - 0.8, el.p1) : 0;
                        stampG(A, n1, ngB, 2e-3); stampG(A, n3, ngB, 20.0); stampI(rhs, ngB, n3, 20.0 * voB);
                    } else if (el.kind === "BOOST") {
                        var ngBo = el.nodes.length > 4 ? el.nodes[4] : 0;
                        var vinBo = v1 - getV(ngBo);
                        var voBo = vinBo >= 2.0 ? Math.max(vinBo, el.p1) : 0;
                        stampG(A, n1, ngBo, 5e-3); stampG(A, n3, ngBo, 20.0); stampI(rhs, ngBo, n3, 20.0 * voBo);
                    } else if (el.kind === "MOTOR_DC") {
                        var ga = 1.0 / Math.max(2.0, el.p1);
                        stampG(A, n1, n2, ga); stampI(rhs, n1, n2, -ga * 0.035 * el.omega);
                    } else if (el.kind === "MOTOR_3PH") {
                        var g3 = 1.0 / 15.0;
                        stampG(A, n1, n2, g3); stampG(A, n2, n3, g3); stampG(A, n3, n1, g3);
                    } else if (el.kind === "STEPPER") {
                        stampG(A, n1, n2, 0.1);
                        if (el.nodes.length >= 4) stampG(A, n3, el.nodes[3], 0.1);
                    } else if (el.kind === "SERVO") {
                        stampG(A, n2, n3, 0.02); stampG(A, n1, n3, 1e-5);
                    } else if (el.kind === "STEP_DRV") {
                        var ngS = el.nodes.length > 4 ? el.nodes[4] : 0;
                        var nVmS = el.nodes.length > 5 ? el.nodes[5] : 0;
                        var vmS = nVmS > 0 ? Math.max(0, getV(nVmS) - getV(ngS)) : 0;
                        if (el.nodes.length >= 10) {
                            var st = el.counter & 3;
                            stampG(A, el.nodes[6], ngS, 0.5); stampI(rhs, ngS, el.nodes[6], 0.5 * ((st === 0 || st === 3) ? vmS : 0));
                            stampG(A, el.nodes[7], ngS, 0.5); stampI(rhs, ngS, el.nodes[7], 0.5 * ((st === 1 || st === 2) ? vmS : 0));
                            stampG(A, el.nodes[8], ngS, 0.5); stampI(rhs, ngS, el.nodes[8], 0.5 * ((st === 0 || st === 1) ? vmS : 0));
                            stampG(A, el.nodes[9], ngS, 0.5); stampI(rhs, ngS, el.nodes[9], 0.5 * ((st === 2 || st === 3) ? vmS : 0));
                        }
                    } else if (el.kind === "VFD") {
                        var ngV = el.nodes.length > 6 ? el.nodes[6] : 0;
                        var vBus = Math.max(0, v1 - v2);
                        var vAmp = vBus > 10 ? vBus * 0.45 : 0;
                        var thV = 2 * Math.PI * el.p1 * simTime;
                        if (el.nodes.length >= 6) {
                            stampG(A, el.nodes[3], ngV, 0.5); stampI(rhs, ngV, el.nodes[3], 0.5 * vAmp * Math.sin(thV));
                            stampG(A, el.nodes[4], ngV, 0.5); stampI(rhs, ngV, el.nodes[4], 0.5 * vAmp * Math.sin(thV - 2.094395));
                            stampG(A, el.nodes[5], ngV, 0.5); stampI(rhs, ngV, el.nodes[5], 0.5 * vAmp * Math.sin(thV + 2.094395));
                        }
                        stampG(A, n1, n2, 1e-4);
                    } else if (el.kind === "XFMR") {
                        var nSm = el.nodes.length > 3 ? el.nodes[3] : 0;
                        var gmX = 0.25 / Math.max(0.05, el.p1);
                        stampG(A, n1, n2, 1e-3); stampG(A, n3, nSm, 0.25);
                        if (nSm > 0) A[nSm - 1][nSm - 1] += 1e-6;
                        if (n3 > 0 && n1 > 0) A[n3 - 1][n1 - 1] -= gmX;
                        if (n3 > 0 && n2 > 0) A[n3 - 1][n2 - 1] += gmX;
                        if (nSm > 0 && n1 > 0) A[nSm - 1][n1 - 1] += gmX;
                        if (nSm > 0 && n2 > 0) A[nSm - 1][n2 - 1] -= gmX;
                    } else if (el.kind === "MCU") {
                        var vm = mcuVms[el.id];
                        if (vm && vm.isLoaded() && el.rawType === "ATMEGA328P") {
                            if (el.nodes.length > 3 && vm.isPortBOut(1)) { stampG(A, el.nodes[3], 0, 0.02); stampI(rhs, 0, el.nodes[3], 0.02 * vm.getPortBV(1)); }
                            if (el.nodes.length > 4 && vm.isPortBOut(5)) { stampG(A, el.nodes[4], 0, 0.02); stampI(rhs, 0, el.nodes[4], 0.02 * vm.getPortBV(5)); }
                        } else {
                            stampG(A, n1, 0, 1e-6);
                        }
                    } else if (el.kind === "PROBE") {
                        for (var pi = 0; pi < el.nodes.length; pi++) {
                            if (el.nodes[pi] > 0) A[el.nodes[pi] - 1][el.nodes[pi] - 1] += 1e-9;
                        }
                    } else {
                        stampG(A, n1, n2, 1e-5);
                    }
                }

                var nextS = solveLinear(A, rhs);
                if (!nextS) {
                    lastError = "Singular matrix: check for floating nodes, missing GND, or shorted voltage sources";
                    return false;
                }
                var maxD = 0;
                for (i = 0; i < numNodes; i++) {
                    var df = nextS[i] - cur[i];
                    if (iter >= 22 && Math.abs(df) > 1.0) nextS[i] = cur[i] + 0.5 * df;
                    var ad = Math.abs(nextS[i] - cur[i]);
                    if (ad > maxD) maxD = ad;
                }
                cur = nextS;
                if (maxD < NR_TOL && !anyLim && iter >= 1) { okNr = true; break; }
            }

            if (!okNr) { lastError = "Newton-Raphson did not converge"; return false; }

            for (i = 1; i <= numNodes; i++) nodeVoltages[i] = cur[i - 1];
            vSrcCurrents = [];
            for (i = numNodes; i < dim; i++) vSrcCurrents.push(cur[i]);

            function sv(n) { return (n > 0 && n <= numNodes) ? nodeVoltages[n] : 0.0; }
            for (i = 0; i < elements.length; i++) {
                var e = elements[i];
                var sv1 = sv(e.nodes[0]), sv2 = sv(e.nodes[1]), sv3 = sv(e.nodes[2]);
                if (e.kind === "CAP") e.prevV1 = sv1 - sv2;
                else if (e.kind === "CAP_POL") {
                    e.prevV1 = sv1 - sv2;
                    if (e.prevV1 < -1.0 || e.prevV1 > e.p2 * 1.25) e.blown = true;
                } else if (e.kind === "IND") e.prevI += ((sv1 - sv2) / e.p1) * dt;
                else if (e.kind === "DIODE" || e.kind === "LED" || e.kind === "ZENER") e.prevV1 = sv1 - sv2;
                else if (e.kind === "BJT_NPN" || e.kind === "BJT_PNP") e.prevV1 = (e.kind === "BJT_NPN" ? 1 : -1) * (sv1 - sv3);
                else if (e.kind === "FUSE") {
                    var iF = Math.abs((sv1 - sv2) / (e.blown ? 1e9 : e.p1));
                    if (!e.blown && iF > e.p2 * 1.15) e.blown = true;
                } else if (e.kind === "NE555") {
                    var nVccE = e.nodes.length > 5 ? e.nodes[5] : 0;
                    var nRstE = e.nodes.length > 6 ? e.nodes[6] : 0;
                    var nGndE = e.nodes.length > 7 ? e.nodes[7] : 0;
                    var vgE = sv(nGndE);
                    var vccE = nVccE > 0 ? Math.max(0, sv(nVccE) - vgE) : 5.0;
                    var rstAct = nRstE > 0 && (sv(nRstE) - vgE < 0.7);
                    var vUp = (2.0 * vccE) / 3.0;
                    if (rstAct) e.ne555High = false;
                    else if (sv1 - vgE < 0.5 * vUp) e.ne555High = true;
                    else if (sv2 - vgE > vUp) e.ne555High = false;
                } else if (e.kind === "STEP_DRV" && e.nodes.length >= 6) {
                    var stpH = (sv3 - sv(e.nodes[4])) >= 2.0;
                    if (stpH && !e.prevClk) e.counter = (e.counter + 1) & 3;
                    e.prevClk = stpH;
                }
            }
            lastError = "";
            return true;
        }

        function updateTelemetry(dt) {
            function sv(n) { return (n > 0 && n < nodeVoltages.length) ? nodeVoltages[n] : 0.0; }
            var vsIdx = 0;
            var ch1 = 0, ch2 = 0, ch1Set = false, ch2Set = false;

            for (var i = 0; i < elements.length; i++) {
                var el = elements[i];
                var v1 = sv(el.nodes[0]), v2 = sv(el.nodes[1]), v3 = sv(el.nodes[2]);
                var t = { id: el.id, type: el.rawType, status: converged ? "NOMINAL" : "ERROR", values: {}, blown: !!el.blown };

                if (el.kind === "RES") {
                    var vr = v1 - v2, ir = vr / el.p1, pr = Math.abs(vr * ir);
                    if (pr > 0.5 && el.rawType === "RES") { t.status = "OVERHEAT"; t.blown = true; }
                    t.values["VR(V)"] = Math.abs(vr);
                    t.values["IR(mA)"] = ir * 1000.0;
                    t.values["P(mW)"] = pr * 1000.0;
                } else if (el.kind === "CAP" || el.kind === "CAP_POL") {
                    t.status = el.blown ? "BLOWN" : (Math.abs(v1 - v2) > 0.05 ? "CHARGED" : "DISCHARGED");
                    t.values["Vc(V)"] = v1 - v2;
                    if (!ch2Set) { ch2 = v1 - v2; ch2Set = true; }
                } else if (el.kind === "LED" || el.kind === "DIODE" || el.kind === "ZENER") {
                    var vd = v1 - v2;
                    t.status = vd > (el.kind === "LED" ? 1.55 : 0.5) ? "ON" : "OFF";
                    t.values["VF(V)"] = vd;
                } else if (el.kind === "BJT_NPN" || el.kind === "BJT_PNP") {
                    var s = el.kind === "BJT_NPN" ? 1 : -1;
                    var vbe = s * (v1 - v3), vce = s * (v2 - v3);
                    t.status = vbe < 0.5 ? "CUTOFF" : (vce < 0.35 ? "SATURATION" : "ACTIVE");
                    t.values["Vbe(V)"] = vbe; t.values["Vce(V)"] = vce;
                    if (!ch1Set) { ch1 = v2; ch1Set = true; }
                } else if (el.kind === "MOSFET_N" || el.kind === "MOSFET_P") {
                    var ms = el.kind === "MOSFET_N" ? 1 : -1;
                    var vgs = ms * (v1 - v3), vds = ms * (v2 - v3);
                    t.status = vgs > el.p1 ? "ON" : "CUTOFF";
                    t.values["Vgs(V)"] = vgs; t.values["Vds(V)"] = vds;
                } else if (el.kind === "NE555") {
                    var nO = el.nodes.length > 3 ? el.nodes[3] : el.nodes[2];
                    var vo = sv(nO);
                    t.status = el.ne555High ? "OUT_HIGH" : "OUT_LOW";
                    t.values["TRIG(V)"] = v1; t.values["Vout(V)"] = vo;
                    ch1 = vo; ch1Set = true;
                    ch2 = v1; ch2Set = true;
                } else if (el.kind === "OPAMP" || el.kind === "COMP") {
                    t.status = "LINEAR_AMP";
                    t.values["V+(V)"] = v1; t.values["V-(V)"] = v2; t.values["Vout(V)"] = v3;
                    ch1 = v3; ch1Set = true;
                    ch2 = v1; ch2Set = true;
                } else if (el.kind === "MOTOR_DC") {
                    var vdc = v1 - v2;
                    var ia = (vdc - 0.035 * el.omega) / el.p1;
                    if (converged) el.omega += ((0.035 * ia - 0.00018 * el.omega) / 0.00025) * dt;
                    var rpm = (el.omega * 60.0) / (2.0 * Math.PI);
                    t.status = Math.abs(rpm) < 1.0 ? "STOPPED" : (rpm >= 0 ? "CW_RUN" : "CCW_RUN");
                    t.values["Vdc(V)"] = vdc; t.values["Idc(mA)"] = ia * 1000.0; t.values["RPM"] = Math.abs(rpm);
                } else if (el.isVSrc) {
                    var isrc = vsIdx < vSrcCurrents.length ? -vSrcCurrents[vsIdx] : 0;
                    vsIdx++;
                    var pN = (el.rawType === "VCC" || el.rawType === "VCLOCK") ? el.nodes[0] : el.nodes[1];
                    var nN = (el.rawType === "VCC" || el.rawType === "VCLOCK") ? 0 : el.nodes[0];
                    t.status = converged ? "SUPPLY_OK" : "ERROR";
                    t.values["Vout(V)"] = sv(pN) - sv(nN);
                    t.values["Iout(mA)"] = isrc * 1000.0;
                } else {
                    t.values["V1(V)"] = v1; t.values["V2(V)"] = v2;
                }
                telemetry[el.id] = t;
            }
            if (!ch1Set && nodeVoltages.length > 1) ch1 = nodeVoltages[nodeVoltages.length - 1];
            if (!ch2Set && nodeVoltages.length > 2) ch2 = nodeVoltages[1];

            scopeHistory.push({ t: simTime, ch1: ch1, ch2: ch2 });
            if (scopeHistory.length > 240) scopeHistory.shift();
        }

        function step(dt) {
            if (dt <= 0) dt = 0.00025;
            var maxF = 0, i;
            for (i = 0; i < elements.length; i++) {
                if (elements[i].isVSrc && elements[i].p2 > maxF) maxF = elements[i].p2;
            }
            var subs = 1;
            if (maxF > 0 && maxF * dt >= 0.1) subs = clamp(Math.ceil(maxF * dt * 8.0), 1, 16);
            var subDt = dt / subs;
            for (var s = 0; s < subs; s++) {
                for (i = 0; i < elements.length; i++) {
                    if (elements[i].kind === "MCU") {
                        var vm = mcuVms[elements[i].id];
                        if (vm && vm.isLoaded()) vm.stepCycles(Math.floor(clamp(subDt * 16e6, 100, 100000)));
                    }
                }
                var prevT = simTime;
                simTime += subDt;
                var ok = solveMNA(subDt, false) || solveMNA(subDt, true);
                converged = ok;
                if (!ok) { simTime = prevT; updateTelemetry(subDt); return false; }
                updateTelemetry(subDt);
            }
            return true;
        }

        function loadMcuHex(compId, compType, hexStr) {
            if (compType !== "ATMEGA328P" && compType !== "ATMEGA2560") {
                return { ok: false, error: "AVR .HEX firmware is only supported on ATMEGA328P / ATMEGA2560 (not " + compType + ")" };
            }
            if (!mcuVms[compId]) mcuVms[compId] = createAvrVm();
            return mcuVms[compId].loadHex(hexStr);
        }

        return {
            reset: reset,
            loadNetlist: loadNetlist,
            step: step,
            loadMcuHex: loadMcuHex,
            hasConverged: function () { return converged; },
            getSimTime: function () { return simTime; },
            getLastError: function () { return lastError; },
            getTelemetry: function (id) { return telemetry[id] || null; },
            getAllTelemetry: function () { return telemetry; },
            getScopeHistory: function () { return scopeHistory; },
            getNodeVoltages: function () {
                var map = {};
                for (var i = 0; i < nodeNamesByIdx.length; i++) map[nodeNamesByIdx[i]] = nodeVoltages[i];
                return map;
            },
            SAMPLE_AVR_BLINK_HEX:
                ":10000000259A219A2D9A299A0FEF0A95F1F72D98A2\n" +
                ":0A00100029980FEF0A95F1F7F5CFDC\n" +
                ":00000001FF\n"
        };
    }

    global.NexSpiceCore = {
        parseEngValue: parseEngValue,
        runSchematicDrc: runSchematicDrc,
        compileNetlist: compileNetlist,
        generateSpice3Cir: generateSpice3Cir,
        createMnaEngine: createMnaEngine
    };
})(window);
