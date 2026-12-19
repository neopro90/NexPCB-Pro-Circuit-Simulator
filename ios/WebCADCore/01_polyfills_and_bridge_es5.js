/*
 * NexPCB Pro iOS Universal Engine — Module 01: iOS 4.0-18.0+ Polyfills, Native Bridge & iPad Stylus / Apple Pencil Driver
 * Strict ECMAScript 5 (ES5) — 0 ES6 tokens (compatible with iOS 4.0 JavaScriptCore on armv6/armv7 up to iOS 18 WKWebView on arm64).
 */
(function (global) {
    "use strict";

    /* ==================== 1. iOS 4.0 - 5.1 ES5 & Math Polyfills ==================== */
    if (!Function.prototype.bind) {
        Function.prototype.bind = function (oThis) {
            var aArgs = Array.prototype.slice.call(arguments, 1);
            var fToBind = this;
            var FNOP = function () {};
            var fBound = function () {
                return fToBind.apply(
                    this instanceof FNOP ? this : oThis,
                    aArgs.concat(Array.prototype.slice.call(arguments))
                );
            };
            if (this.prototype) {
                FNOP.prototype = this.prototype;
            }
            fBound.prototype = new FNOP();
            return fBound;
        };
    }
    if (!Date.now) {
        Date.now = function () { return new Date().getTime(); };
    }
    if (!Object.keys) {
        Object.keys = function (obj) {
            var res = [];
            for (var k in obj) {
                if (Object.prototype.hasOwnProperty.call(obj, k)) res.push(k);
            }
            return res;
        };
    }
    if (!Array.isArray) {
        Array.isArray = function (arg) {
            return Object.prototype.toString.call(arg) === "[object Array]";
        };
    }
    if (!Math.hypot) {
        Math.hypot = function (dx, dy) {
            return Math.sqrt(dx * dx + dy * dy);
        };
    }
    if (!Math.tanh) {
        Math.tanh = function (x) {
            if (x > 20) return 1;
            if (x < -20) return -1;
            var e2x = Math.exp(2 * x);
            return (e2x - 1) / (e2x + 1);
        };
    }
    if (!Math.log10) {
        Math.log10 = function (x) { return Math.log(x) / Math.LN10; };
    }
    if (!global.requestAnimationFrame) {
        global.requestAnimationFrame = global.webkitRequestAnimationFrame || function (cb) {
            return global.setTimeout(function () { cb(Date.now()); }, 16);
        };
        global.cancelAnimationFrame = global.webkitCancelAnimationFrame || function (id) {
            global.clearTimeout(id);
        };
    }

    /* ==================== 2. iOS Firmware, Device Idiom & Tier Detector ==================== */
    function detectIosEnvironment() {
        var ua = (global.navigator && global.navigator.userAgent) ? global.navigator.userAgent : "";
        var platform = (global.navigator && global.navigator.platform) ? global.navigator.platform : "";
        var maxTouch = (global.navigator && global.navigator.maxTouchPoints) ? global.navigator.maxTouchPoints : 0;

        /* iPadOS 13+ desktop-class UA reports MacIntel with maxTouchPoints >= 2 */
        var isIPad = /iPad/i.test(ua) || (platform === "MacIntel" && maxTouch > 1);
        var isIPhone = /iPhone|iPod/i.test(ua) && !isIPad;
        var iosMajor = 0;
        var iosMinor = 0;
        var m = ua.match(/OS (\d+)_(\d+)/i);
        if (m) {
            iosMajor = parseInt(m[1], 10) || 0;
            iosMinor = parseInt(m[2], 10) || 0;
        } else if (isIPad && maxTouch > 1) {
            iosMajor = 16;
        }

        /* Query overrides for testing & desktop simulator preview (?idiom=ipad|iphone&ios=4|9|17) */
        var qs = (global.location && global.location.search) ? global.location.search : "";
        if (qs.indexOf("idiom=ipad") >= 0) { isIPad = true; isIPhone = false; }
        if (qs.indexOf("idiom=iphone") >= 0) { isIPhone = true; isIPad = false; }
        var qIos = qs.match(/[?&]ios=(\d+)/);
        if (qIos) { iosMajor = parseInt(qIos[1], 10) || iosMajor; }

        /* Viewport fallback when opened in desktop WebView / test runner */
        var vw = global.innerWidth || document.documentElement.clientWidth || 1024;
        var vh = global.innerHeight || document.documentElement.clientHeight || 768;
        var minSide = Math.min(vw, vh);
        var effectiveIdiom = isIPad ? "ipad" : (isIPhone ? "iphone" : (vw >= 740 && minSide >= 500 ? "ipad" : "iphone"));

        var firmwareTier = 3;
        if (iosMajor > 0 && iosMajor <= 8) firmwareTier = 1;
        else if (iosMajor >= 9 && iosMajor <= 12) firmwareTier = 2;
        else if (global.__NEX_FORCED_TIER__) firmwareTier = global.__NEX_FORCED_TIER__;

        return {
            isIPad: effectiveIdiom === "ipad",
            isIPhone: effectiveIdiom === "iphone",
            idiom: effectiveIdiom,
            iosMajor: iosMajor,
            iosMinor: iosMinor,
            firmwareTier: firmwareTier,
            dpr: Math.min(3, global.devicePixelRatio || 1),
            hasNativeWkBridge: !!(global.webkit && global.webkit.messageHandlers && global.webkit.messageHandlers.nexpcb),
            hasNativeLegacyBridge: !!global.__NEX_LEGACY_UIWEBVIEW__
        };
    }

    /* ==================== 3. Multi-Tier Native iOS Bridge (iOS 4 UIWebView + iOS 9-18 WKWebView + Standalone) ==================== */
    var pendingCallbacks = {};
    var nextReqId = 1;

    var NexIosBridge = {
        env: detectIosEnvironment(),

        refreshEnv: function () {
            this.env = detectIosEnvironment();
            return this.env;
        },

        isNativeHost: function () {
            return !!(this.env.hasNativeWkBridge || global.__NEX_LEGACY_UIWEBVIEW__ || global.__NEX_NATIVE_HOST__);
        },

        invokeNative: function (action, payload, callback) {
            var reqId = "req_" + (nextReqId++);
            if (callback) {
                pendingCallbacks[reqId] = callback;
            }
            var msg = { reqId: reqId, action: action, payload: payload || {} };

            if (global.webkit && global.webkit.messageHandlers && global.webkit.messageHandlers.nexpcb) {
                try {
                    global.webkit.messageHandlers.nexpcb.postMessage(msg);
                    return true;
                } catch (e1) {}
            }
            if (global.__NEX_LEGACY_UIWEBVIEW__) {
                /* iOS 4.0 - 8.4.1 UIWebView synchronous iframe bridge */
                try {
                    var iframe = document.createElement("iframe");
                    iframe.style.display = "none";
                    iframe.src = "nexpcb-bridge://invoke?msg=" + encodeURIComponent(JSON.stringify(msg));
                    document.documentElement.appendChild(iframe);
                    global.setTimeout(function () {
                        if (iframe.parentNode) iframe.parentNode.removeChild(iframe);
                    }, 0);
                    return true;
                } catch (e2) {}
            }
            if (callback) {
                delete pendingCallbacks[reqId];
                callback({ ok: false, fallback: true });
            }
            return false;
        },

        handleNativeResponse: function (reqId, responseObj) {
            var cb = pendingCallbacks[reqId];
            if (cb) {
                delete pendingCallbacks[reqId];
                cb(responseObj || { ok: true });
            }
        },

        haptic: function (kind) {
            if (this.isNativeHost()) {
                this.invokeNative("haptic", { kind: kind || "light" });
            }
        },

        saveProjectPersistent: function (projectId, jsonStr) {
            try {
                if (global.localStorage) {
                    global.localStorage.setItem("nexpcb_v3_proj_" + projectId, jsonStr);
                }
            } catch (e) {}
            if (this.isNativeHost()) {
                this.invokeNative("saveProjectFile", { projectId: projectId, content: jsonStr });
            }
        },

        exportFile: function (filename, mimeType, contentOrDataUrl, isBase64) {
            if (this.isNativeHost()) {
                this.invokeNative("exportShareFile", {
                    filename: filename,
                    mimeType: mimeType,
                    data: contentOrDataUrl,
                    isBase64: !!isBase64
                });
                return true;
            }
            try {
                var a = document.createElement("a");
                if (isBase64 && contentOrDataUrl.indexOf("data:") === 0) {
                    a.href = contentOrDataUrl;
                } else if (global.Blob && global.URL && global.URL.createObjectURL) {
                    var blob = new global.Blob([contentOrDataUrl], { type: mimeType || "text/plain;charset=utf-8" });
                    a.href = global.URL.createObjectURL(blob);
                } else {
                    a.href = "data:" + (mimeType || "text/plain") + ";charset=utf-8," + encodeURIComponent(contentOrDataUrl);
                }
                a.download = filename;
                document.body.appendChild(a);
                a.click();
                global.setTimeout(function () {
                    if (a.parentNode) a.parentNode.removeChild(a);
                }, 200);
                return true;
            } catch (err) {
                return false;
            }
        }
    };

    global.__nexNativeCallback = function (reqId, payload) {
        NexIosBridge.handleNativeResponse(reqId, payload);
    };

    /* ==================== 4. Universal iPad Stylus & Apple Pencil Driver (iOS 4 Capacitive -> iOS 18 Pencil Pro) ==================== */
    function createStylusEngine() {
        var state = {
            /* Modes:
             * - pencilOnlyDraw: when true on iPad, Apple Pencil draws/wires/routes while 1-finger pans without accidental edits!
             * - capacitiveStylusMode: for iOS 4.2-8.4.1 iPad 1-4 passive styluses (enables Wrist-Guard Palm Rejection + 2.5x Precision Crosshair Loupe)
             * - handedness: "right" (bottom-right palm guard) or "left" (bottom-left palm guard)
             */
            pencilDetected: false,
            pencilModel: "None", /* "Capacitive Stylus", "Apple Pencil (1/2)", "Apple Pencil Pro" */
            pencilOnlyDraw: false,
            capacitiveStylusMode: false,
            loupeEnabled: false,
            handedness: "right",
            doubleTapAction: "toggleWireSelect", /* "toggleWireSelect" | "toggleLayer" | "undo" */

            /* Live telemetry */
            isHovering: false,
            isDown: false,
            pointerType: "touch", /* "pen" | "touch" | "mouse" */
            x: 0,
            y: 0,
            pressure: 0,       /* 0.0 .. 1.0 */
            altitudeDeg: 90,   /* 0 (flat) .. 90 (perpendicular) */
            azimuthDeg: 0,     /* -180 .. +180 */
            rollDeg: 0,        /* Apple Pencil Pro barrel roll */
            hoverZ: 0,         /* 0.0 .. 1.0 normalized hover distance */
            coalescedCount: 1,
            rejectedPalmTouches: 0,

            /* Callbacks wired by CAD Workspace */
            onDoubleTap: null,
            onSqueeze: null,
            onBarrelRoll: null,
            onHoverMove: null,
            onFirmPressAction: null,
            onStateChanged: null
        };

        var activeStylusId = null;
        var firmPressTriggered = false;

        function notifyChange() {
            if (state.onStateChanged) state.onStateChanged(state);
        }

        function isInCapacitivePalmGuard(clientX, clientY, rect) {
            if (!state.capacitiveStylusMode || activeStylusId !== null) return false;
            var relX = (clientX - rect.left) / Math.max(1, rect.width);
            var relY = (clientY - rect.top) / Math.max(1, rect.height);
            /* Bottom outer wrist-rest corner on iPad when writing with passive capacitive stylus */
            if (relY > 0.78) {
                if (state.handedness === "right" && relX > 0.74) return true;
                if (state.handedness === "left" && relX < 0.26) return true;
            }
            return false;
        }

        function isLargePalmContact(touch) {
            /* iOS 8+ majorRadius / Touch.radiusX: human palm typically > 22pt radius */
            var rx = touch.radiusX || touch.webkitRadiusX || 0;
            var ry = touch.radiusY || touch.webkitRadiusY || 0;
            return (rx > 22 || ry > 22);
        }

        function updateFromPencilMetrics(metrics) {
            if (metrics.isPencil) {
                if (!state.pencilDetected) {
                    state.pencilDetected = true;
                    /* Auto-enable Pencil-Only Draw / 1-Finger Pan ergonomics on iPad first contact */
                    if (NexIosBridge.env.isIPad) {
                        state.pencilOnlyDraw = true;
                    }
                }
                if (metrics.rollDeg && Math.abs(metrics.rollDeg) > 0.01) {
                    state.pencilModel = "Apple Pencil Pro";
                } else if (state.pencilModel === "None" || state.pencilModel === "Capacitive Stylus") {
                    state.pencilModel = "Apple Pencil";
                }
            } else if (state.capacitiveStylusMode && state.pencilModel === "None") {
                state.pencilModel = "Capacitive Stylus";
            }

            state.pointerType = metrics.isPencil ? "pen" : (metrics.pointerType || "touch");
            state.x = metrics.x;
            state.y = metrics.y;
            state.pressure = (typeof metrics.pressure === "number") ? Math.max(0, Math.min(1, metrics.pressure)) : (state.isDown ? 0.5 : 0);
            if (typeof metrics.altitudeDeg === "number") state.altitudeDeg = metrics.altitudeDeg;
            if (typeof metrics.azimuthDeg === "number") state.azimuthDeg = metrics.azimuthDeg;
            if (typeof metrics.rollDeg === "number") {
                var prevRoll = state.rollDeg;
                state.rollDeg = metrics.rollDeg;
                if (state.onBarrelRoll && Math.abs(state.rollDeg - prevRoll) >= 2.0) {
                    state.onBarrelRoll(state.rollDeg);
                }
            }
            if (typeof metrics.hoverZ === "number") state.hoverZ = metrics.hoverZ;
            if (typeof metrics.coalescedCount === "number") state.coalescedCount = metrics.coalescedCount;

            /* Firm-press Apple Pencil action (force >= 0.85 while downed -> quick drop Via / Junction) */
            if (metrics.isPencil && state.isDown && state.pressure >= 0.86 && !firmPressTriggered) {
                firmPressTriggered = true;
                if (state.onFirmPressAction) {
                    state.onFirmPressAction(state.x, state.y, state.pressure);
                }
            }
            if (!state.isDown) {
                firmPressTriggered = false;
            }
        }

        /* Native Objective-C / Swift Pencil injection hook (240 Hz UITouchTypeStylus + UIPencilInteraction + UIHoverGestureRecognizer) */
        global.__nexInjectPencilEvent = function (evt) {
            if (!evt) return;
            if (evt.kind === "doubleTap") {
                state.pencilDetected = true;
                if (state.onDoubleTap) state.onDoubleTap(evt.preferredAction || state.doubleTapAction);
                notifyChange();
                return;
            }
            if (evt.kind === "squeeze") {
                state.pencilDetected = true;
                state.pencilModel = "Apple Pencil Pro";
                if (state.onSqueeze) state.onSqueeze(evt.x || state.x, evt.y || state.y);
                notifyChange();
                return;
            }
            if (evt.kind === "hover") {
                state.isHovering = (evt.phase !== "ended");
                updateFromPencilMetrics({
                    isPencil: true,
                    x: evt.x || 0,
                    y: evt.y || 0,
                    pressure: 0,
                    altitudeDeg: evt.altitudeDeg,
                    azimuthDeg: evt.azimuthDeg,
                    rollDeg: evt.rollDeg,
                    hoverZ: evt.zOffset || 0.25
                });
                if (state.onHoverMove) state.onHoverMove(state.x, state.y, state.isHovering, state);
                notifyChange();
                return;
            }
            if (evt.kind === "stroke") {
                state.isDown = (evt.phase === "began" || evt.phase === "moved");
                state.isHovering = false;
                updateFromPencilMetrics({
                    isPencil: true,
                    x: evt.x || 0,
                    y: evt.y || 0,
                    pressure: evt.forceNorm || 0.5,
                    altitudeDeg: evt.altitudeDeg,
                    azimuthDeg: evt.azimuthDeg,
                    rollDeg: evt.rollDeg,
                    coalescedCount: evt.coalescedCount || 1
                });
                notifyChange();
            }
        };

        return {
            state: state,
            isInCapacitivePalmGuard: isInCapacitivePalmGuard,
            isLargePalmContact: isLargePalmContact,
            updateFromPencilMetrics: updateFromPencilMetrics,
            setActiveStylusId: function (id) { activeStylusId = id; },
            getActiveStylusId: function () { return activeStylusId; },
            triggerDoubleTap: function () {
                if (state.onDoubleTap) state.onDoubleTap(state.doubleTapAction);
                notifyChange();
            },
            triggerSqueeze: function (x, y) {
                if (state.onSqueeze) state.onSqueeze(x, y);
                notifyChange();
            },
            notifyChange: notifyChange
        };
    }

    global.NexIosBridge = NexIosBridge;
    global.NexStylusEngine = createStylusEngine();
})(window);
