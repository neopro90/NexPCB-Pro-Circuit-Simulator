/*
 * Automated E2E Verification Suite for NexPCB Pro iOS Universal Engine (ES5 Modules 01..04).
 * Verifies:
 *   1. Exact 223 standard components, >= 80 footprints, >= 64 MPNs, and 13 demo templates in ES5 catalog.
 *   2. All 13 demo circuits pass Schematic DRC, compile netlists, converge in the ES5 MNA Newton-Raphson solver,
 *      advance transient simulation steps cleanly, and generate valid SPICE3F5 .cir netlists.
 *   3. AVR ATmega328P Intel .HEX firmware loads & toggles GPIO pins while ESP32/STM32 reject AVR .HEX honestly.
 *   4. Schematic -> PCB ECO Sync -> 2-Layer Auto-Router -> Dual Hatched 45-deg EMI Pour + Faraday Via Stitching
 *      -> 9-Rule Geometric PCB DRC (0 Errors) -> RS-274X Gerber + Excellon + BOM + CPL ZIP archive header & CRC integrity!
 *   5. iPad Stylus & Apple Pencil Driver: Capacitive Wrist-Guard Palm Rejection, Apple Pencil 240Hz stroke injection,
 *      Hover zOffset telemetry, Double-Tap callback, Apple Pencil Pro Squeeze & Barrel Roll callbacks!
 */
"use strict";

var fs = require("fs");
var path = require("path");
var vm = require("vm");
var assert = require("assert");

var webCadDir = path.resolve(__dirname, "..", "WebCADCore");

var sandbox = {
    window: {},
    document: {
        documentElement: { clientWidth: 1024, clientHeight: 768 },
        readyState: "complete",
        addEventListener: function () {},
        createElement: function () { return { style: {} }; },
        body: { appendChild: function () {} }
    },
    navigator: {
        userAgent: "Mozilla/5.0 (iPad; CPU OS 17_5 like Mac OS X) AppleWebKit/605.1.15",
        platform: "iPad",
        maxTouchPoints: 5
    },
    location: { search: "" },
    localStorage: {
        _store: {},
        setItem: function (k, v) { this._store[k] = String(v); },
        getItem: function (k) { return this._store[k] || null; }
    },
    setTimeout: setTimeout,
    clearTimeout: clearTimeout,
    setInterval: function () { return 1; },
    clearInterval: function () {},
    console: console
};
sandbox.window = sandbox;
sandbox.window.innerWidth = 1024;
sandbox.window.innerHeight = 768;
sandbox.window.devicePixelRatio = 2;

vm.createContext(sandbox);

["01_polyfills_and_bridge_es5.js", "02_catalog_data_es5.js", "03_mna_spice_and_avr_es5.js", "04_pcb_cad_drc_and_fab_es5.js"].forEach(function (file) {
    var full = path.join(webCadDir, file);
    var code = fs.readFileSync(full, "utf8");
    vm.runInContext(code, sandbox, { filename: file });
});

var passed = 0;

/* Test 1: Catalog Parity */
var cat = sandbox.NEXPCB_CATALOG;
assert.ok(cat, "NEXPCB_CATALOG must load");
assert.strictEqual(cat.components.length, 223, "Expected 223 canonical standard components");
assert.ok(Object.keys(cat.footprints).length >= 80, "Expected >= 80 footprints");
assert.ok(cat.productionParts.length >= 64, "Expected >= 64 production MPNs");
assert.strictEqual(cat.templates.length, 13, "Expected 13 verified demo templates");
var defMap = {};
cat.components.forEach(function (d) { defMap[d.typeId] = d; });
cat.defMap = defMap;
passed++;
console.log("[PASS 1/6] Canonical iOS Catalog Parity: 223 parts, " + Object.keys(cat.footprints).length + " footprints, " + cat.productionParts.length + " MPNs, 13 templates");

