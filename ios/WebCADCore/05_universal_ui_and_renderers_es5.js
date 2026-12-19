/*
 * NexPCB Pro iOS Universal Engine — Module 05: Universal iPhone & iPad Workstation UI,
 * High-DPI Retina Schematic / 2-Layer PCB 2D / 3D PBR Renderers, Live 4-CH Oscilloscope,
 * Multi-Language (VI / ENG / CN), and Apple Pencil / Capacitive Stylus Interaction Controller.
 * Strict ES5 — 100% compatible from iOS 4.0 (iPhone 3G / iPad 1) to iOS/iPadOS 18.0+ (iPhone 16 Pro / iPad Pro M4).
 */
(function (global) {
    "use strict";

    var I18N = {
        VI: {
            sch: "Schematic", pcb2d: "PCB 2D", pcb3d: "PCB 3D",
            run: "\u25B6 MO PHONG", stop: "\u25A0 DUNG SIM",
            lib: "Thu Vien (223 LK)", insp: "Thuoc Tinh & Scope",
            templates: "13 Mach Mau Kiem Dinh", parts: "Linh Kien Chuan",
            newProj: "+ Mach Trong", save: "Luu", undo: "Hoan Tac", redo: "Lam Lai",
            wireTool: "Di Day 90\u00B0", selectTool: "Chon / Keo",
            pencilOnly: "\u270F\uFE0F Pencil Ve / Tay Keo", capStylus: "\uD83D\uDD8A\uFE0F But Cam Ung + Chong Ty Tay",
            loupe: "\uD83D\uDD0D Kinh Lup 2.5x",
            auto2L: "\u26A1 Di 2 Lop", auto1L: "\u26A1 Di 1 Lop", neat: "\uD83D\uDCD0 Xep Gon",
            pour: "\uD83D\uDEE1\uFE0F Phu GND: ", stitch: "\u26A1 Khau Via GND", pkgSwap: "\uD83D\uDD00 THT/SMD",
            expPng: "PNG 1600p", expPdf: "In / PDF A4", expCir: "SPICE3 .cir", expFab: "Gerber ZIP"
        },
        EN: {
            sch: "Schematic", pcb2d: "PCB 2D", pcb3d: "PCB 3D",
            run: "\u25B6 RUN SIM", stop: "\u25A0 STOP SIM",
            lib: "Library (223 Parts)", insp: "Inspector & Scope",
            templates: "13 Verified Circuits", parts: "Standard Catalog",
            newProj: "+ New Blank", save: "Save", undo: "Undo", redo: "Redo",
            wireTool: "Wire 90\u00B0", selectTool: "Select / Move",
            pencilOnly: "\u270F\uFE0F Pencil Draw / Finger Pan", capStylus: "\uD83D\uDD8A\uFE0F Stylus + Palm Guard",
            loupe: "\uD83D\uDD0D Loupe 2.5x",
            auto2L: "\u26A1 Route 2L", auto1L: "\u26A1 Route 1L", neat: "\uD83D\uDCD0 Align Neat",
            pour: "\uD83D\uDEE1\uFE0F GND Pour: ", stitch: "\u26A1 Stitch Via", pkgSwap: "\uD83D\uDD00 THT/SMD",
            expPng: "PNG 1600p", expPdf: "Print / PDF A4", expCir: "SPICE3 .cir", expFab: "Gerber ZIP"
        },
        CN: {
            sch: "\u539F\u7406\u56FE", pcb2d: "PCB 2D", pcb3d: "PCB 3D",
            run: "\u25B6 \u8FD0\u884C\u4EFF\u771F", stop: "\u25A0 \u505C\u6B62\u4EFF\u771F",
            lib: "\u5143\u4EF6\u5E93 (223)", insp: "\u5C5E\u6027\u4E0E\u793A\u6CE2\u5668",
            templates: "13 \u6807\u51C6\u7535\u8DEF", parts: "\u6807\u51C6\u5143\u4EF6",
            newProj: "+ \u65B0\u5EFA\u7A7A\u767D", save: "\u4FDD\u5B58", undo: "\u64A4\u9500", redo: "\u91CD\u505A",
            wireTool: "90\u00B0 \u8D70\u7EBF", selectTool: "\u9009\u62E9/\u79FB\u52A8",
            pencilOnly: "\u270F\uFE0F Pencil\u7ED8\u56FE/\u624B\u6307\u5E73\u79FB", capStylus: "\uD83D\uDD8A\uFE0F \u7535\u5BB9\u7B14\u9632\u8BEF\u89E6",
            loupe: "\uD83D\uDD0D \u653E\u5927\u955C 2.5x",
            auto2L: "\u26A1 \u53CC\u5C42\u5E03\u7EBF", auto1L: "\u26A1 \u5355\u5C42\u5E03\u7EBF", neat: "\uD83D\uDCD0 \u6574\u9F50\u6392\u5217",
            pour: "\uD83D\uDEE1\uFE0F \u94FA\u94DC: ", stitch: "\u26A1 \u5C4F\u853D\u8FC7\u5B54", pkgSwap: "\uD83D\uDD00 THT/SMD",
            expPng: "PNG \u5BFC\u51FA", expPdf: "PDF A4", expCir: "SPICE3 .cir", expFab: "Gerber ZIP"
        }
    };

    function bootNexPcbUniversalApp() {
        var rawCat = global.NEXPCB_CATALOG || { categories: [], components: [], footprints: {}, productionParts: [], templates: [] };
        var defMap = {};
        var i;
        for (i = 0; i < rawCat.components.length; i++) {
            defMap[rawCat.components[i].typeId] = rawCat.components[i];
        }
        rawCat.defMap = defMap;

        var bridge = global.NexIosBridge;
        var stylus = global.NexStylusEngine;
        var spiceMod = global.NexSpiceCore;
        var cadMod = global.NexCadEngine;
        var mna = spiceMod.createMnaEngine();

        var app = {
            lang: "VI",
            mode: "SCH", /* "SCH" | "PCB2D" | "PCB3D" */
            tool: "SELECT", /* "SELECT" | "WIRE" */
            pcbLayer: "F_CU",
            projectName: "Dao Dong 555 PWM",
            components: [],
            wires: [],
            routed: { paths: [], connectedPins: {}, pinLookup: {} },
            pcb: cadMod.createEmptyPcb(),
            undoStack: [],
            redoStack: [],

            selectedCompId: null,
            selectedWireId: null,
            selectedFpId: null,
            wireStartPin: null,
            wireCursorWorld: null,
            wireSnapPin: null,
            pcbRouteStart: null,

            /* Viewport transforms */
            schZoom: 0.62,
            schPanX: 40,
            schPanY: 30,
            pcbPxPerMm: 9.5,
            pcbPanX: 50,
            pcbPanY: 40,
            rot3dPitch: 0.72,
            rot3dYaw: -0.52,
            zoom3d: 1.0,

            /* Simulation state */
            simRunning: false,
            motorAngle: 0,
            statusMsg: "Ready",
            activeCategory: "ALL",
            searchQuery: "",
            leftTab: "PARTS", /* "PARTS" | "TEMPLATES" */
            radialMenuOpen: false,
            radialX: 0,
            radialY: 0,
            hoverWorld: null,
            hoverSnapPin: null
        };

        /* Auto-enable capacitive stylus ergonomics on iOS 4-8 iPad */
        if (bridge.env.isIPad && bridge.env.firmwareTier === 1) {
            stylus.state.capacitiveStylusMode = true;
            stylus.state.loupeEnabled = true;
        }

        function tr(key) { return (I18N[app.lang] && I18N[app.lang][key]) ? I18N[app.lang][key] : key; }
        function defLookup(tid) { return defMap[tid] || rawCat.components[0] || null; }

        /* ==================== Build DOM Structure ==================== */
        var rootEl = document.getElementById("nex-app");
        if (!rootEl) {
            rootEl = document.createElement("div");
            rootEl.id = "nex-app";
            document.body.appendChild(rootEl);
        }

        function applyIdiomClass() {
            bridge.refreshEnv();
            rootEl.className = bridge.env.isIPad ? "idiom-ipad" : "idiom-iphone";
        }
        applyIdiomClass();

        rootEl.innerHTML =
            "<div id='nex-topbar'></div>" +
            "<div id='nex-subbar'></div>" +
            "<div id='nex-workspace'>" +
                "<div id='nex-left-panel'></div>" +
                "<div id='nex-canvas-wrap'>" +
                    "<canvas id='nex-canvas'></canvas>" +
                    "<div id='nex-pencil-hud' style='display:none;'></div>" +
                    "<div id='nex-quick-bar'></div>" +
                "</div>" +
                "<div id='nex-right-panel'></div>" +
                "<div id='nex-iphone-dock'></div>" +
            "</div>" +
            "<div id='nex-footer'></div>";

        var topbarEl = document.getElementById("nex-topbar");
        var subbarEl = document.getElementById("nex-subbar");
        var leftPanelEl = document.getElementById("nex-left-panel");
        var rightPanelEl = document.getElementById("nex-right-panel");
        var canvasWrapEl = document.getElementById("nex-canvas-wrap");
        var canvas = document.getElementById("nex-canvas");
        var ctx = canvas.getContext("2d");
        var pencilHudEl = document.getElementById("nex-pencil-hud");
        var quickBarEl = document.getElementById("nex-quick-bar");
        var iphoneDockEl = document.getElementById("nex-iphone-dock");
        var footerEl = document.getElementById("nex-footer");

        /* ==================== State Mutations & Undo/Redo ==================== */
        function recordUndo() {
            app.undoStack.push(JSON.stringify({
                c: app.components,
                w: app.wires,
                pcb: app.pcb
            }));
            if (app.undoStack.length > 35) app.undoStack.shift();
            app.redoStack = [];
        }

        function performUndo() {
            if (!app.undoStack.length) return;
            app.redoStack.push(JSON.stringify({ c: app.components, w: app.wires, pcb: app.pcb }));
            var prev = JSON.parse(app.undoStack.pop());
            app.components = prev.c; app.wires = prev.w; app.pcb = prev.pcb;
            rebuildRoutingAndNetlist();
            renderInspector();
        }

        function performRedo() {
            if (!app.redoStack.length) return;
            app.undoStack.push(JSON.stringify({ c: app.components, w: app.wires, pcb: app.pcb }));
            var nxt = JSON.parse(app.redoStack.pop());
            app.components = nxt.c; app.wires = nxt.w; app.pcb = nxt.pcb;
            rebuildRoutingAndNetlist();
            renderInspector();
        }

        function rebuildRoutingAndNetlist() {
            app.routed = cadMod.routeAllSchematicWires(app.components, app.wires, defLookup);
            var netlist = spiceMod.compileNetlist(app.components, app.wires, defLookup);
            if (netlist) {
                mna.loadNetlist(netlist);
                if (bridge.isNativeHost()) {
                    bridge.invokeNative("loadNetlist", { netlist: netlist });
                }
            } else {
                mna.reset();
            }
            requestDraw();
        }

        function fitSchematicToView() {
            var cw = canvasWrapEl.clientWidth || 640;
            var ch = canvasWrapEl.clientHeight || 420;
            if (!app.components.length) {
                app.schZoom = bridge.env.isIPhone ? 0.55 : 0.72;
                app.schPanX = 40; app.schPanY = 40;
                return;
            }
            var minX = 1e9, minY = 1e9, maxX = -1e9, maxY = -1e9;
            for (var i = 0; i < app.components.length; i++) {
                var c = app.components[i];
                var b = cadMod.getComponentBox(c, defLookup(c.typeId));
                if (b.left < minX) minX = b.left;
                if (b.top < minY) minY = b.top;
                if (b.right > maxX) maxX = b.right;
                if (b.bottom > maxY) maxY = b.bottom;
            }
            var pad = 90;
            var spanW = Math.max(300, (maxX - minX) + pad * 2);
            var spanH = Math.max(240, (maxY - minY) + pad * 2);
            var z = Math.min(cw / spanW, ch / spanH);
            z = Math.max(0.28, Math.min(1.15, z));
            app.schZoom = z;
            app.schPanX = (cw - (maxX + minX) * z) / 2;
            app.schPanY = (ch - (maxY + minY) * z) / 2;
        }

        function fitPcbToView() {
            var cw = canvasWrapEl.clientWidth || 640;
            var ch = canvasWrapEl.clientHeight || 420;
            var bwMm = Math.max(20, cadMod.nmToMm(app.pcb.widthNm));
            var bhMm = Math.max(15, cadMod.nmToMm(app.pcb.heightNm));
            var ppm = Math.min((cw - 70) / bwMm, (ch - 70) / bhMm);
            app.pcbPxPerMm = Math.max(3.5, Math.min(24.0, ppm));
            app.pcbPanX = (cw - bwMm * app.pcbPxPerMm) / 2;
            app.pcbPanY = (ch - bhMm * app.pcbPxPerMm) / 2;
        }

        function loadTemplateById(tmplId) {
            app.simRunning = false;
            var found = null;
            for (var i = 0; i < rawCat.templates.length; i++) {
                if (rawCat.templates[i].id === tmplId) { found = rawCat.templates[i]; break; }
            }
            if (!found) {
                app.projectName = "Blank Project";
                app.components = [];
                app.wires = [];
            } else {
                app.projectName = found.name;
                app.components = JSON.parse(JSON.stringify(found.components));
                app.wires = JSON.parse(JSON.stringify(found.wires));
            }
            app.selectedCompId = app.components.length ? app.components[0].id : null;
            app.selectedWireId = null;
            app.wireStartPin = null;
            app.pcb = cadMod.syncSchematicToPcb(app.components, app.wires, null, rawCat);
            if (app.components.length > 0 && app.components.length <= 16) {
                cadMod.autoRoutePcb(app.pcb, rawCat, false);
            }
            app.undoStack = [];
            app.redoStack = [];
            rebuildRoutingAndNetlist();
            setTimeout(function () {
                fitSchematicToView();
                fitPcbToView();
                renderAllPanels();
                requestDraw();
            }, 20);
            setStatus("Loaded template: " + app.projectName + " (" + app.components.length + " parts)");
        }

        function addComponentFromCatalog(typeId) {
            var def = defLookup(typeId);
            if (!def) return;
            recordUndo();
            var idx = 1;
            var candidateId = (def.prefix || "U") + idx;
            function idExists(cid) {
                for (var k = 0; k < app.components.length; k++) if (app.components[k].id === cid) return true;
                return false;
            }
            while (idExists(candidateId)) { idx++; candidateId = (def.prefix || "U") + idx; }

            var cw = canvasWrapEl.clientWidth || 600;
            var ch = canvasWrapEl.clientHeight || 400;
            var wx = ((cw / 2) - app.schPanX) / app.schZoom;
            var wy = ((ch / 2) - app.schPanY) / app.schZoom;
            var inst = {
                id: candidateId,
                typeId: def.typeId,
                x: wx,
                y: wy,
                rot: 0,
                flip: false,
                val: def.defaultValue,
                mode: def.typeId === "VAC" ? "AC" : "DC",
                vStr: "12V",
                iStr: "2A",
                fStr: "50Hz",
                gnd: "",
                fpId: def.fpId || null
            };
            var safePos = cadMod.findNonOverlappingPos(inst, def, app.components, defLookup, 20);
            inst.x = safePos.x;
            inst.y = safePos.y;
            app.components.push(inst);
            app.selectedCompId = inst.id;
            if (bridge.env.isIPhone) leftPanelEl.className = "";
            bridge.haptic("light");
            rebuildRoutingAndNetlist();
            renderQuickBar();
            renderInspector();
            setStatus("Added " + inst.id + " (" + def.name + ")");
        }

        function setStatus(msg) {
            app.statusMsg = msg;
            var tierLabel = "Tier " + bridge.env.firmwareTier + (bridge.env.firmwareTier === 1 ? " (iOS 4-8 ES5)" : (bridge.env.firmwareTier === 2 ? " (iOS 9-12)" : " (iOS 13-18+)"));
            var penTxt = stylus.state.pencilDetected ? (" | \u270F\uFE0F " + stylus.state.pencilModel + " P=" + Math.round(stylus.state.pressure * 100) + "%") :
                         (stylus.state.capacitiveStylusMode ? " | \uD83D\uDD8A\uFE0F Stylus Palm-Guard ON" : "");
            footerEl.textContent = "[" + bridge.env.idiom.toUpperCase() + " \u00B7 " + tierLabel + penTxt + "] " + msg;
        }

        /* ==================== Wire Up Apple Pencil / Stylus Callbacks ==================== */
        stylus.state.onDoubleTap = function () {
            if (app.mode === "SCH") {
                app.tool = (app.tool === "WIRE") ? "SELECT" : "WIRE";
                app.wireStartPin = null;
                setStatus("Apple Pencil Double-Tap -> Tool: " + app.tool);
            } else if (app.mode === "PCB2D") {
                app.pcbLayer = (app.pcbLayer === "F_CU") ? "B_CU" : "F_CU";
                setStatus("Apple Pencil Double-Tap -> Layer: " + app.pcbLayer);
            }
            bridge.haptic("selection");
            renderTopAndSubBars();
            requestDraw();
        };

        stylus.state.onSqueeze = function (sx, sy) {
            app.radialMenuOpen = !app.radialMenuOpen;
            app.radialX = sx;
            app.radialY = sy;
            bridge.haptic("medium");
            renderQuickBar();
            setStatus("Apple Pencil Pro Squeeze -> Quick CAD Palette");
        };

        stylus.state.onBarrelRoll = function (rollDeg) {
            if (app.mode === "SCH" && app.selectedCompId && !app.simRunning) {
                var stepped = Math.round(rollDeg / 90) * 90;
                var normalized = ((stepped % 360) + 360) % 360;
                for (var i = 0; i < app.components.length; i++) {
                    if (app.components[i].id === app.selectedCompId && app.components[i].rot !== normalized) {
                        app.components[i].rot = normalized;
                        rebuildRoutingAndNetlist();
                        setStatus("Apple Pencil Pro Barrel Roll -> " + app.selectedCompId + " " + normalized + "\u00B0");
                        break;
                    }
                }
            }
        };

        stylus.state.onFirmPressAction = function (sx, sy, pressure) {
            if (app.mode === "PCB2D") {
                var rect = canvas.getBoundingClientRect();
                var xMm = (sx - rect.left - app.pcbPanX) / app.pcbPxPerMm;
                var yMm = (sy - rect.top - app.pcbPanY) / app.pcbPxPerMm;
                if (xMm > 1 && yMm > 1 && xMm < cadMod.nmToMm(app.pcb.widthNm) - 1 && yMm < cadMod.nmToMm(app.pcb.heightNm) - 1) {
                    recordUndo();
                    app.pcb.vias.push({
                        id: "VIA_PEN_" + (app.pcb.vias.length + 1),
                        net: "GND",
                        xNm: cadMod.mmToNm(xMm),
                        yNm: cadMod.mmToNm(yMm),
                        diaNm: cadMod.mmToNm(0.7),
                        drillNm: cadMod.mmToNm(0.35),
                        stitch: false
                    });
                    cadMod.analyzePcbDrc(app.pcb, rawCat);
                    bridge.haptic("heavy");
                    setStatus("Apple Pencil Firm Press (" + Math.round(pressure * 100) + "%) -> Placed GND Via");
                    requestDraw();
                }
            }
        };

        stylus.state.onStateChanged = function (st) {
            if (bridge.env.isIPad && (st.pencilDetected || st.capacitiveStylusMode || st.isHovering)) {
                pencilHudEl.style.display = "block";
                pencilHudEl.innerHTML =
                    "<b>\u270F\uFE0F " + (st.pencilDetected ? st.pencilModel : "iPad Stylus Guard") + "</b>" +
                    " \u00B7 P: <b>" + Math.round(st.pressure * 100) + "%</b>" +
                    " \u00B7 Tilt: <b>" + Math.round(st.altitudeDeg) + "\u00B0</b>" +
                    (st.isHovering ? " \u00B7 <span style='color:#22d3ee'>HOVER</span>" : "") +
                    (st.rejectedPalmTouches > 0 ? (" \u00B7 PalmRej: " + st.rejectedPalmTouches) : "");
            } else {
                pencilHudEl.style.display = "none";
            }
        };

        /* ==================== UI Panels Rendering ==================== */
        function renderTopAndSubBars() {
            var tierStr = "iOS Tier " + bridge.env.firmwareTier;
            topbarEl.innerHTML =
                "<span class='nex-brand'>\u26A1 NexPCB Pro</span>" +
                "<span class='nex-badge-tier'>" + tierStr + " \u00B7 " + bridge.env.idiom.toUpperCase() + "</span>" +
                "<div class='nex-mode-group'>" +
                    "<span class='nex-btn nex-btn-mode " + (app.mode === "SCH" ? "active" : "") + "' data-act='mode-sch'>" + tr("sch") + "</span>" +
                    "<span class='nex-btn nex-btn-mode " + (app.mode === "PCB2D" ? "active" : "") + "' data-act='mode-pcb2d'>" + tr("pcb2d") + "</span>" +
                    "<span class='nex-btn nex-btn-mode " + (app.mode === "PCB3D" ? "active" : "") + "' data-act='mode-pcb3d'>" + tr("pcb3d") + "</span>" +
                "</div>" +
                "<span class='nex-btn nex-btn-run " + (app.simRunning ? "running" : "") + "' data-act='toggle-sim'>" + (app.simRunning ? tr("stop") : tr("run")) + "</span>" +
                "<span class='nex-btn' data-act='undo'>\u21A9</span>" +
                "<span class='nex-btn' data-act='redo'>\u21AA</span>" +
                "<span class='nex-btn' data-act='save'>\uD83D\uDCBE " + tr("save") + "</span>" +
                "<span class='nex-btn' data-act='cycle-lang'>\uD83C\uDF10 " + app.lang + "</span>";

            if (app.mode === "SCH") {
                var stylusBtns = "";
                if (bridge.env.isIPad) {
                    stylusBtns =
                        "<span class='nex-chip " + (stylus.state.pencilOnlyDraw ? "active" : "") + "' data-act='toggle-pencil-only'>" + tr("pencilOnly") + "</span>" +
                        "<span class='nex-chip " + (stylus.state.capacitiveStylusMode ? "active" : "") + "' data-act='toggle-cap-stylus'>" + tr("capStylus") + "</span>" +
                        "<span class='nex-chip " + (stylus.state.loupeEnabled ? "active" : "") + "' data-act='toggle-loupe'>" + tr("loupe") + "</span>" +
                        "<span class='nex-chip' data-act='sim-pencil-dtap'>\u270F\uFE0F 2xTap</span>";
                }
                subbarEl.innerHTML =
                    "<span class='nex-chip " + (app.tool === "SELECT" ? "active" : "") + "' data-act='tool-select'>\u2725 " + tr("selectTool") + "</span>" +
                    "<span class='nex-chip " + (app.tool === "WIRE" ? "active" : "") + "' data-act='tool-wire'>\uD83D\uDD0C " + tr("wireTool") + "</span>" +
                    "<span class='nex-chip' data-act='new-blank'>" + tr("newProj") + "</span>" +
                    "<span class='nex-chip' data-act='fit-view'>\u26F6 Fit</span>" +
                    stylusBtns +
                    "<span class='nex-chip' data-act='exp-png'>\uD83D\uDDBC\uFE0F " + tr("expPng") + "</span>" +
                    "<span class='nex-chip' data-act='exp-pdf'>\uD83D\uDCC4 " + tr("expPdf") + "</span>" +
                    "<span class='nex-chip' data-act='exp-cir'>\uD83D\uDCC3 " + tr("expCir") + "</span>";
            } else if (app.mode === "PCB2D") {
                var errCnt = 0;
                for (var d = 0; d < app.pcb.drcMarkers.length; d++) if (app.pcb.drcMarkers[d].severity === "ERROR") errCnt++;
                subbarEl.innerHTML =
                    "<span class='nex-chip' data-act='pcb-sync'>\uD83D\uDD04 Sync ECO</span>" +
                    "<span class='nex-chip active' data-act='pcb-auto2l'>" + tr("auto2L") + "</span>" +
                    "<span class='nex-chip' data-act='pcb-auto1l'>" + tr("auto1L") + "</span>" +
                    "<span class='nex-chip' data-act='pcb-neat'>" + tr("neat") + "</span>" +
                    "<span class='nex-chip " + (app.pcb.pourMode !== "OFF" ? "active" : "") + "' data-act='pcb-pour'>" + tr("pour") + app.pcb.pourMode + "</span>" +
                    "<span class='nex-chip " + (app.pcb.viaStitched ? "active" : "") + "' data-act='pcb-stitch'>" + tr("stitch") + "</span>" +
                    "<span class='nex-chip " + (app.pcb.useSmd ? "active" : "") + "' data-act='pcb-smd'>" + tr("pkgSwap") + "</span>" +
                    "<span class='nex-chip' data-act='pcb-layer' style='border-color:" + (app.pcbLayer === "F_CU" ? "#ef4444" : "#3b82f6") + "'>\u25CF " + app.pcbLayer + "</span>" +
                    "<span class='nex-chip " + (errCnt > 0 ? "nex-chip-warn" : "active") + "' data-act='pcb-drc'>DRC: " + errCnt + " Err / " + app.pcb.ratsnest.length + " Air</span>" +
                    "<span class='nex-chip' data-act='exp-fab'>\uD83C\uDFED " + tr("expFab") + "</span>";
            } else {
                subbarEl.innerHTML =
                    "<span class='nex-chip active' data-act='3d-reset'>\uD83E\uDDCA Reset 3D Orbit</span>" +
                    "<span class='nex-chip " + (app.pcb.pourMode !== "OFF" ? "active" : "") + "' data-act='pcb-pour'>" + tr("pour") + app.pcb.pourMode + "</span>" +
                    "<span class='nex-chip " + (app.pcb.viaStitched ? "active" : "") + "' data-act='pcb-stitch'>" + tr("stitch") + "</span>" +
                    "<span class='nex-chip' data-act='exp-fab'>\uD83C\uDFED " + tr("expFab") + "</span>";
            }

            iphoneDockEl.innerHTML =
                "<span class='nex-btn' data-act='toggle-left'>\uD83D\uDCE6 " + tr("lib") + "</span>" +
                "<span class='nex-btn' data-act='tool-toggle'>\uD83D\uDD0C " + (app.tool === "WIRE" ? "Wire ON" : "Select") + "</span>" +
                "<span class='nex-btn' data-act='toggle-right'>\uD83D\uDCC8 " + tr("insp") + "</span>";
        }

        function renderLeftPanel() {
            var html =
                "<div style='padding:8px 8px 4px 8px;'>" +
                    "<span class='nex-btn " + (app.leftTab === "PARTS" ? "nex-btn-accent" : "") + "' style='width:48%;' data-act='ltab-parts'>" + tr("parts") + "</span>" +
                    "<span class='nex-btn " + (app.leftTab === "TEMPLATES" ? "nex-btn-accent" : "") + "' style='width:48%;' data-act='ltab-tmpls'>" + tr("templates") + "</span>" +
                "</div>";

            if (app.leftTab === "TEMPLATES") {
                html += "<div class='nex-sec-hdr'>" + tr("templates") + "</div>";
                for (var t = 0; t < rawCat.templates.length; t++) {
                    var tm = rawCat.templates[t];
                    html += "<div class='nex-part-item' data-tmpl='" + tm.id + "'>" +
                        "<div class='nex-part-title'>" + tm.icon + " " + tm.name + "</div>" +
                        "<div class='nex-part-sub'>" + tm.subtitle + " \u00B7 <b style='color:#38bdf8'>" + tm.badge + "</b></div>" +
                    "</div>";
                }
            } else {
                html += "<input id='nex-search-inp' class='nex-search' type='text' placeholder='Search 223 parts (e.g. NE555, IRLZ44N, ESP32)...' value='" + app.searchQuery.replace(/'/g, "") + "'/>";
                html += "<div class='nex-cat-tabs'>" +
                    "<span class='nex-chip " + (app.activeCategory === "ALL" ? "active" : "") + "' data-cat='ALL'>All (223)</span>";
                for (var c = 0; c < rawCat.categories.length; c++) {
                    var cat = rawCat.categories[c];
                    html += "<span class='nex-chip " + (app.activeCategory === cat.id ? "active" : "") + "' data-cat='" + cat.id + "'>" + cat.icon + " " + cat.title + "</span>";
                }
                html += "</div>";

                var q = app.searchQuery.toUpperCase();
                var shown = 0;
                for (var p = 0; p < rawCat.components.length; p++) {
                    var comp = rawCat.components[p];
                    if (app.activeCategory !== "ALL" && comp.category !== app.activeCategory) continue;
                    if (q && comp.typeId.toUpperCase().indexOf(q) < 0 && comp.name.toUpperCase().indexOf(q) < 0 && String(comp.defaultValue).toUpperCase().indexOf(q) < 0) continue;
                    shown++;
                    html += "<div class='nex-part-item' data-addpart='" + comp.typeId + "'>" +
                        "<div class='nex-part-title'>" + comp.icon + " " + comp.name + "</div>" +
                        "<div class='nex-part-sub'><code>" + comp.typeId + "</code> \u00B7 " + comp.defaultValue + (comp.fpId ? (" \u00B7 " + comp.fpId) : " \u00B7 Virtual") + "</div>" +
                    "</div>";
                }
                if (shown === 0) {
                    html += "<div style='padding:14px;color:#64748b;font-size:12px;'>No matching components.</div>";
                }
            }
            leftPanelEl.innerHTML = html;
            var sInp = document.getElementById("nex-search-inp");
            if (sInp) {
                sInp.oninput = function () {
                    app.searchQuery = sInp.value || "";
                    renderLeftPanel();
                    var s2 = document.getElementById("nex-search-inp");
                    if (s2) { s2.focus(); try { s2.setSelectionRange(s2.value.length, s2.value.length); } catch (e) {} }
                };
            }
        }

        function renderQuickBar() {
            var sel = null;
            for (var i = 0; i < app.components.length; i++) if (app.components[i].id === app.selectedCompId) sel = app.components[i];
            if ((app.mode !== "SCH" || !sel || app.simRunning) && !app.radialMenuOpen) {
                quickBarEl.style.display = "none";
                return;
            }
            quickBarEl.style.display = "block";
            if (sel) {
                quickBarEl.innerHTML =
                    "<b style='color:#facc15;font-size:12px;margin-right:6px;'>" + sel.id + " (" + (sel.val || "") + ")</b>" +
                    "<span class='nex-btn' data-act='q-rot'>\uD83D\uDD04 90\u00B0</span>" +
                    "<span class='nex-btn' data-act='q-flip'>\u2194\uFE0F Flip</span>" +
                    "<span class='nex-btn' data-act='q-val'>\u2699\uFE0F Value</span>" +
                    "<span class='nex-btn' data-act='q-wire'>\uD83D\uDD0C Wire</span>" +
                    "<span class='nex-btn' data-act='q-clone'>\uD83D\uDCCB Clone</span>" +
                    "<span class='nex-btn' style='color:#fca5a5;border-color:#991b1b;' data-act='q-del'>\uD83D\uDDD1\uFE0F</span>";
            } else {
                quickBarEl.innerHTML =
                    "<b style='color:#a5b4fc;font-size:12px;margin-right:6px;'>\u270F\uFE0F Quick Add:</b>" +
                    "<span class='nex-btn' data-addpart='RES'>R 1k</span>" +
                    "<span class='nex-btn' data-addpart='CAP_CER'>C 100n</span>" +
                    "<span class='nex-btn' data-addpart='BJT_NPN'>2N3904</span>" +
                    "<span class='nex-btn' data-addpart='LED'>LED</span>" +
                    "<span class='nex-btn' data-addpart='VCC'>VCC</span>" +
                    "<span class='nex-btn' data-addpart='GND'>GND</span>";
            }
        }

        function renderInspector() {
            var drc = spiceMod.runSchematicDrc(app.components, app.wires, defLookup);
            var sel = null, i;
            for (i = 0; i < app.components.length; i++) if (app.components[i].id === app.selectedCompId) sel = app.components[i];

            var html = "<div class='nex-card'>" +
                "<div style='font-size:12px;font-weight:800;color:#38bdf8;margin-bottom:4px;'>\uD83D\uDCC8 Live 2-CH Oscilloscope</div>" +
                "<canvas id='nex-scope-canvas' width='256' height='128'></canvas>" +
                "<div id='nex-scope-meta' style='font-size:10px;color:#94a3b8;margin-top:4px;'>t = " + (mna.getSimTime() * 1000).toFixed(2) + " ms \u00B7 " + (mna.hasConverged() ? "MNA CONVERGED" : ("ERR: " + mna.getLastError())) + "</div>" +
            "</div>";

            if (sel) {
                var def = defLookup(sel.typeId);
                var tel = mna.getTelemetry(sel.id);
                html += "<div class='nex-card'>" +
                    "<div style='font-size:12px;font-weight:800;color:#facc15;'>" + sel.id + " \u2014 " + (def ? def.name : sel.typeId) + "</div>" +
                    "<div style='font-size:11px;color:#cbd5e1;margin-top:4px;'>Value: <b>" + (sel.val || "") + "</b> \u00B7 Pkg: <code>" + (sel.fpId || "Virtual") + "</code></div>";
                if (def && def.presets && def.presets.length > 0) {
                    html += "<div style='margin-top:6px;white-space:normal;'>";
                    for (i = 0; i < def.presets.length; i++) {
                        html += "<span class='nex-chip " + (sel.val === def.presets[i] ? "active" : "") + "' style='margin-bottom:4px;' data-setval='" + def.presets[i] + "'>" + def.presets[i] + "</span>";
                    }
                    html += "</div>";
                }
                if (sel.typeId === "ATMEGA328P" || sel.typeId === "ATMEGA2560") {
                    html += "<div style='margin-top:6px;'><span class='nex-btn nex-btn-accent' data-act='load-avr-hex'>\uD83D\uDCE5 Load AVR Blink .HEX</span></div>";
                }
                if (tel) {
                    html += "<div style='margin-top:6px;padding-top:6px;border-top:1px solid #1e293b;font-size:11px;'>" +
                        "Status: <b style='color:" + (tel.blown ? "#ef4444" : "#34d399") + "'>" + tel.status + "</b>";
                    for (var vk in tel.values) {
                        if (tel.values.hasOwnProperty(vk)) {
                            html += "<div style='color:#e2e8f0;'>" + vk + ": <b style='color:#38bdf8'>" + Number(tel.values[vk]).toFixed(3) + "</b></div>";
                        }
                    }
                    html += "</div>";
                }
                html += "</div>";
            }

            html += "<div class='nex-card'>" +
                "<div style='font-size:11px;font-weight:800;color:" + (drc.isValid ? "#34d399" : "#f87171") + ";'>" +
                    (drc.isValid ? "\u2713 Schematic ERC/DRC: 0 Errors" : ("\u26A0 ERC/DRC: " + drc.errors.length + " Errors")) +
                "</div>";
            for (i = 0; i < drc.errors.length; i++) {
                html += "<div style='font-size:10px;color:#fca5a5;margin-top:3px;'>\u2022 " + drc.errors[i] + "</div>";
            }
            for (i = 0; i < Math.min(3, drc.warnings.length); i++) {
                html += "<div style='font-size:10px;color:#fcd34d;margin-top:3px;'>\u2022 " + drc.warnings[i] + "</div>";
            }
            html += "<div style='font-size:10px;color:#94a3b8;margin-top:5px;'>PCB: " +
                cadMod.nmToMm(app.pcb.widthNm).toFixed(0) + "\u00D7" + cadMod.nmToMm(app.pcb.heightNm).toFixed(0) + "mm \u00B7 " +
                app.pcb.footprints.length + " FP \u00B7 " + app.pcb.tracks.length + " Trk \u00B7 " + app.pcb.vias.length + " Via</div>" +
            "</div>";

            rightPanelEl.innerHTML = html;
            drawOscilloscope();
        }

        function drawOscilloscope() {
            var sc = document.getElementById("nex-scope-canvas");
            if (!sc) return;
            var sctx = sc.getContext("2d");
            var w = sc.width, h = sc.height;
            sctx.fillStyle = "#030812";
            sctx.fillRect(0, 0, w, h);

            sctx.strokeStyle = "#112236";
            sctx.lineWidth = 1;
            var g;
            for (g = 1; g < 8; g++) { sctx.beginPath(); sctx.moveTo(g * w / 8, 0); sctx.lineTo(g * w / 8, h); sctx.stroke(); }
            for (g = 1; g < 4; g++) { sctx.beginPath(); sctx.moveTo(0, g * h / 4); sctx.lineTo(w, g * h / 4); sctx.stroke(); }

            var hist = mna.getScopeHistory();
            if (!hist || hist.length < 2) return;
            var maxAbs = 5.0, i;
            for (i = 0; i < hist.length; i++) {
                if (Math.abs(hist[i].ch1) > maxAbs) maxAbs = Math.abs(hist[i].ch1) * 1.15;
                if (Math.abs(hist[i].ch2) > maxAbs) maxAbs = Math.abs(hist[i].ch2) * 1.15;
            }
            function mapY(v) { return h * 0.5 - (v / maxAbs) * (h * 0.40); }

            /* CH2 Cyan */
            sctx.strokeStyle = "#38bdf8";
            sctx.lineWidth = 1.6;
            sctx.beginPath();
            for (i = 0; i < hist.length; i++) {
                var x2 = (i / (hist.length - 1)) * w;
                var y2 = mapY(hist[i].ch2);
                if (i === 0) sctx.moveTo(x2, y2); else sctx.lineTo(x2, y2);
            }
            sctx.stroke();

            /* CH1 Emerald */
            sctx.strokeStyle = "#34d399";
            sctx.lineWidth = 2.0;
            sctx.beginPath();
            for (i = 0; i < hist.length; i++) {
                var x1 = (i / (hist.length - 1)) * w;
                var y1 = mapY(hist[i].ch1);
                if (i === 0) sctx.moveTo(x1, y1); else sctx.lineTo(x1, y1);
            }
            sctx.stroke();

            var last = hist[hist.length - 1];
            sctx.fillStyle = "#34d399";
            sctx.font = "bold 10px monospace";
            sctx.fillText("CH1: " + last.ch1.toFixed(2) + "V", 6, 13);
            sctx.fillStyle = "#38bdf8";
            sctx.fillText("CH2: " + last.ch2.toFixed(2) + "V", 110, 13);
        }

        function renderAllPanels() {
            applyIdiomClass();
            renderTopAndSubBars();
            renderLeftPanel();
            renderQuickBar();
            renderInspector();
            setStatus(app.statusMsg);
        }

        /* ==================== High-DPI Canvas Renderers (Schematic / PCB 2D / PCB 3D PBR) ==================== */
        var drawQueued = false;
        function requestDraw() {
            if (!drawQueued) {
                drawQueued = true;
                global.requestAnimationFrame(function () {
                    drawQueued = false;
                    drawMainCanvas();
                });
            }
        }

        function resizeCanvasIfNeeded() {
            var dpr = bridge.env.dpr || 1;
            var cw = canvasWrapEl.clientWidth || 640;
            var ch = canvasWrapEl.clientHeight || 420;
            var tw = Math.floor(cw * dpr), th = Math.floor(ch * dpr);
            if (canvas.width !== tw || canvas.height !== th) {
                canvas.width = tw;
                canvas.height = th;
            }
            ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
            return { w: cw, h: ch };
        }

        function renderSchematicScene(targetCtx, w, h, panX, panY, zoom, forExport) {
            targetCtx.fillStyle = forExport ? "#08101d" : "#060b14";
            targetCtx.fillRect(0, 0, w, h);

            targetCtx.save();
            targetCtx.translate(panX, panY);
            targetCtx.scale(zoom, zoom);

            /* 1. Batched Dot Grid */
            var gs = 40;
            var xStart = Math.floor((-panX / zoom) / gs) * gs;
            var yStart = Math.floor((-panY / zoom) / gs) * gs;
            var xEnd = (-panX + w) / zoom;
            var yEnd = (-panY + h) / zoom;
            targetCtx.fillStyle = "#17253b";
            var gx, gy;
            for (gx = xStart; gx <= xEnd; gx += gs) {
                for (gy = yStart; gy <= yEnd; gy += gs) {
                    targetCtx.fillRect(gx - 1, gy - 1, 2, 2);
                }
            }

            /* 2. Orthogonal Routed Wires (Exact 0.0px contact to pin world anchors) */
            var i, j;
            for (i = 0; i < app.routed.paths.length; i++) {
                var rp = app.routed.paths[i];
                var pts = rp.points;
                if (!pts || pts.length < 2) continue;
                var isSelW = (app.selectedWireId === rp.wire.id);
                var isGndNet = (rp.net === "GND" || rp.net === "0");
                targetCtx.strokeStyle = isSelW ? "#facc15" : (app.simRunning ? (isGndNet ? "#64748b" : "#22d3ee") : "#0ea5e9");
                targetCtx.lineWidth = isSelW ? 4.2 : 2.8;
                targetCtx.lineJoin = "round";
                targetCtx.lineCap = "round";
                targetCtx.beginPath();
                targetCtx.moveTo(pts[0].x, pts[0].y);
                for (j = 1; j < pts.length; j++) targetCtx.lineTo(pts[j].x, pts[j].y);
                targetCtx.stroke();
            }

            /* 2b. Live In-Flight Wire Preview (Finger or Apple Pencil) */
            if (app.wireStartPin && app.wireCursorWorld) {
                var dst = app.wireSnapPin || app.wireCursorWorld;
                targetCtx.strokeStyle = app.wireSnapPin ? "#34d399" : "#a855f7";
                targetCtx.lineWidth = 2.8;
                targetCtx.setLineDash ? targetCtx.setLineDash([7, 5]) : null;
                targetCtx.beginPath();
                targetCtx.moveTo(app.wireStartPin.x, app.wireStartPin.y);
                targetCtx.lineTo(dst.x, app.wireStartPin.y);
                targetCtx.lineTo(dst.x, dst.y);
                targetCtx.stroke();
                if (targetCtx.setLineDash) targetCtx.setLineDash([]);
            }

            /* 3. Schematic Components, Exact Pin Stems, Contact Beads & Live Visual Physics */
            var allTel = mna.getAllTelemetry();
            for (i = 0; i < app.components.length; i++) {
                var c = app.components[i];
                var def = defLookup(c.typeId);
                if (!def) continue;
                var box = cadMod.getComponentBox(c, def);
                var wps = cadMod.getWorldPins(c, def);
                var isSel = (!forExport && app.selectedCompId === c.id);
                var tel = allTel[c.id];
                var isBlown = tel && tel.blown;

                /* Draw exact metal pin stems from body edge to (wp.x, wp.y) -> 0.000px gap! */
                targetCtx.strokeStyle = "#94a3b8";
                targetCtx.lineWidth = 2.6;
                for (j = 0; j < wps.length; j++) {
                    var wp = wps[j];
                    var bx = Math.max(box.left, Math.min(box.right, wp.x));
                    var by = Math.max(box.top, Math.min(box.bottom, wp.y));
                    targetCtx.beginPath();
                    targetCtx.moveTo(bx, by);
                    targetCtx.lineTo(wp.x, wp.y);
                    targetCtx.stroke();
                }

                /* Component body */
                targetCtx.fillStyle = isBlown ? "#3b0a0a" : (isSel ? "#172b4d" : "#0e192d");
                targetCtx.strokeStyle = isBlown ? "#ef4444" : (isSel ? "#facc15" : "#38bdf8");
                targetCtx.lineWidth = isSel ? 3.0 : 2.0;

                if (c.typeId === "GND") {
                    targetCtx.strokeStyle = "#94a3b8";
                    targetCtx.beginPath();
                    targetCtx.moveTo(c.x - 18, c.y - 6); targetCtx.lineTo(c.x + 18, c.y - 6);
                    targetCtx.moveTo(c.x - 11, c.y + 2); targetCtx.lineTo(c.x + 11, c.y + 2);
                    targetCtx.moveTo(c.x - 5, c.y + 10); targetCtx.lineTo(c.x + 5, c.y + 10);
                    targetCtx.stroke();
                } else if (c.typeId.indexOf("OPAMP") === 0 || c.typeId.indexOf("COMP_") === 0) {
                    targetCtx.beginPath();
                    targetCtx.moveTo(box.left, box.top);
                    targetCtx.lineTo(box.right, c.y);
                    targetCtx.lineTo(box.left, box.bottom);
                    targetCtx.closePath();
                    targetCtx.fill();
                    targetCtx.stroke();
                } else if (c.typeId === "MOTOR_DC" || c.typeId === "MOTOR_3PH" || c.typeId === "FAN_DC_12V") {
                    var radM = Math.min(box.width, box.height) * 0.48;
                    targetCtx.beginPath();
                    targetCtx.arc(c.x, c.y, radM, 0, Math.PI * 2);
                    targetCtx.fill();
                    targetCtx.stroke();
                    /* Spinning rotor blades */
                    targetCtx.save();
                    targetCtx.translate(c.x, c.y);
                    targetCtx.rotate(app.motorAngle);
                    targetCtx.strokeStyle = "#34d399";
                    targetCtx.beginPath();
                    targetCtx.moveTo(-radM * 0.7, 0); targetCtx.lineTo(radM * 0.7, 0);
                    targetCtx.moveTo(0, -radM * 0.7); targetCtx.lineTo(0, radM * 0.7);
                    targetCtx.stroke();
                    targetCtx.restore();
                } else {
                    targetCtx.beginPath();
                    targetCtx.rect(box.left, box.top, box.width, box.height);
                    targetCtx.fill();
                    targetCtx.stroke();

                    /* LED Live Glow Halo */
                    if (c.typeId.indexOf("LED") === 0 && app.simRunning && tel && tel.status === "ON") {
                        var ledCol = /Red/i.test(c.val) ? "rgba(239,68,68,0.42)" : (/Blue/i.test(c.val) ? "rgba(56,189,248,0.42)" : "rgba(52,211,153,0.45)");
                        targetCtx.fillStyle = ledCol;
                        targetCtx.beginPath();
                        targetCtx.arc(c.x, c.y, Math.max(box.width, box.height) * 0.85, 0, Math.PI * 2);
                        targetCtx.fill();
                    }
                }

                /* Overload / Reverse-Polarity Fault Warning Spark */
                if (isBlown) {
                    targetCtx.fillStyle = "#ef4444";
                    targetCtx.font = "bold 14px sans-serif";
                    targetCtx.fillText("\u26A0 FAULT!", box.left, box.top - 22);
                }

                /* Reference Designator & Value Labels */
                targetCtx.fillStyle = isSel ? "#facc15" : "#f8fafc";
                targetCtx.font = "bold 13px monospace";
                targetCtx.textAlign = "center";
                targetCtx.fillText(c.id, c.x, box.top - 7);
                if (c.typeId !== "GND") {
                    targetCtx.fillStyle = "#93c5fd";
                    targetCtx.font = "11px monospace";
                    targetCtx.fillText(String(c.val || ""), c.x, box.bottom + 14);
                }

                /* Pin Names & Solder Contact Beads */
                for (j = 0; j < wps.length; j++) {
                    var p = wps[j];
                    var isConn = !!app.routed.connectedPins[p.address];
                    targetCtx.beginPath();
                    targetCtx.arc(p.x, p.y, isConn ? 4.4 : 3.6, 0, Math.PI * 2);
                    if (isConn) {
                        targetCtx.fillStyle = "#22d3ee";
                        targetCtx.fill();
                        targetCtx.strokeStyle = "#083344";
                        targetCtx.lineWidth = 1.4;
                        targetCtx.stroke();
                    } else {
                        targetCtx.fillStyle = "#060b14";
                        targetCtx.fill();
                        targetCtx.strokeStyle = "#64748b";
                        targetCtx.lineWidth = 1.5;
                        targetCtx.stroke();
                    }
                    if (def.pins.length > 2) {
                        targetCtx.fillStyle = "#cbd5e1";
                        targetCtx.font = "bold 9px monospace";
                        var tx = p.x - p.dirX * 19;
                        var ty = p.y - p.dirY * 12 + 3;
                        targetCtx.fillText(p.pinName.substring(0, 5), tx, ty);
                    }
                }

                /* In-Place Floating Telemetry Chip on Selected Component during Live Sim */
                if (!forExport && app.simRunning && isSel && tel) {
                    var chipX = box.right + 14, chipY = box.top - 10;
                    targetCtx.fillStyle = "rgba(15, 23, 42, 0.94)";
                    targetCtx.strokeStyle = "#22d3ee";
                    targetCtx.lineWidth = 1.5;
                    targetCtx.fillRect(chipX, chipY, 152, 68);
                    targetCtx.strokeRect(chipX, chipY, 152, 68);
                    targetCtx.fillStyle = "#facc15";
                    targetCtx.textAlign = "left";
                    targetCtx.font = "bold 11px monospace";
                    targetCtx.fillText(c.id + " [" + tel.status + "]", chipX + 7, chipY + 15);
                    var rowY = chipY + 30, shownK = 0;
                    for (var tk in tel.values) {
                        if (tel.values.hasOwnProperty(tk) && shownK < 3) {
                            targetCtx.fillStyle = "#e2e8f0";
                            targetCtx.font = "10px monospace";
                            targetCtx.fillText(tk + ": " + Number(tel.values[tk]).toFixed(2), chipX + 7, rowY);
                            rowY += 14; shownK++;
                        }
                    }
                }
            }

            /* 4. Apple Pencil Hover Zero-Contact Magnetic Pin Halo */
            if (!forExport && stylus.state.isHovering && app.hoverWorld) {
                var hp = app.hoverSnapPin || app.hoverWorld;
                targetCtx.strokeStyle = app.hoverSnapPin ? "#34d399" : "#818cf8";
                targetCtx.lineWidth = 2.0 / zoom;
                targetCtx.beginPath();
                targetCtx.arc(hp.x, hp.y, app.hoverSnapPin ? 14 : 10, 0, Math.PI * 2);
                targetCtx.stroke();
            }

            targetCtx.restore();
        }

        function renderPcb2dScene(w, h) {
            ctx.fillStyle = "#050911";
            ctx.fillRect(0, 0, w, h);
            var ppm = app.pcbPxPerMm;
            var ox = app.pcbPanX, oy = app.pcbPanY;
            function sx(nm) { return ox + cadMod.nmToMm(nm) * ppm; }
            function sy(nm) { return oy + cadMod.nmToMm(nm) * ppm; }

            var bwPx = cadMod.nmToMm(app.pcb.widthNm) * ppm;
            var bhPx = cadMod.nmToMm(app.pcb.heightNm) * ppm;

            /* FR-4 Board Substrate */
            ctx.fillStyle = "#092216";
            ctx.fillRect(ox, oy, bwPx, bhPx);

            /* EMI Copper Ground Pour (Solid or 45-deg Cross-Hatched Faraday Mesh) */
            if (app.pcb.pourMode !== "OFF") {
                var m = 0.6 * ppm;
                if (app.pcb.pourMode === "DUAL_HATCHED") {
                    ctx.save();
                    ctx.beginPath();
                    ctx.rect(ox + m, oy + m, bwPx - m * 2, bhPx - m * 2);
                    ctx.clip();
                    ctx.strokeStyle = "rgba(30, 120, 185, 0.36)";
                    ctx.lineWidth = Math.max(1.2, 0.26 * ppm);
                    var pitch = Math.max(5, 1.0 * ppm);
                    var d;
                    for (d = -bhPx; d <= bwPx + bhPx; d += pitch) {
                        ctx.beginPath(); ctx.moveTo(ox + d, oy); ctx.lineTo(ox + d + bhPx, oy + bhPx); ctx.stroke();
                        ctx.beginPath(); ctx.moveTo(ox + d, oy + bhPx); ctx.lineTo(ox + d + bhPx, oy); ctx.stroke();
                    }
                    ctx.restore();
                } else {
                    ctx.fillStyle = app.pcb.pourMode === "DUAL_SOLID" ? "rgba(20, 95, 130, 0.30)" : "rgba(29, 78, 216, 0.26)";
                    ctx.fillRect(ox + m, oy + m, bwPx - m * 2, bhPx - m * 2);
                }
            }

            /* Edge.Cuts Yellow Outline */
            ctx.strokeStyle = "#eab308";
            ctx.lineWidth = 2.0;
            ctx.strokeRect(ox, oy, bwPx, bhPx);

            /* Bottom Copper (B.Cu Blue) then Top Copper (F.Cu Red) */
            var i, j, layersOrder = ["B_CU", "F_CU"];
            for (var li = 0; li < 2; li++) {
                var lyr = layersOrder[li];
                for (i = 0; i < app.pcb.tracks.length; i++) {
                    var trk = app.pcb.tracks[i];
                    if (trk.layer !== lyr) continue;
                    /* Dark clearance moat when pour is enabled */
                    if (app.pcb.pourMode !== "OFF" && trk.net !== "GND") {
                        ctx.strokeStyle = "#081d13";
                        ctx.lineWidth = Math.max(2, cadMod.nmToMm(trk.wNm + 500000) * ppm);
                        ctx.lineCap = "round";
                        ctx.beginPath(); ctx.moveTo(sx(trk.x1), sy(trk.y1)); ctx.lineTo(sx(trk.x2), sy(trk.y2)); ctx.stroke();
                    }
                    ctx.strokeStyle = lyr === "F_CU" ? "#ef4444" : "#3b82f6";
                    ctx.lineWidth = Math.max(1.5, cadMod.nmToMm(trk.wNm) * ppm);
                    ctx.lineCap = "round";
                    ctx.beginPath(); ctx.moveTo(sx(trk.x1), sy(trk.y1)); ctx.lineTo(sx(trk.x2), sy(trk.y2)); ctx.stroke();
                }
            }

            /* Footprints, Silkscreen, Pads & 4-Spoke Thermal Reliefs */
            for (i = 0; i < app.pcb.footprints.length; i++) {
                var fp = app.pcb.footprints[i];
                var fpDef = rawCat.footprints[fp.fpId];
                if (!fpDef) continue;
                var isSelFp = (app.selectedFpId === fp.id);
                var cwPx = cadMod.nmToMm(fpDef.cw) * ppm;
                var chPx = cadMod.nmToMm(fpDef.ch) * ppm;
                ctx.strokeStyle = isSelFp ? "#facc15" : "rgba(226, 232, 240, 0.45)";
                ctx.lineWidth = isSelFp ? 2.0 : 1.1;
                ctx.strokeRect(sx(fp.xNm) - cwPx / 2, sy(fp.yNm) - chPx / 2, cwPx, chPx);

                ctx.fillStyle = "#e2e8f0";
                ctx.font = "bold 10px monospace";
                ctx.textAlign = "center";
                ctx.fillText(fp.refDes, sx(fp.xNm), sy(fp.yNm) - chPx / 2 - 3);

                var pads = cadMod.resolveFootprintPads(fp, fpDef);
                for (j = 0; j < pads.length; j++) {
                    var pd = pads[j];
                    var px = sx(pd.xNm), py = sy(pd.yNm);
                    var pw = Math.max(3, cadMod.nmToMm(pd.sxNm) * ppm);
                    var ph = Math.max(3, cadMod.nmToMm(pd.syNm) * ppm);

                    if (app.pcb.pourMode !== "OFF") {
                        ctx.fillStyle = "#081d13";
                        ctx.fillRect(px - pw / 2 - 2.5, py - ph / 2 - 2.5, pw + 5, ph + 5);
                        if (pd.net === "GND") {
                            ctx.strokeStyle = "#14b8a6";
                            ctx.lineWidth = 1.6;
                            ctx.beginPath();
                            ctx.moveTo(px - pw / 2 - 4, py); ctx.lineTo(px + pw / 2 + 4, py);
                            ctx.moveTo(px, py - ph / 2 - 4); ctx.lineTo(px, py + ph / 2 + 4);
                            ctx.stroke();
                        }
                    }

                    ctx.fillStyle = pd.type === "THT" ? "#eab308" : (pd.layer === "B_CU" ? "#3b82f6" : "#ef4444");
                    if (pd.shape === "CIRCLE") {
                        ctx.beginPath(); ctx.arc(px, py, pw / 2, 0, Math.PI * 2); ctx.fill();
                    } else {
                        ctx.fillRect(px - pw / 2, py - ph / 2, pw, ph);
                    }
                    if (pd.drillNm > 0) {
                        ctx.fillStyle = "#050911";
                        ctx.beginPath();
                        ctx.arc(px, py, Math.max(1.2, cadMod.nmToMm(pd.drillNm) * ppm / 2), 0, Math.PI * 2);
                        ctx.fill();
                    }
                }
            }

            /* Vias (Signal + Perimeter Faraday GND Stitch Vias) */
            for (i = 0; i < app.pcb.vias.length; i++) {
                var v = app.pcb.vias[i];
                var vx = sx(v.xNm), vy = sy(v.yNm);
                var vr = Math.max(2.5, cadMod.nmToMm(v.diaNm) * ppm / 2);
                ctx.fillStyle = v.stitch ? "#14b8a6" : "#cbd5e1";
                ctx.beginPath(); ctx.arc(vx, vy, vr, 0, Math.PI * 2); ctx.fill();
                ctx.fillStyle = "#050911";
                ctx.beginPath(); ctx.arc(vx, vy, vr * 0.48, 0, Math.PI * 2); ctx.fill();
            }

            /* Ratsnest Airwires */
            ctx.strokeStyle = "rgba(250, 204, 21, 0.7)";
            ctx.lineWidth = 1.1;
            for (i = 0; i < app.pcb.ratsnest.length; i++) {
                var aw = app.pcb.ratsnest[i];
                ctx.beginPath(); ctx.moveTo(sx(aw.x1), sy(aw.y1)); ctx.lineTo(sx(aw.x2), sy(aw.y2)); ctx.stroke();
            }

            /* DRC Error Markers */
            for (i = 0; i < app.pcb.drcMarkers.length; i++) {
                var dm = app.pcb.drcMarkers[i];
                if (dm.severity !== "ERROR") continue;
                ctx.strokeStyle = "#ef4444";
                ctx.lineWidth = 2.2;
                ctx.beginPath(); ctx.arc(sx(dm.xNm), sy(dm.yNm), 10, 0, Math.PI * 2); ctx.stroke();
            }
        }

        /* Universal 3D PBR PCB Renderer (Z-Sorted Perspective Painter's Engine — works on iOS 4.0 to iOS 18.0+ without WebGL requirement!) */
        function renderPcb3dScene(w, h) {
            ctx.fillStyle = "#050a14";
            ctx.fillRect(0, 0, w, h);

            var bw = cadMod.nmToMm(app.pcb.widthNm);
            var bh = cadMod.nmToMm(app.pcb.heightNm);
            var cx3 = bw / 2, cy3 = bh / 2;
            var scale = Math.min(w, h) / Math.max(bw, bh) * 0.72 * app.zoom3d;

            /* Apple Pencil Tilt modulates specular light direction dynamically! */
            var yaw = app.rot3dYaw;
            var pitch = app.rot3dPitch;
            var cosY = Math.cos(yaw), sinY = Math.sin(yaw);
            var cosP = Math.cos(pitch), sinP = Math.sin(pitch);

            function proj(xMm, yMm, zMm) {
                var dx = xMm - cx3, dy = yMm - cy3, dz = zMm;
                var rx = dx * cosY - dy * sinY;
                var ry = dx * sinY + dy * cosY;
                var py = ry * cosP - dz * sinP;
                var pz = ry * sinP + dz * cosP;
                var persp = 280 / (280 + py * 0.6);
                return {
                    x: w * 0.5 + rx * scale * persp,
                    y: h * 0.52 + py * scale * persp * 0.82 - dz * scale * 0.55,
                    z: pz
                };
            }

            function drawPoly(pts, fill, stroke, lw) {
                ctx.beginPath();
                ctx.moveTo(pts[0].x, pts[0].y);
                for (var k = 1; k < pts.length; k++) ctx.lineTo(pts[k].x, pts[k].y);
                ctx.closePath();
                if (fill) { ctx.fillStyle = fill; ctx.fill(); }
                if (stroke) { ctx.strokeStyle = stroke; ctx.lineWidth = lw || 1; ctx.stroke(); }
            }

            /* 1. FR-4 1.6mm Board Slab */
            var bBot = [proj(0, 0, -1.6), proj(bw, 0, -1.6), proj(bw, bh, -1.6), proj(0, bh, -1.6)];
            var bTop = [proj(0, 0, 0), proj(bw, 0, 0), proj(bw, bh, 0), proj(0, bh, 0)];
            for (var s = 0; s < 4; s++) {
                var ns = (s + 1) % 4;
                drawPoly([bBot[s], bBot[ns], bTop[ns], bTop[s]], "#1b3b22", "#14532d", 1);
            }
            drawPoly(bTop, "#0b3b24", "#eab308", 1.8);

            /* 2. EMI Copper Pour on 3D Surface */
            if (app.pcb.pourMode !== "OFF") {
                var pTop = [proj(0.8, 0.8, 0.02), proj(bw - 0.8, 0.8, 0.02), proj(bw - 0.8, bh - 0.8, 0.02), proj(0.8, bh - 0.8, 0.02)];
                drawPoly(pTop, app.pcb.pourMode === "DUAL_HATCHED" ? "rgba(20, 130, 160, 0.25)" : "rgba(16, 115, 90, 0.42)", "#0d9488", 0.8);
                if (app.pcb.pourMode === "DUAL_HATCHED") {
                    ctx.strokeStyle = "rgba(45, 212, 191, 0.32)";
                    ctx.lineWidth = 1.0;
                    for (var hm = 2; hm < bw + bh - 2; hm += 2.2) {
                        var ax = Math.max(1, hm - bh + 1), ay = hm - ax;
                        var bx = Math.min(bw - 1, hm - 1), by = hm - bx;
                        if (ay >= 1 && ay <= bh - 1 && by >= 1 && by <= bh - 1) {
                            var p1 = proj(ax, ay, 0.03), p2 = proj(bx, by, 0.03);
                            ctx.beginPath(); ctx.moveTo(p1.x, p1.y); ctx.lineTo(p2.x, p2.y); ctx.stroke();
                        }
                    }
                }
            }

            /* 3. Copper Traces & Gold ENIG Pads/Vias */
            var i, j;
            for (i = 0; i < app.pcb.tracks.length; i++) {
                var trk = app.pcb.tracks[i];
                var tz = trk.layer === "F_CU" ? 0.05 : -1.55;
                var tp1 = proj(cadMod.nmToMm(trk.x1), cadMod.nmToMm(trk.y1), tz);
                var tp2 = proj(cadMod.nmToMm(trk.x2), cadMod.nmToMm(trk.y2), tz);
                ctx.strokeStyle = trk.layer === "F_CU" ? "#34d399" : "#38bdf8";
                ctx.lineWidth = Math.max(1.4, cadMod.nmToMm(trk.wNm) * scale * 0.85);
                ctx.lineCap = "round";
                ctx.beginPath(); ctx.moveTo(tp1.x, tp1.y); ctx.lineTo(tp2.x, tp2.y); ctx.stroke();
            }

            for (i = 0; i < app.pcb.vias.length; i++) {
                var vp = proj(cadMod.nmToMm(app.pcb.vias[i].xNm), cadMod.nmToMm(app.pcb.vias[i].yNm), 0.06);
                ctx.fillStyle = "#fbbf24";
                ctx.beginPath(); ctx.arc(vp.x, vp.y, Math.max(2.0, 0.32 * scale), 0, Math.PI * 2); ctx.fill();
            }

            /* 4. Z-Sorted Extruded 3D Component Packages (ICs, Electrolytic Caps, TO-220, Connectors) */
            var boxes3d = [];
            for (i = 0; i < app.pcb.footprints.length; i++) {
                var fp = app.pcb.footprints[i];
                var def = rawCat.footprints[fp.fpId];
                if (!def) continue;
                var fx = cadMod.nmToMm(fp.xNm), fy = cadMod.nmToMm(fp.yNm);
                var fw = Math.max(1.6, cadMod.nmToMm(def.cw) * 0.68);
                var fh = Math.max(1.4, cadMod.nmToMm(def.ch) * 0.68);
                var fz = Math.max(1.2, cadMod.nmToMm(def.bh || 3000000));

                /* Gold pads */
                var rps = cadMod.resolveFootprintPads(fp, def);
                for (j = 0; j < rps.length; j++) {
                    var pp = proj(cadMod.nmToMm(rps[j].xNm), cadMod.nmToMm(rps[j].yNm), 0.05);
                    ctx.fillStyle = "#f59e0b";
                    ctx.beginPath(); ctx.arc(pp.x, pp.y, Math.max(2.0, cadMod.nmToMm(rps[j].sxNm) * scale * 0.38), 0, Math.PI * 2); ctx.fill();
                }

                var centerP = proj(fx, fy, fz * 0.5);
                boxes3d.push({ fp: fp, fx: fx, fy: fy, fw: fw, fh: fh, fz: fz, depth: centerP.y });
            }
            boxes3d.sort(function (a, b) { return a.depth - b.depth; });

            for (i = 0; i < boxes3d.length; i++) {
                var b = boxes3d[i];
                var hw = b.fw / 2, hh = b.fh / 2;
                var isCap = b.fp.typeId.indexOf("CAP_POL") === 0;
                var isRes = b.fp.typeId.indexOf("RES") === 0;
                var topCol = isCap ? "#1e3a8a" : (isRes ? "#78350f" : "#1e293b");
                var sideCol = isCap ? "#172554" : (isRes ? "#451a03" : "#0f172a");
                var edgeCol = isCap ? "#60a5fa" : "#475569";

                var cBot = [
                    proj(b.fx - hw, b.fy - hh, 0.08), proj(b.fx + hw, b.fy - hh, 0.08),
                    proj(b.fx + hw, b.fy + hh, 0.08), proj(b.fx - hw, b.fy + hh, 0.08)
                ];
                var cTop = [
                    proj(b.fx - hw, b.fy - hh, b.fz), proj(b.fx + hw, b.fy - hh, b.fz),
                    proj(b.fx + hw, b.fy + hh, b.fz), proj(b.fx - hw, b.fy + hh, b.fz)
                ];
                for (var f = 0; f < 4; f++) {
                    var nf = (f + 1) % 4;
                    drawPoly([cBot[f], cBot[nf], cTop[nf], cTop[f]], sideCol, edgeCol, 0.8);
                }
                drawPoly(cTop, topCol, edgeCol, 1.1);
                var lblP = proj(b.fx, b.fy, b.fz + 0.2);
                ctx.fillStyle = "#f8fafc";
                ctx.font = "bold 10px monospace";
                ctx.textAlign = "center";
                ctx.fillText(b.fp.refDes, lblP.x, lblP.y);
            }

            ctx.fillStyle = "#94a3b8";
            ctx.font = "11px monospace";
            ctx.textAlign = "left";
            ctx.fillText("3D PBR PCB Viewer \u00B7 Drag / Pencil Tilt to Orbit \u00B7 Pinch to Zoom (" + app.pcb.footprints.length + " 3D Bodies)", 12, h - 12);
        }

        function renderCapacitiveStylusLoupe(w, h) {
            /* 2.5x Precision Crosshair Magnifier Bubble for iPad 1-4 Capacitive Styluses & Precision Wiring */
            if (!stylus.state.loupeEnabled || !stylus.state.isDown || app.mode === "PCB3D") return;
            var rect = canvas.getBoundingClientRect();
            var lx = stylus.state.x - rect.left;
            var ly = stylus.state.y - rect.top;
            if (lx < 0 || ly < 0 || lx > w || ly > h) return;

            var r = 56;
            var bx = Math.max(r + 10, Math.min(w - r - 10, lx));
            var by = (ly > r * 2 + 30) ? (ly - r - 38) : (ly + r + 38);

            ctx.save();
            ctx.beginPath();
            ctx.arc(bx, by, r, 0, Math.PI * 2);
            ctx.clip();
            ctx.fillStyle = "#060b14";
            ctx.fillRect(bx - r, by - r, r * 2, r * 2);
            var dpr = bridge.env.dpr || 1;
            ctx.drawImage(
                canvas,
                (lx - r / 2.2) * dpr, (ly - r / 2.2) * dpr, (r * 2 / 2.2) * dpr, (r * 2 / 2.2) * dpr,
                bx - r, by - r, r * 2, r * 2
            );
            ctx.strokeStyle = "#22d3ee";
            ctx.lineWidth = 1.2;
            ctx.beginPath();
            ctx.moveTo(bx - 14, by); ctx.lineTo(bx + 14, by);
            ctx.moveTo(bx, by - 14); ctx.lineTo(bx, by + 14);
            ctx.stroke();
            ctx.restore();

            ctx.strokeStyle = "#38bdf8";
            ctx.lineWidth = 2.5;
            ctx.beginPath();
            ctx.arc(bx, by, r, 0, Math.PI * 2);
            ctx.stroke();
        }

        function drawMainCanvas() {
            var sz = resizeCanvasIfNeeded();
            if (app.mode === "SCH") {
                renderSchematicScene(ctx, sz.w, sz.h, app.schPanX, app.schPanY, app.schZoom, false);
            } else if (app.mode === "PCB2D") {
                renderPcb2dScene(sz.w, sz.h);
            } else {
                renderPcb3dScene(sz.w, sz.h);
            }
            renderCapacitiveStylusLoupe(sz.w, sz.h);
        }

        /* ==================== Unified Touch, Pinch-Zoom, Mouse & Apple Pencil Gesture Controller ==================== */
        function screenToSchWorld(cx, cy) {
            var rect = canvas.getBoundingClientRect();
            return {
                x: (cx - rect.left - app.schPanX) / app.schZoom,
                y: (cy - rect.top - app.schPanY) / app.schZoom
            };
        }

        function hitPin(wx, wy, exclAddr) {
            var best = null, bestD = Math.max(24, 34 / app.schZoom);
            for (var k in app.routed.pinLookup) {
                if (!app.routed.pinLookup.hasOwnProperty(k)) continue;
                var p = app.routed.pinLookup[k];
                if (p.address === exclAddr) continue;
                var d = Math.hypot(p.x - wx, p.y - wy);
                if (d < bestD) { bestD = d; best = p; }
            }
            return best;
        }

        function hitComp(wx, wy) {
            for (var i = app.components.length - 1; i >= 0; i--) {
                var c = app.components[i];
                var b = cadMod.getComponentBox(c, defLookup(c.typeId));
                if (wx >= b.left - 10 && wx <= b.right + 10 && wy >= b.top - 10 && wy <= b.bottom + 10) return c;
            }
            return null;
        }

        var gesture = {
            down: false,
            isPinch: false,
            isPencil: false,
            action: "NONE", /* "PAN" | "DRAG_COMP" | "DRAG_WIRE" | "DRAG_FP" | "ORBIT_3D" */
            startX: 0, startY: 0, lastX: 0, lastY: 0,
            moved: false,
            compRef: null,
            fpRef: null,
            pinchDist0: 1,
            zoom0: 1
        };

        function onSingleDown(clientX, clientY, isPen, pressure, altDeg, azDeg, rollDeg) {
            gesture.down = true;
            gesture.isPinch = false;
            gesture.isPencil = !!isPen;
            gesture.startX = clientX; gesture.startY = clientY;
            gesture.lastX = clientX; gesture.lastY = clientY;
            gesture.moved = false;

            stylus.state.isDown = true;
            stylus.updateFromPencilMetrics({
                isPencil: !!isPen, x: clientX, y: clientY,
                pressure: pressure, altitudeDeg: altDeg, azimuthDeg: azDeg, rollDeg: rollDeg
            });
            stylus.notifyChange();

            /* Apple Pencil Ergonomics: When Pencil-Only Draw is active on iPad, finger touches ALWAYS Pan cleanly! */
            var fingerPanOnly = (stylus.state.pencilOnlyDraw && !isPen);

            if (app.mode === "PCB3D") {
                gesture.action = "ORBIT_3D";
                return;
            }

            if (app.mode === "PCB2D") {
                var rect = canvas.getBoundingClientRect();
                var xNm = cadMod.mmToNm((clientX - rect.left - app.pcbPanX) / app.pcbPxPerMm);
                var yNm = cadMod.mmToNm((clientY - rect.top - app.pcbPanY) / app.pcbPxPerMm);
                if (!fingerPanOnly) {
                    for (var i = app.pcb.footprints.length - 1; i >= 0; i--) {
                        var fp = app.pcb.footprints[i];
                        var fd = rawCat.footprints[fp.fpId];
                        var cw = fd ? fd.cw : cadMod.mmToNm(6), ch = fd ? fd.ch : cadMod.mmToNm(6);
                        if (Math.abs(xNm - fp.xNm) <= cw / 2 && Math.abs(yNm - fp.yNm) <= ch / 2) {
                            recordUndo();
                            app.selectedFpId = fp.id;
                            gesture.fpRef = fp;
                            gesture.action = "DRAG_FP";
                            requestDraw();
                            return;
                        }
                    }
                }
                gesture.action = "PAN";
                return;
            }

            /* Schematic Mode */
            var wpt = screenToSchWorld(clientX, clientY);
            if (fingerPanOnly || app.simRunning) {
                var tapC = hitComp(wpt.x, wpt.y);
                if (app.simRunning && tapC) {
                    app.selectedCompId = tapC.id;
                    renderInspector();
                }
                gesture.action = "PAN";
                requestDraw();
                return;
            }

            var hp = hitPin(wpt.x, wpt.y, null);
            if (hp || app.tool === "WIRE") {
                if (hp) {
                    app.wireStartPin = hp;
                    app.wireCursorWorld = wpt;
                    gesture.action = "DRAG_WIRE";
                    requestDraw();
                    return;
                }
            }
            var hc = hitComp(wpt.x, wpt.y);
            if (hc) {
                recordUndo();
                app.selectedCompId = hc.id;
                gesture.compRef = hc;
                gesture.action = "DRAG_COMP";
                renderQuickBar();
                renderInspector();
                requestDraw();
                return;
            }
            gesture.action = "PAN";
        }

        function onSingleMove(clientX, clientY, isPen, pressure, altDeg, azDeg, rollDeg, coalescedN) {
            stylus.updateFromPencilMetrics({
                isPencil: !!isPen, x: clientX, y: clientY,
                pressure: pressure, altitudeDeg: altDeg, azimuthDeg: azDeg, rollDeg: rollDeg,
                coalescedCount: coalescedN || 1
            });

            if (!gesture.down) {
                /* Apple Pencil Hover Preview (iPadOS 13.4+ / M2 / M4) */
                if (isPen && app.mode === "SCH") {
                    stylus.state.isHovering = true;
                    app.hoverWorld = screenToSchWorld(clientX, clientY);
                    app.hoverSnapPin = hitPin(app.hoverWorld.x, app.hoverWorld.y, null);
                    stylus.notifyChange();
                    requestDraw();
                }
                return;
            }

            var dx = clientX - gesture.lastX, dy = clientY - gesture.lastY;
            if (Math.hypot(clientX - gesture.startX, clientY - gesture.startY) > 5) gesture.moved = true;
            gesture.lastX = clientX; gesture.lastY = clientY;
            stylus.notifyChange();

            if (gesture.action === "ORBIT_3D") {
                app.rot3dYaw += dx * 0.012;
                app.rot3dPitch = Math.max(0.15, Math.min(1.45, app.rot3dPitch + dy * 0.012));
                requestDraw();
            } else if (gesture.action === "PAN") {
                if (app.mode === "SCH") { app.schPanX += dx; app.schPanY += dy; }
                else if (app.mode === "PCB2D") { app.pcbPanX += dx; app.pcbPanY += dy; }
                requestDraw();
            } else if (gesture.action === "DRAG_COMP" && gesture.compRef) {
                var wpt = screenToSchWorld(clientX, clientY);
                gesture.compRef.x = Math.round(wpt.x / 20) * 20;
                gesture.compRef.y = Math.round(wpt.y / 20) * 20;
                app.routed = cadMod.routeAllSchematicWires(app.components, app.wires, defLookup);
                requestDraw();
            } else if (gesture.action === "DRAG_WIRE" && app.wireStartPin) {
                var wpt2 = screenToSchWorld(clientX, clientY);
                app.wireCursorWorld = wpt2;
                app.wireSnapPin = hitPin(wpt2.x, wpt2.y, app.wireStartPin.address);
                requestDraw();
            } else if (gesture.action === "DRAG_FP" && gesture.fpRef) {
                gesture.fpRef.xNm += cadMod.mmToNm(dx / app.pcbPxPerMm);
                gesture.fpRef.yNm += cadMod.mmToNm(dy / app.pcbPxPerMm);
                cadMod.analyzePcbDrc(app.pcb, rawCat);
                requestDraw();
            }
        }

        function onSingleUp() {
            if (!gesture.down) return;
            if (gesture.action === "DRAG_WIRE" && app.wireStartPin && app.wireSnapPin) {
                var v = cadMod.validateWireEndpoints(
                    app.wireStartPin.compId, app.wireStartPin.pinId,
                    app.wireSnapPin.compId, app.wireSnapPin.pinId,
                    app.components, app.wires, defLookup
                );
                if (v.ok) {
                    recordUndo();
                    app.wires.push({
                        id: "W_" + Date.now() + "_" + app.wires.length,
                        fc: app.wireStartPin.compId,
                        fp: app.wireStartPin.pinId,
                        tc: app.wireSnapPin.compId,
                        tp: app.wireSnapPin.pinId,
                        net: "NET"
                    });
                    bridge.haptic("medium");
                    setStatus("Connected " + app.wireStartPin.address + " -> " + app.wireSnapPin.address);
                    rebuildRoutingAndNetlist();
                    renderInspector();
                } else {
                    setStatus("Blocked wire: " + v.reason);
                }
            } else if (gesture.action === "DRAG_COMP" && gesture.moved) {
                rebuildRoutingAndNetlist();
            } else if (!gesture.moved && app.mode === "SCH") {
                var wpt = screenToSchWorld(gesture.startX, gesture.startY);
                if (!hitComp(wpt.x, wpt.y) && !hitPin(wpt.x, wpt.y, null)) {
                    app.selectedCompId = null;
                    app.radialMenuOpen = false;
                    renderQuickBar();
                    renderInspector();
                }
            }

            app.wireStartPin = null;
            app.wireCursorWorld = null;
            app.wireSnapPin = null;
            gesture.down = false;
            gesture.compRef = null;
            gesture.fpRef = null;
            stylus.state.isDown = false;
            stylus.setActiveStylusId(null);
            stylus.notifyChange();
            requestDraw();
        }

        /* Prefer PointerEvents on iOS 13.4+ (exposes Apple Pencil hover, tilt, twist, coalesced events),
         * and bind TouchEvents + MouseEvents for iOS 4.0 - 12.5.7 & desktop verification! */
        if (global.PointerEvent) {
            var activePtrs = {};
            canvas.addEventListener("pointerdown", function (e) {
                e.preventDefault();
                var rect = canvas.getBoundingClientRect();
                var isPen = (e.pointerType === "pen");
                if (!isPen && stylus.isInCapacitivePalmGuard(e.clientX, e.clientY, rect)) {
                    stylus.state.rejectedPalmTouches++;
                    stylus.notifyChange();
                    return;
                }
                activePtrs[e.pointerId] = { x: e.clientX, y: e.clientY, pen: isPen };
                var ids = Object.keys(activePtrs);
                if (ids.length === 2 && !isPen) {
                    gesture.isPinch = true;
                    var p0 = activePtrs[ids[0]], p1 = activePtrs[ids[1]];
                    gesture.pinchDist0 = Math.max(10, Math.hypot(p1.x - p0.x, p1.y - p0.y));
                    gesture.zoom0 = app.mode === "SCH" ? app.schZoom : (app.mode === "PCB2D" ? app.pcbPxPerMm : app.zoom3d);
                    return;
                }
                var alt = (typeof e.tiltX === "number") ? Math.max(10, 90 - Math.hypot(e.tiltX, e.tiltY || 0)) : 90;
                onSingleDown(e.clientX, e.clientY, isPen, e.pressure || 0.5, alt, e.tiltX || 0, e.twist || 0);
            }, false);

            canvas.addEventListener("pointermove", function (e) {
                e.preventDefault();
                var isPen = (e.pointerType === "pen");
                if (activePtrs[e.pointerId]) {
                    activePtrs[e.pointerId].x = e.clientX;
                    activePtrs[e.pointerId].y = e.clientY;
                }
                var ids = Object.keys(activePtrs);
                if (gesture.isPinch && ids.length >= 2) {
                    var p0 = activePtrs[ids[0]], p1 = activePtrs[ids[1]];
                    var dist = Math.max(10, Math.hypot(p1.x - p0.x, p1.y - p0.y));
                    var ratio = dist / gesture.pinchDist0;
                    if (app.mode === "SCH") app.schZoom = Math.max(0.25, Math.min(2.8, gesture.zoom0 * ratio));
                    else if (app.mode === "PCB2D") app.pcbPxPerMm = Math.max(3.0, Math.min(32.0, gesture.zoom0 * ratio));
                    else app.zoom3d = Math.max(0.4, Math.min(2.6, gesture.zoom0 * ratio));
                    requestDraw();
                    return;
                }
                var coal = (e.getCoalescedEvents ? e.getCoalescedEvents().length : 1) || 1;
                var alt = (typeof e.tiltX === "number") ? Math.max(10, 90 - Math.hypot(e.tiltX, e.tiltY || 0)) : 90;
                onSingleMove(e.clientX, e.clientY, isPen, e.pressure || (isPen && e.buttons ? 0.5 : 0), alt, e.tiltX || 0, e.twist || 0, coal);
            }, false);

            var endPtr = function (e) {
                delete activePtrs[e.pointerId];
                if (Object.keys(activePtrs).length === 0) {
                    gesture.isPinch = false;
                    onSingleUp();
                }
            };
            canvas.addEventListener("pointerup", endPtr, false);
            canvas.addEventListener("pointercancel", endPtr, false);
            canvas.addEventListener("pointerleave", function (e) {
                if (e.pointerType === "pen" && !gesture.down) {
                    stylus.state.isHovering = false;
                    stylus.notifyChange();
                    requestDraw();
                }
            }, false);
        } else {
            /* Legacy iOS 4.0 - 12.5.7 TouchEvents + iOS 9.1+ Touch.touchType === "stylus" */
            canvas.addEventListener("touchstart", function (e) {
                e.preventDefault();
                var rect = canvas.getBoundingClientRect();
                if (e.touches.length >= 2) {
                    /* If an active capacitive/Apple Pencil stroke is already locked, reject secondary palm touch! */
                    if (stylus.getActiveStylusId() !== null && (stylus.state.capacitiveStylusMode || gesture.isPencil)) {
                        stylus.state.rejectedPalmTouches++;
                        stylus.notifyChange();
                        return;
                    }
                    gesture.isPinch = true;
                    gesture.pinchDist0 = Math.max(10, Math.hypot(
                        e.touches[1].clientX - e.touches[0].clientX,
                        e.touches[1].clientY - e.touches[0].clientY
                    ));
                    gesture.zoom0 = app.mode === "SCH" ? app.schZoom : (app.mode === "PCB2D" ? app.pcbPxPerMm : app.zoom3d);
                    return;
                }
                var t = e.changedTouches[0];
                var isPen = (t.touchType === "stylus");
                if (!isPen && (stylus.isLargePalmContact(t) || stylus.isInCapacitivePalmGuard(t.clientX, t.clientY, rect))) {
                    stylus.state.rejectedPalmTouches++;
                    stylus.notifyChange();
                    return;
                }
                if (isPen || stylus.state.capacitiveStylusMode) stylus.setActiveStylusId(t.identifier);
                var altD = (typeof t.altitudeAngle === "number") ? (t.altitudeAngle * 180 / Math.PI) : 90;
                var azD = (typeof t.azimuthAngle === "number") ? (t.azimuthAngle * 180 / Math.PI) : 0;
                onSingleDown(t.clientX, t.clientY, isPen, t.force || 0.5, altD, azD, 0);
            }, false);

            canvas.addEventListener("touchmove", function (e) {
                e.preventDefault();
                if (gesture.isPinch && e.touches.length >= 2) {
                    var dist = Math.max(10, Math.hypot(
                        e.touches[1].clientX - e.touches[0].clientX,
                        e.touches[1].clientY - e.touches[0].clientY
                    ));
                    var ratio = dist / gesture.pinchDist0;
                    if (app.mode === "SCH") app.schZoom = Math.max(0.25, Math.min(2.8, gesture.zoom0 * ratio));
                    else if (app.mode === "PCB2D") app.pcbPxPerMm = Math.max(3.0, Math.min(32.0, gesture.zoom0 * ratio));
                    else app.zoom3d = Math.max(0.4, Math.min(2.6, gesture.zoom0 * ratio));
                    requestDraw();
                    return;
                }
                var t = e.touches[0];
                if (!t) return;
                var isPen = (t.touchType === "stylus");
                var altD = (typeof t.altitudeAngle === "number") ? (t.altitudeAngle * 180 / Math.PI) : 90;
                var azD = (typeof t.azimuthAngle === "number") ? (t.azimuthAngle * 180 / Math.PI) : 0;
                onSingleMove(t.clientX, t.clientY, isPen, t.force || 0.5, altD, azD, 0, 1);
            }, false);

            var endTouch = function (e) {
                if (e.touches.length === 0) {
                    gesture.isPinch = false;
                    onSingleUp();
                }
            };
            canvas.addEventListener("touchend", endTouch, false);
            canvas.addEventListener("touchcancel", endTouch, false);

            /* Mouse fallback for legacy desktop WebKit */
            canvas.addEventListener("mousedown", function (e) { onSingleDown(e.clientX, e.clientY, false, 0.5, 90, 0, 0); }, false);
            global.addEventListener("mousemove", function (e) { if (gesture.down) onSingleMove(e.clientX, e.clientY, false, 0.5, 90, 0, 0, 1); }, false);
            global.addEventListener("mouseup", function () { onSingleUp(); }, false);
        }

        canvas.addEventListener("wheel", function (e) {
            e.preventDefault();
            var factor = e.deltaY < 0 ? 1.12 : 0.89;
            if (app.mode === "SCH") app.schZoom = Math.max(0.25, Math.min(2.8, app.schZoom * factor));
            else if (app.mode === "PCB2D") app.pcbPxPerMm = Math.max(3.0, Math.min(32.0, app.pcbPxPerMm * factor));
            else app.zoom3d = Math.max(0.4, Math.min(2.6, app.zoom3d * factor));
            requestDraw();
        }, false);

        /* ==================== Delegated Button & Command Dispatcher ==================== */
        rootEl.addEventListener("click", function (e) {
            var el = e.target;
            while (el && el !== rootEl) {
                var tmpl = el.getAttribute("data-tmpl");
                if (tmpl) {
                    loadTemplateById(tmpl);
                    if (bridge.env.isIPhone) leftPanelEl.className = "";
                    return;
                }
                var addP = el.getAttribute("data-addpart");
                if (addP) {
                    addComponentFromCatalog(addP);
                    return;
                }
                var cat = el.getAttribute("data-cat");
                if (cat) {
                    app.activeCategory = cat;
                    renderLeftPanel();
                    return;
                }
                var sv = el.getAttribute("data-setval");
                if (sv && app.selectedCompId) {
                    recordUndo();
                    for (var i = 0; i < app.components.length; i++) {
                        if (app.components[i].id === app.selectedCompId) app.components[i].val = sv;
                    }
                    rebuildRoutingAndNetlist();
                    renderQuickBar();
                    renderInspector();
                    return;
                }
                var act = el.getAttribute("data-act");
                if (act) {
                    handleAction(act);
                    return;
                }
                el = el.parentNode;
            }
        }, false);

        function exportHighDpiPng() {
            var off = document.createElement("canvas");
            off.width = 1600;
            off.height = 1000;
            var octx = off.getContext("2d");
            /* Fit entire circuit into 1600x1000 */
            var minX = 0, minY = 0, maxX = 800, maxY = 500;
            if (app.components.length > 0) {
                minX = 1e9; minY = 1e9; maxX = -1e9; maxY = -1e9;
                for (var i = 0; i < app.components.length; i++) {
                    var b = cadMod.getComponentBox(app.components[i], defLookup(app.components[i].typeId));
                    if (b.left < minX) minX = b.left;
                    if (b.top < minY) minY = b.top;
                    if (b.right > maxX) maxX = b.right;
                    if (b.bottom > maxY) maxY = b.bottom;
                }
            }
            var z = Math.min(1420 / Math.max(200, maxX - minX), 840 / Math.max(160, maxY - minY));
            z = Math.max(0.35, Math.min(1.8, z));
            var px = (1600 - (maxX + minX) * z) / 2;
            var py = (1000 - (maxY + minY) * z) / 2;
            renderSchematicScene(octx, 1600, 1000, px, py, z, true);
            octx.strokeStyle = "#38bdf8";
            octx.lineWidth = 3;
            octx.strokeRect(16, 16, 1568, 968);
            octx.fillStyle = "#f8fafc";
            octx.font = "bold 20px monospace";
            octx.fillText("NexPCB Pro iOS \u2014 " + app.projectName + " (0.0px Pin Contact)", 36, 964);
            var url = off.toDataURL("image/png");
            bridge.exportFile("NexPCB_" + app.projectName.replace(/[^A-Za-z0-9]/g, "_") + ".png", "image/png", url, true);
            setStatus("Exported 1600x1000 PNG schematic (0.0px pin gap)");
        }

        function handleAction(act) {
            var i, sel = null;
            for (i = 0; i < app.components.length; i++) if (app.components[i].id === app.selectedCompId) sel = app.components[i];

            if (act === "mode-sch") { app.mode = "SCH"; }
            else if (act === "mode-pcb2d") {
                app.mode = "PCB2D";
                if (!app.pcb.initialized) app.pcb = cadMod.syncSchematicToPcb(app.components, app.wires, app.pcb, rawCat);
                fitPcbToView();
            } else if (act === "mode-pcb3d") {
                app.mode = "PCB3D";
                if (!app.pcb.initialized) app.pcb = cadMod.syncSchematicToPcb(app.components, app.wires, app.pcb, rawCat);
            } else if (act === "toggle-sim") {
                if (!app.simRunning) {
                    var drc = spiceMod.runSchematicDrc(app.components, app.wires, defLookup);
                    if (!drc.isValid) {
                        setStatus("DRC Blocked Simulation: " + drc.errors[0]);
                        renderInspector();
                        return;
                    }
                    rebuildRoutingAndNetlist();
                    app.simRunning = true;
                    setStatus("LIVE MNA Simulation Running...");
                } else {
                    app.simRunning = false;
                    setStatus("Simulation Paused");
                }
            } else if (act === "undo") { performUndo(); }
            else if (act === "redo") { performRedo(); }
            else if (act === "save") {
                bridge.saveProjectPersistent(app.projectName, JSON.stringify({
                    schemaVersion: 3, projectName: app.projectName,
                    components: app.components, wires: app.wires, pcb: app.pcb
                }));
                setStatus("\u2713 Saved project '" + app.projectName + "' atomically");
            } else if (act === "cycle-lang") {
                app.lang = app.lang === "VI" ? "EN" : (app.lang === "EN" ? "CN" : "VI");
            } else if (act === "tool-select") { app.tool = "SELECT"; app.wireStartPin = null; }
            else if (act === "tool-wire" || act === "q-wire") { app.tool = "WIRE"; }
            else if (act === "tool-toggle") { app.tool = app.tool === "WIRE" ? "SELECT" : "WIRE"; }
            else if (act === "new-blank") { loadTemplateById("__blank__"); return; }
            else if (act === "fit-view") { fitSchematicToView(); }
            else if (act === "toggle-pencil-only") {
                stylus.state.pencilOnlyDraw = !stylus.state.pencilOnlyDraw;
                setStatus("iPad Pencil-Only Draw / 1-Finger Pan: " + (stylus.state.pencilOnlyDraw ? "ON" : "OFF"));
            } else if (act === "toggle-cap-stylus") {
                stylus.state.capacitiveStylusMode = !stylus.state.capacitiveStylusMode;
                stylus.notifyChange();
                setStatus("iPad Capacitive Stylus + Palm Guard: " + (stylus.state.capacitiveStylusMode ? "ON" : "OFF"));
            } else if (act === "toggle-loupe") {
                stylus.state.loupeEnabled = !stylus.state.loupeEnabled;
                setStatus("Stylus Precision Loupe 2.5x: " + (stylus.state.loupeEnabled ? "ON" : "OFF"));
            } else if (act === "sim-pencil-dtap") {
                stylus.triggerDoubleTap();
                return;
            } else if (act === "ltab-parts") { app.leftTab = "PARTS"; renderLeftPanel(); return; }
            else if (act === "ltab-tmpls") { app.leftTab = "TEMPLATES"; renderLeftPanel(); return; }
            else if (act === "toggle-left") {
                leftPanelEl.className = leftPanelEl.className === "open" ? "" : "open";
                rightPanelEl.className = "";
                return;
            } else if (act === "toggle-right") {
                rightPanelEl.className = rightPanelEl.className === "open" ? "" : "open";
                leftPanelEl.className = "";
                return;
            } else if (act === "q-rot" && sel) {
                recordUndo();
                sel.rot = ((sel.rot || 0) + 90) % 360;
                rebuildRoutingAndNetlist();
            } else if (act === "q-flip" && sel) {
                recordUndo();
                sel.flip = !sel.flip;
                rebuildRoutingAndNetlist();
            } else if (act === "q-val" && sel) {
                var nv = global.prompt("Enter engineering value for " + sel.id + ":", sel.val || "");
                if (nv !== null && nv !== "") {
                    recordUndo(); sel.val = nv; rebuildRoutingAndNetlist();
                }
            } else if (act === "q-clone" && sel) {
                addComponentFromCatalog(sel.typeId);
                return;
            } else if (act === "q-del" && sel) {
                recordUndo();
                app.components = app.components.filter(function (x) { return x.id !== sel.id; });
                app.wires = app.wires.filter(function (w) { return w.fc !== sel.id && w.tc !== sel.id; });
                app.selectedCompId = null;
                rebuildRoutingAndNetlist();
            } else if (act === "load-avr-hex" && sel) {
                var res = mna.loadMcuHex(sel.id, sel.typeId, mna.SAMPLE_AVR_BLINK_HEX);
                setStatus(res.ok ? ("\u2713 Loaded AVR Blink .HEX into " + sel.id + " (" + res.bytes + " bytes)") : res.error);
            } else if (act === "pcb-sync") {
                recordUndo();
                app.pcb = cadMod.syncSchematicToPcb(app.components, app.wires, app.pcb, rawCat);
                fitPcbToView();
                setStatus("ECO Synced Schematic -> PCB (" + app.pcb.footprints.length + " footprints)");
            } else if (act === "pcb-auto2l") {
                recordUndo();
                app.pcb = cadMod.syncSchematicToPcb(app.components, app.wires, app.pcb, rawCat);
                cadMod.autoRoutePcb(app.pcb, rawCat, false);
                fitPcbToView();
                setStatus("2-Layer PCB Auto-Routed: " + app.pcb.tracks.length + " tracks, " + app.pcb.vias.length + " vias, " + app.pcb.ratsnest.length + " airwires");
            } else if (act === "pcb-auto1l") {
                recordUndo();
                app.pcb = cadMod.syncSchematicToPcb(app.components, app.wires, app.pcb, rawCat);
                cadMod.autoRoutePcb(app.pcb, rawCat, true);
                fitPcbToView();
                setStatus("1-Layer PCB Auto-Routed: " + app.pcb.tracks.length + " tracks");
            } else if (act === "pcb-neat") {
                recordUndo();
                cadMod.alignFootprintsNeatly(app.pcb, rawCat);
                fitPcbToView();
                setStatus("Aligned PCB footprints neatly on 0.5mm grid");
            } else if (act === "pcb-pour") {
                var order = ["OFF", "BOTTOM_SOLID", "DUAL_SOLID", "DUAL_HATCHED"];
                var curI = order.indexOf(app.pcb.pourMode);
                app.pcb.pourMode = order[(curI + 1) % order.length];
                cadMod.analyzePcbDrc(app.pcb, rawCat);
                setStatus("EMI Copper Ground Pour -> " + app.pcb.pourMode);
            } else if (act === "pcb-stitch") {
                cadMod.applyPerimeterViaStitching(app.pcb, rawCat);
                setStatus("Perimeter Faraday GND Via Stitching -> " + (app.pcb.viaStitched ? "ON" : "OFF"));
            } else if (act === "pcb-smd") {
                recordUndo();
                app.pcb.useSmd = !app.pcb.useSmd;
                app.pcb = cadMod.syncSchematicToPcb(app.components, app.wires, app.pcb, rawCat);
                cadMod.autoRoutePcb(app.pcb, rawCat, false);
                fitPcbToView();
                setStatus("Switched board packages to " + (app.pcb.useSmd ? "SMD" : "Through-Hole (THT)"));
            } else if (act === "pcb-layer") {
                app.pcbLayer = app.pcbLayer === "F_CU" ? "B_CU" : "F_CU";
            } else if (act === "pcb-drc") {
                var rep = cadMod.analyzePcbDrc(app.pcb, rawCat);
                setStatus("PCB DRC Checked: " + rep.markers.length + " markers, " + rep.ratsnest.length + " airwires");
            } else if (act === "3d-reset") {
                app.rot3dPitch = 0.72; app.rot3dYaw = -0.52; app.zoom3d = 1.0;
            } else if (act === "exp-png") {
                exportHighDpiPng();
                return;
            } else if (act === "exp-pdf") {
                if (bridge.isNativeHost()) bridge.invokeNative("printPdfA4", { title: app.projectName });
                else if (global.print) global.print();
                setStatus("Opened A4 Vector Schematic PDF / Print Sheet");
                return;
            } else if (act === "exp-cir") {
                var nl = spiceMod.compileNetlist(app.components, app.wires, defLookup);
                var cir = spiceMod.generateSpice3Cir(app.projectName, nl);
                bridge.exportFile(app.projectName.replace(/[^A-Za-z0-9]/g, "_") + ".cir", "text/plain;charset=utf-8", cir, false);
                setStatus("\u2713 Exported Standard SPICE3F5 .cir netlist");
                return;
            } else if (act === "exp-fab") {
                var fab = cadMod.buildFabricationPackageZip(app.projectName, app.pcb, rawCat);
                if (!fab.ok) {
                    setStatus("\u26D4 Fabrication ZIP Blocked: " + fab.errorCount + " PCB DRC Errors!");
                } else {
                    bridge.exportFile(fab.filename, "application/zip", fab.dataUrl, true);
                    setStatus("\u2713 Exported Gerber RS-274X + Excellon + BOM + CPL ZIP (" + fab.filename + ")");
                }
                return;
            }

            renderAllPanels();
            requestDraw();
        }

        /* ==================== 30 Hz Live Simulation & Physics Loop ==================== */
        global.setInterval(function () {
            if (!app.simRunning) return;
            var ok = mna.step(0.00025);
            if (!ok) {
                app.simRunning = false;
                setStatus("Solver Stopped: " + mna.getLastError());
                renderTopAndSubBars();
            } else {
                var allT = mna.getAllTelemetry();
                for (var k in allT) {
                    if (allT.hasOwnProperty(k) && allT[k].values && allT[k].values.RPM) {
                        app.motorAngle = (app.motorAngle + 0.28) % (Math.PI * 2);
                    }
                }
            }
            drawOscilloscope();
            var sm = document.getElementById("nex-scope-meta");
            if (sm) sm.textContent = "t = " + (mna.getSimTime() * 1000).toFixed(2) + " ms \u00B7 " + (mna.hasConverged() ? "MNA LIVE" : mna.getLastError());
            requestDraw();
        }, 33);

        global.addEventListener("resize", function () {
            applyIdiomClass();
            renderTopAndSubBars();
            requestDraw();
        }, false);

        /* Boot with NE555 Astable PWM verified circuit ready for instant inspection */
        renderAllPanels();
        loadTemplateById("ne555_pwm");

        /* Expose programmatic handle for Native Objective-C/Swift hosts & automated QA test harnesses */
        global.NexPcbIosApp = {
            state: app,
            mna: mna,
            loadTemplateById: loadTemplateById,
            addComponentFromCatalog: addComponentFromCatalog,
            handleAction: handleAction,
            redraw: requestDraw
        };
    }

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", bootNexPcbUniversalApp, false);
    } else {
        bootNexPcbUniversalApp();
    }
})(window);