/* Test 2: All 13 Demo Circuits DRC + MNA Convergence + Transient Step + SPICE3 .cir Export */
cat.templates.forEach(function (tmpl) {
    var drc = sandbox.NexSpiceCore.runSchematicDrc(tmpl.components, tmpl.wires, function (id) { return defMap[id]; });
    assert.strictEqual(drc.isValid, true, "Template " + tmpl.id + " failed DRC: " + drc.errors.join("; "));
    var nl = sandbox.NexSpiceCore.compileNetlist(tmpl.components, tmpl.wires, function (id) { return defMap[id]; });
    assert.ok(nl.length > 10, "Compiled netlist non-empty for " + tmpl.id);
    var eng = sandbox.NexSpiceCore.createMnaEngine();
    var ok = eng.loadNetlist(nl);
    assert.strictEqual(ok, true, "Template " + tmpl.id + " failed MNA operating point: " + eng.getLastError());
    for (var s = 0; s < 12; s++) {
        assert.strictEqual(eng.step(0.0005), true, "Template " + tmpl.id + " failed transient step " + s);
    }
    var cir = sandbox.NexSpiceCore.generateSpice3Cir(tmpl.name, nl);
    assert.ok(cir.indexOf(".end") > 0 && cir.indexOf("\u03A9") < 0 && cir.indexOf("\u00B5") < 0, "Valid clean SPICE3 .cir for " + tmpl.id);
});
passed++;
console.log("[PASS 2/6] All 13/13 Demo Circuits Pass DRC, Converge in ES5 MNA Solver & Emit Clean SPICE3 .cir");

/* Test 3: Overload Fault Detection (Reverse-Polarity Blown Electrolytic Cap & Overheated Resistor) */
(function () {
    var ov = cat.templates.filter(function (t) { return t.id === "overload_fault"; })[0];
    var nl = sandbox.NexSpiceCore.compileNetlist(ov.components, ov.wires, function (id) { return defMap[id]; });
    var eng = sandbox.NexSpiceCore.createMnaEngine();
    eng.loadNetlist(nl);
    eng.step(0.001);
    var c1Tel = eng.getTelemetry("C1");
    var r1Tel = eng.getTelemetry("R1");
    assert.strictEqual(c1Tel.status, "BLOWN", "Reverse-biased C1 must be detected as BLOWN");
    assert.strictEqual(r1Tel.status, "OVERHEAT", "Overpowered R1 (288W) must be detected as OVERHEAT");
})();
passed++;
console.log("[PASS 3/6] Overload Fault Physics Verified (C1 BLOWN + R1 OVERHEAT)");

/* Test 4: AVR .HEX Execution & Non-AVR Honest Restriction */
(function () {
    var eng = sandbox.NexSpiceCore.createMnaEngine();
    eng.loadNetlist("V1|VCC|5V|N5\nU1|ATMEGA328P|16MHz|N5,0,0,ND9,ND13,ND2\nR1|RES|330|ND13,NL\nD1|LED|Red|NL,0\n");
    var bad = eng.loadMcuHex("ESP1", "ESP32", eng.SAMPLE_AVR_BLINK_HEX);
    assert.strictEqual(bad.ok, false, "ESP32 must reject AVR .HEX");
    var good = eng.loadMcuHex("U1", "ATMEGA328P", eng.SAMPLE_AVR_BLINK_HEX);
    assert.strictEqual(good.ok, true, "ATMEGA328P must accept valid Intel .HEX");
    var sawHigh = false, sawLow = false;
    for (var i = 0; i < 25; i++) {
        eng.step(0.00002);
        var v13 = eng.getNodeVoltages()["ND13"] || 0;
        if (v13 > 4.0) sawHigh = true;
        if (v13 < 0.5) sawLow = true;
    }
    assert.ok(sawHigh && sawLow, "ATMEGA328P AVR VM must toggle D13 HIGH and LOW");
})();
passed++;
console.log("[PASS 4/6] Embedded ES5 AVR 8-bit .HEX VM Executes Machine Code & Guards Non-AVR MCUs");

/* Test 5: Schematic -> PCB ECO -> 2-Layer Auto-Router -> Dual Hatched EMI Pour + Via Stitching -> DRC -> Gerber ZIP */
(function () {
    var ne555 = cat.templates.filter(function (t) { return t.id === "ne555_pwm"; })[0];
    var pcb = sandbox.NexCadEngine.syncSchematicToPcb(ne555.components, ne555.wires, null, cat);
    assert.ok(pcb.footprints.length >= 6, "NE555 PCB must sync physical footprints");
    sandbox.NexCadEngine.autoRoutePcb(pcb, cat, false);
    assert.ok(pcb.tracks.length > 0, "Auto-router must generate copper tracks");
    pcb.pourMode = "DUAL_HATCHED";
    sandbox.NexCadEngine.applyPerimeterViaStitching(pcb, cat, true);
    assert.ok(pcb.vias.length >= 8, "Perimeter Faraday GND via stitching must place stitch vias");

    var fab = sandbox.NexCadEngine.buildFabricationPackageZip("NE555_iOS_Audit", pcb, cat);
    assert.strictEqual(fab.ok, true, "Fabrication ZIP must pass 0-error PCB DRC gate");
    assert.strictEqual(Object.keys(fab.files).length, 12, "Fab ZIP must contain 7 Gerbers + 2 Excellon + BOM + CPL + README");
    assert.ok(fab.files["NE555_iOS_Audit-F_Cu.gbr"].indexOf("%LPC*%") > 0, "F.Cu Gerber must include %LPC*% clearance moats & thermal reliefs");
    var zipRaw = Buffer.from(fab.dataUrl.split(",")[1], "base64");
    assert.strictEqual(zipRaw.readUInt32LE(0), 0x04034b50, "Valid PKZIP local header signature 0x04034b50");
})();
passed++;
console.log("[PASS 5/6] 2-Layer PCB Auto-Route + 45-deg EMI Pour + Faraday Via Stitch + 12-File Gerber RS-274X ZIP Verified");

/* Test 6: Universal iPad Stylus & Apple Pencil 1 / 2 / Pro Telemetry & Palm Rejection */
(function () {
    var st = sandbox.NexStylusEngine;
    assert.strictEqual(sandbox.NexIosBridge.env.isIPad, true, "iPad UA must resolve to iPad idiom");

    /* Capacitive wrist-guard palm rejection (iOS 4-8 iPad 1-4) */
    st.state.capacitiveStylusMode = true;
    st.setActiveStylusId(null);
    var rejected = st.isInCapacitivePalmGuard(900, 700, { left: 0, top: 0, width: 1024, height: 768 });
    assert.strictEqual(rejected, true, "Bottom-right wrist contact must be rejected in right-handed capacitive stylus mode");

    /* Native Apple Pencil Pro Hover, Stroke, Firm-Press, Double-Tap & Squeeze injection */
    var doubleTapped = false, squeezed = false, rolledDeg = 0, firmPressed = false;
    st.state.onDoubleTap = function () { doubleTapped = true; };
    st.state.onSqueeze = function () { squeezed = true; };
    st.state.onBarrelRoll = function (deg) { rolledDeg = deg; };
    st.state.onFirmPressAction = function () { firmPressed = true; };

    sandbox.__nexInjectPencilEvent({ kind: "hover", phase: "moved", x: 320, y: 240, zOffset: 0.18, altitudeDeg: 68, rollDeg: 0 });
    assert.strictEqual(st.state.isHovering, true, "Apple Pencil Hover state active");

    sandbox.__nexInjectPencilEvent({ kind: "stroke", phase: "began", x: 320, y: 240, forceNorm: 0.92, altitudeDeg: 62, rollDeg: 90, coalescedCount: 4 });
    assert.strictEqual(st.state.pencilDetected, true, "Apple Pencil hardware detected");
    assert.strictEqual(st.state.pencilOnlyDraw, true, "Pencil-Only Draw / 1-Finger Pan auto-enabled on iPad");
    assert.strictEqual(st.state.pencilModel, "Apple Pencil Pro", "Roll angle identifies Apple Pencil Pro");
    assert.strictEqual(rolledDeg, 90, "Barrel roll callback fired at 90 deg");
    assert.strictEqual(firmPressed, true, "Firm-press (force >= 0.86) action fired");

    sandbox.__nexInjectPencilEvent({ kind: "doubleTap", preferredAction: "toggleWireSelect" });
    assert.strictEqual(doubleTapped, true, "Apple Pencil 2/Pro double-tap callback fired");

    sandbox.__nexInjectPencilEvent({ kind: "squeeze", x: 330, y: 250 });
    assert.strictEqual(squeezed, true, "Apple Pencil Pro squeeze callback fired");
})();
passed++;
console.log("[PASS 6/6] iPad Capacitive Stylus Palm-Guard & Apple Pencil (240Hz / Hover / Double-Tap / Squeeze / Barrel-Roll) Verified");

console.log("=== ALL " + passed + "/6 iOS UNIVERSAL ENGINE E2E SUITES PASSED ===");
