package com.walkon.app.webview

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.ScoliaConnectionState
import com.walkon.app.data.ScoliaRepository
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

class ScoliaWebViewManager(
    context: Context,
    private val repository: ScoliaRepository,
) {

    val webView: WebView = WebView(context.applicationContext)
    private var isInitialized = false
    private var pendingAutoStart: Pair<Int, Int>? = null
    private var pendingAutoStartStartedAtMs: Long = 0L
    private val webViewManagerScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    init {
        webViewManagerScope.launch {
            repository.connectionState.collect { state ->
                if (state == ScoliaConnectionState.IN_GAME) {
                    pendingAutoStart = null
                    repository.setAutoStartStep(null)
                }
            }
        }
        webViewManagerScope.launch {
            repository.autoStartWarningResIds.collect { _ ->
                pendingAutoStart = null
            }
        }
        webViewManagerScope.launch {
            repository.autoStartStepResId.collect { stepResId ->
                if (stepResId == null) {
                    pendingAutoStart = null
                }
            }
        }
    }

    fun ensureInitialized(urlToLoad: String = DEFAULT_SCOLIA_URL) {
        if (!isInitialized) {
            isInitialized = true
            setupWebView(urlToLoad)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun setupWebView(urlToLoad: String = "https://game.scoliadarts.com/game") {
        repository.setBrowserActive(true)
        try {
            val setAudioMutedMethod = webView.javaClass.getMethod("setAudioMuted", Boolean::class.javaPrimitiveType)
            setAudioMutedMethod.invoke(webView, true)
        } catch (e: Exception) {
            Log.w(TAG, "setAudioMuted konnte nicht aufgerufen werden: ${e.message}")
        }

        // 1. JavaScript & Storage
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.databaseEnabled = true
        webView.settings.cacheMode = WebSettings.LOAD_DEFAULT

        // 2. User-Agent (Desktop Chrome)
        webView.settings.userAgentString =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        // 3. Protocol & Cookie Management
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        // 4. Debugging & Chrome Client (Debugging nur im Debug-Build aktivieren)
        webView.webChromeClient = WebChromeClient()
        if (0 != (webView.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // 5. JavaScript Interface Brücke
        webView.addJavascriptInterface(repository.javaScriptInterface, "AndroidApp")

        // 6. WebViewClient mit AdBlocker für PostHog Tracking & frühzeitiger Hook-Injektion
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                Log.d(TAG, "Webseite startet Laden: $url")
                injectScoliaHook()
                webView.evaluateJavascript(
                    """
                    (function() {
                        try {
                            window.__scoliaAutoLoginAttempted = false;
                            if (window.__scoliaAutoLoginTimer) {
                                clearInterval(window.__scoliaAutoLoginTimer);
                                window.__scoliaAutoLoginTimer = null;
                            }
                        } catch(e) {}
                    })();
                    """.trimIndent(),
                    null
                )
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?,
            ): WebResourceResponse? {
                val url = request?.url?.toString() ?: ""

                if (url.contains("posthog.com", ignoreCase = true)) {
                    return WebResourceResponse(
                        "application/json",
                        "UTF-8",
                        ByteArrayInputStream("{}".toByteArray()),
                    )
                }

                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                Log.d(TAG, "Webseite geladen: $url")
                CookieManager.getInstance().flush()
                injectScoliaHook()
                tryAutoLogin()
                startLocalHealthCheck()

                val pending = pendingAutoStart
                if (pending != null && repository.connectionState.value != ScoliaConnectionState.IN_GAME && System.currentTimeMillis() - pendingAutoStartStartedAtMs < AUTO_START_MAX_DURATION_MS) {
                    repository.setAutoStartStep(R.string.scolia_autostart_step_browser)
                    injectAutoStartScript(pending.first, pending.second)
                } else if (pending != null && System.currentTimeMillis() - pendingAutoStartStartedAtMs >= AUTO_START_MAX_DURATION_MS) {
                    pendingAutoStart = null
                    repository.setAutoStartStep(null)
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: android.webkit.RenderProcessGoneDetail?
            ): Boolean {
                val didCrash = detail?.didCrash() ?: true
                Log.e(WalkOnScoliaTag, "WebView Render Process Gone! didCrash: $didCrash")
                repository.logDiagnosticWarning("WebView Render Process Gone! didCrash: $didCrash")
                repository.javaScriptInterface.onWebSocketStateChanged(false)
                repository.setBrowserActive(false)
                return true
            }
        }

        // 7. URL Laden
        webView.loadUrl(urlToLoad)
    }

    private fun tryAutoLogin() {
        val settings = webView.context.appContainer.settingsManager
        val email = settings.scoliaEmail
        val password = settings.scoliaPassword
        if (email.isBlank() || password.isBlank()) {
            return
        }

        val quotedEmail = JSONObject.quote(email)
        val quotedPassword = JSONObject.quote(password)

        val jsCode = """
            (function() {
                try {
                    if (window.__scoliaAutoLoginAttempted) return;
                    if (window.__scoliaAutoLoginTimer) return;

                    let attempts = 0;
                    const maxAttempts = $AUTO_LOGIN_MAX_ATTEMPTS;
                    const intervalMs = $AUTO_LOGIN_INTERVAL_MS;

                    window.__scoliaAutoLoginTimer = setInterval(function() {
                        try {
                            attempts++;
                            const emailInput = document.getElementById('email');
                            const passInput = document.getElementById('password');

                            const isVisible = function(el) {
                                return el && el.offsetParent !== null;
                            };

                            if (emailInput && passInput && isVisible(emailInput) && isVisible(passInput)) {
                                clearInterval(window.__scoliaAutoLoginTimer);
                                window.__scoliaAutoLoginTimer = null;

                                if (window.__scoliaAutoLoginAttempted) return;
                                window.__scoliaAutoLoginAttempted = true;

                                const setInputValue = function(input, value) {
                                    const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                                    if (setter) {
                                        setter.call(input, value);
                                    } else {
                                        input.value = value;
                                    }
                                    ['input', 'change', 'blur'].forEach(function(eventType) {
                                        input.dispatchEvent(new Event(eventType, { bubbles: true }));
                                    });
                                };

                                setInputValue(emailInput, $quotedEmail);
                                setInputValue(passInput, $quotedPassword);

                                setTimeout(function() {
                                    try {
                                        const form = passInput.closest('form');
                                        const submitBtn = form ? form.querySelector('button[type="submit"]') : document.querySelector('button[type="submit"]');
                                        if (submitBtn) {
                                            submitBtn.click();
                                        }
                                    } catch(e) {}
                                }, $AUTO_LOGIN_SUBMIT_DELAY_MS);
                            } else if (attempts >= maxAttempts) {
                                clearInterval(window.__scoliaAutoLoginTimer);
                                window.__scoliaAutoLoginTimer = null;
                            }
                        } catch(e) {}
                    }, intervalMs);
                } catch(e) {}
            })();
        """.trimIndent()

        webView.evaluateJavascript(jsCode, null)
    }

    private var healthCheckJob: kotlinx.coroutines.Job? = null
    private val healthCheckScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob())

    fun startLocalHealthCheck() {
        stopLocalHealthCheck()
        healthCheckJob = healthCheckScope.launch {
            while (true) {
                kotlinx.coroutines.delay(HEALTH_CHECK_INTERVAL_MS)
                try {
                    val js = "(function() { try { return window.__scoliaSockets && window.__scoliaSockets.some(function(s) { return s.readyState === 1; }); } catch(e) { return false; } })();"
                    
                    var replied = false
                    webView.evaluateJavascript(js) { result ->
                        replied = true
                        val isActive = result?.trim()?.lowercase() == "true"
                        if (!isActive) {
                            val msg = "Lokaler Healthcheck: Keine aktiven Sockets gefunden (Ergebnis: $result)"
                            Log.w(WalkOnScoliaTag, msg)
                            repository.logDiagnosticWarning(msg)
                            repository.javaScriptInterface.onWebSocketStateChanged(false)
                        }
                    }

                    // Warten auf Antwort mit Timeout
                    val timeoutStart = System.currentTimeMillis()
                    while (!replied && System.currentTimeMillis() - timeoutStart < HEALTH_CHECK_REPLY_TIMEOUT_MS) {
                        kotlinx.coroutines.delay(100L)
                    }

                    if (!replied) {
                        val msg = "Lokaler Healthcheck: Timeout beim Warten auf JS-Antwort"
                        Log.w(WalkOnScoliaTag, msg)
                        repository.logDiagnosticWarning(msg)
                        repository.javaScriptInterface.onWebSocketStateChanged(false)
                    }
                } catch (e: Exception) {
                    Log.e(WalkOnScoliaTag, "Fehler im lokalen Healthcheck", e)
                }
            }
        }
    }

    fun stopLocalHealthCheck() {
        healthCheckJob?.cancel()
        healthCheckJob = null
    }

    private fun injectScoliaHook() {
        val jsCode = """
            (function() {
                try {
                    const muteAllMedia = function() {
                        const mediaEls = document.querySelectorAll('audio, video');
                        mediaEls.forEach(function(el) {
                            el.muted = true;
                            el.volume = 0;
                        });
                    };
                    muteAllMedia();

                    if (window.HTMLMediaElement && !window.HTMLMediaElement.__isMutedHooked) {
                        window.HTMLMediaElement.__isMutedHooked = true;
                        const origPlay = HTMLMediaElement.prototype.play;
                        HTMLMediaElement.prototype.play = function() {
                            this.muted = true;
                            this.volume = 0;
                            return origPlay.apply(this, arguments);
                        };
                    }

                    if (window.Audio && !window.Audio.__isMutedHooked) {
                        window.Audio.__isMutedHooked = true;
                        const origAudioPlay = Audio.prototype.play;
                        Audio.prototype.play = function() {
                            this.muted = true;
                            this.volume = 0;
                            return origAudioPlay.apply(this, arguments);
                        };
                    }

                    const AudioCtxClass = window.AudioContext || window.webkitAudioContext;
                    if (AudioCtxClass && !AudioCtxClass.__isMutedHooked) {
                        AudioCtxClass.__isMutedHooked = true;
                        if (AudioCtxClass.prototype.createGain) {
                            const origCreateGain = AudioCtxClass.prototype.createGain;
                            AudioCtxClass.prototype.createGain = function() {
                                const gainNode = origCreateGain.apply(this, arguments);
                                if (gainNode && gainNode.gain) {
                                    try { gainNode.gain.setValueAtTime(0, 0); } catch(e) {}
                                    gainNode.gain.value = 0;
                                }
                                return gainNode;
                            };
                        }
                    }

                    if (window.MutationObserver && !window.__scoliaMediaObserver) {
                        window.__scoliaMediaObserver = new MutationObserver(function() {
                            muteAllMedia();
                        });
                        if (document.body || document.documentElement) {
                            window.__scoliaMediaObserver.observe(document.body || document.documentElement, {
                                childList: true,
                                subtree: true
                            });
                        }
                    }
                } catch(e) {}

                window.__scoliaSockets = window.__scoliaSockets || [];
                
                if (window.WebSocket && window.WebSocket.__isHooked) return;
                
                const OriginalWebSocket = window.WebSocket;
                if (!OriginalWebSocket) return;
                
                const WebSocketProxy = new Proxy(OriginalWebSocket, {
                    construct(target, args) {
                        const ws = new target(...args);
                        
                        window.__scoliaSockets.push(ws);
                        
                        function removeSocket() {
                            const idx = window.__scoliaSockets.indexOf(ws);
                            if (idx !== -1) {
                                window.__scoliaSockets.splice(idx, 1);
                            }
                        }
                        
                        function handleMessage(event) {
                            if (event.__scoliaProcessed) return;
                            event.__scoliaProcessed = true;
                            try {
                                if (window.AndroidApp && window.AndroidApp.onScoliaMessage) {
                                    window.AndroidApp.onScoliaMessage(event.data);
                                }
                            } catch (e) {
                                // Ignoriert Fehler
                            }
                        }

                        ws.addEventListener('open', function() {
                            try {
                                if (window.AndroidApp && window.AndroidApp.onWebSocketStateChanged) {
                                    window.AndroidApp.onWebSocketStateChanged(true);
                                }
                            } catch (e) {}
                        });

                        ws.addEventListener('close', function() {
                            removeSocket();
                            try {
                                if (window.AndroidApp && window.AndroidApp.onWebSocketStateChanged) {
                                    window.AndroidApp.onWebSocketStateChanged(false);
                                }
                            } catch (e) {}
                        });

                        ws.addEventListener('error', function() {
                            removeSocket();
                            try {
                                if (window.AndroidApp && window.AndroidApp.onWebSocketStateChanged) {
                                    window.AndroidApp.onWebSocketStateChanged(false);
                                }
                            } catch (e) {}
                        });

                        ws.addEventListener('message', handleMessage);

                        let realOnMessage = null;
                        Object.defineProperty(ws, 'onmessage', {
                            get() {
                                return realOnMessage;
                            },
                            set(fn) {
                                if (typeof fn === 'function') {
                                    realOnMessage = function(event) {
                                        handleMessage(event);
                                        return fn.apply(this, arguments);
                                    };
                                } else {
                                    realOnMessage = fn;
                                }
                            },
                            configurable: true,
                            enumerable: true
                        });
                        
                        return ws;
                    }
                });
                
                window.WebSocket = WebSocketProxy;
                window.WebSocket.__isHooked = true;
                console.log("🎯 Scolia WebSocket Hook aktiv!");

                if (!window.__scoliaBoardNameTimer) {
                    window.__scoliaBoardNameTimer = setInterval(function() {
                        try {
                            const path = window.location.pathname || '';
                            const boardInfo = document.querySelector('.styles_boardInfo__i6EQ9');
                            const calibrateBtn = document.querySelector('button[data-game-action="calibrate"], button[aria-label="Calibrate board"]');
                            const isCalibrateVisible = !!(calibrateBtn && (calibrateBtn.offsetParent !== null || calibrateBtn.getClientRects().length > 0));
                            const setupSelector = document.getElementById('game-setup-game-selector-X01');
                            const isSetupVisible = !!(setupSelector && (setupSelector.offsetParent !== null || setupSelector.getClientRects().length > 0));

                            if (path.includes('/dashboard') || path.includes('/login')) {
                                window.__scoliaLastKnownBoardName = null;
                            } else if (boardInfo) {
                                let boardName = null;
                                const labels = boardInfo.querySelectorAll('.styles_label__5JPJE');
                                labels.forEach(function(lbl) {
                                    if (lbl.textContent && lbl.textContent.trim().includes('Board-Name:')) {
                                        const parent = lbl.parentElement;
                                        if (parent) {
                                            const valEl = parent.querySelector('.styles_value__AUPgg');
                                            if (valEl && valEl.textContent) {
                                                boardName = valEl.textContent.trim();
                                            }
                                        }
                                    }
                                });
                                if (!boardName) {
                                    const joinBtn = boardInfo.querySelector('button[aria-label^="Join board:"]') || document.querySelector('button[aria-label^="Join board:"]');
                                    if (joinBtn) {
                                        const aria = joinBtn.getAttribute('aria-label') || '';
                                        boardName = aria.replace('Join board:', '').trim();
                                    }
                                }
                                if (boardName) {
                                    window.__scoliaLastKnownBoardName = boardName;
                                }
                            } else if (calibrateBtn) {
                                if (!window.__scoliaLastKnownBoardName) {
                                    window.__scoliaLastKnownBoardName = "Scolia Board";
                                }
                            }

                            if (window.AndroidApp && window.AndroidApp.onBoardNameChanged) {
                                window.AndroidApp.onBoardNameChanged(window.__scoliaLastKnownBoardName);
                            }

                            if (isCalibrateVisible && !isSetupVisible) {
                                window.__scoliaWasInMatchDom = true;
                                if (window.AndroidApp && window.AndroidApp.onMatchStartedInDom) {
                                    window.AndroidApp.onMatchStartedInDom();
                                }
                            } else if (window.__scoliaWasInMatchDom && (!isCalibrateVisible || isSetupVisible)) {
                                window.__scoliaWasInMatchDom = false;
                                if (window.AndroidApp && window.AndroidApp.onMatchEndedInDom) {
                                    window.AndroidApp.onMatchEndedInDom();
                                }
                            }
                        } catch(e) {}
                    }, $BOARD_NAME_CHECK_INTERVAL_MS);
                }
            })();
        """.trimIndent()

        webView.evaluateJavascript(jsCode, null)
    }

    fun startAutoMatch(noBoardWarningResId: Int, missingLoginWarningResId: Int) {
        pendingAutoStart = noBoardWarningResId to missingLoginWarningResId
        pendingAutoStartStartedAtMs = System.currentTimeMillis()
        repository.setAutoStartStep(R.string.scolia_autostart_step_browser)
        ensureInitialized()
        webView.onResume()

        val url = webView.url
        if (url != null && url.contains("scoliadarts.com", ignoreCase = true)) {
            injectAutoStartScript(noBoardWarningResId, missingLoginWarningResId)
        }
    }

    private fun injectAutoStartScript(noBoardWarningResId: Int, missingLoginWarningResId: Int) {
        val settings = webView.context.appContainer.settingsManager
        val hasCredentials = settings.scoliaEmail.isNotBlank() && settings.scoliaPassword.isNotBlank()

        val jsCode = """
            (function() {
                try {
                    if (window.__scoliaAutoStartTimer) {
                        clearInterval(window.__scoliaAutoStartTimer);
                        window.__scoliaAutoStartTimer = null;
                    }

                    const noBoardResId = $noBoardWarningResId;
                    const missingLoginResId = $missingLoginWarningResId;
                    const hasCredentials = $hasCredentials;
                    const maxDurationMs = $AUTO_START_MAX_DURATION_MS;
                    const autoStartStartTime = Date.now();

                    let gamePageStartTime = null;
                    let clickedX01Selector = false;

                    window.__scoliaAutoStartTimer = setInterval(function() {
                        try {
                            if (Date.now() - autoStartStartTime >= maxDurationMs) {
                                clearInterval(window.__scoliaAutoStartTimer);
                                window.__scoliaAutoStartTimer = null;
                                if (window.AndroidApp && window.AndroidApp.clearAutoStartStep) {
                                    window.AndroidApp.clearAutoStartStep();
                                }
                                return;
                            }

                            const path = window.location.pathname;
                            const dashboardLink = document.querySelector('a[href="/dashboard"]');
                            const x01Selector = document.getElementById('game-setup-game-selector-X01');
                            const boardInfo = document.querySelector('.styles_boardInfo__i6EQ9');
                            const calibrateBtn = document.querySelector('button[data-game-action="calibrate"], button[aria-label="Calibrate board"]');

                            // 1. Bereits im Spiel
                            if (calibrateBtn || (dashboardLink && (path.includes('/match') || path.includes('/live')))) {
                                clearInterval(window.__scoliaAutoStartTimer);
                                window.__scoliaAutoStartTimer = null;
                                if (window.AndroidApp && window.AndroidApp.onMatchStartedInDom) {
                                    window.AndroidApp.onMatchStartedInDom();
                                }
                                return;
                            }

                            // 2. Login-Seite (/login oder #email & #password sichtbar)
                            const emailInput = document.getElementById('email');
                            const passInput = document.getElementById('password');
                            const isLoginPage = path.includes('/login') || (emailInput && passInput && emailInput.offsetParent !== null);
                            if (isLoginPage) {
                                if (!hasCredentials) {
                                    clearInterval(window.__scoliaAutoStartTimer);
                                    window.__scoliaAutoStartTimer = null;
                                    if (window.AndroidApp && window.AndroidApp.onAutoStartFailed) {
                                        window.AndroidApp.onAutoStartFailed(missingLoginResId);
                                    }
                                    return;
                                }
                                if (window.AndroidApp && window.AndroidApp.setAutoStartStepInt) {
                                    window.AndroidApp.setAutoStartStepInt(${R.string.scolia_autostart_step_login});
                                }
                                return;
                            }

                            // 3. Lobby (/dashboard)
                            const gameLink = document.querySelector('a[href="/game"]');
                            if (gameLink && !path.includes('/game')) {
                                gameLink.click();
                                return;
                            }

                            // 4. Board-Auswahl auf /game
                            if (path.includes('/game')) {
                                if (!gamePageStartTime) {
                                    gamePageStartTime = Date.now();
                                }

                                const isBoardConnected = x01Selector || boardInfo;
                                const joinBtn = document.querySelector('button[aria-label^="Join board:"]');

                                if (!isBoardConnected) {
                                    if (window.AndroidApp && window.AndroidApp.setAutoStartStepInt) {
                                        window.AndroidApp.setAutoStartStepInt(${R.string.scolia_autostart_step_board});
                                    }
                                    if (joinBtn && joinBtn.offsetParent !== null) {
                                        joinBtn.click();
                                    } else {
                                        if (Date.now() - gamePageStartTime >= $BOARD_ONLINE_TIMEOUT_MS) {
                                            clearInterval(window.__scoliaAutoStartTimer);
                                            window.__scoliaAutoStartTimer = null;
                                            if (window.AndroidApp && window.AndroidApp.onAutoStartFailed) {
                                                window.AndroidApp.onAutoStartFailed(noBoardResId);
                                            }
                                            return;
                                        }
                                        return;
                                    }
                                }

                                // 5. X01 wählen & 9999-Preset starten
                                const presetCards = Array.from(document.querySelectorAll('.styles_preset__58ImK'));
                                let targetCard = presetCards.find(function(card) {
                                    const config = card.querySelector('.styles_gameConfiguration__6fcC0');
                                    return config && config.textContent && config.textContent.trim().startsWith('9999');
                                });

                                if (!targetCard) {
                                    targetCard = presetCards.find(function(card) {
                                        return card.querySelector('button[id^="load-preset-"]');
                                    });
                                }

                                if (targetCard) {
                                    const presetButtons = Array.from(targetCard.querySelectorAll('button[id^="load-preset-"]'));
                                    const startBtn = presetButtons.find(function(btn) {
                                        const cls = btn.className || '';
                                        const txt = (btn.textContent || '').trim().toLowerCase();
                                        return cls.includes('Primary') || txt === 'jetzt starten' || txt === 'start now';
                                    }) || (presetButtons.length > 0 ? presetButtons[presetButtons.length - 1] : null);

                                    if (startBtn) {
                                        if (startBtn.disabled) {
                                            if (!clickedX01Selector && x01Selector) {
                                                x01Selector.click();
                                                clickedX01Selector = true;
                                            }
                                        } else {
                                            startBtn.click();
                                            clearInterval(window.__scoliaAutoStartTimer);
                                            window.__scoliaAutoStartTimer = null;
                                            if (window.AndroidApp && window.AndroidApp.onAutoStartCompleted) {
                                                window.AndroidApp.onAutoStartCompleted();
                                            }
                                            setTimeout(function() {
                                                try {
                                                    const setupSelector = document.getElementById('game-setup-game-selector-X01');
                                                    const isSetupVisible = !!(setupSelector && (setupSelector.offsetParent !== null || setupSelector.getClientRects().length > 0));
                                                    if (!isSetupVisible && window.AndroidApp && window.AndroidApp.onMatchStartedInDom) {
                                                        window.AndroidApp.onMatchStartedInDom();
                                                    }
                                                } catch(e) {}
                                            }, $MATCH_START_VERIFY_DELAY_MS);
                                        }
                                    }
                                }
                            }
                        } catch(e) {}
                    }, $AUTO_START_POLL_INTERVAL_MS);
                } catch(e) {}
            })();
        """.trimIndent()

        webView.evaluateJavascript(jsCode, null)
    }

    companion object {
        const val DEFAULT_SCOLIA_URL = "https://game.scoliadarts.com/game"
        private const val TAG = "ScoliaWebViewManager"
        private const val WalkOnScoliaTag = "WalkOnScolia"
        private const val HEALTH_CHECK_INTERVAL_MS = 10_000L
        private const val HEALTH_CHECK_REPLY_TIMEOUT_MS = 3_000L
        private const val AUTO_LOGIN_INTERVAL_MS = 300L
        private const val AUTO_LOGIN_MAX_ATTEMPTS = 50
        private const val AUTO_LOGIN_SUBMIT_DELAY_MS = 250L
        private const val BOARD_NAME_CHECK_INTERVAL_MS = 1500L
        private const val AUTO_START_POLL_INTERVAL_MS = 400L
        private const val BOARD_ONLINE_TIMEOUT_MS = 10_000L
        private const val AUTO_START_MAX_DURATION_MS = 30_000L
        private const val MATCH_START_VERIFY_DELAY_MS = 1500L
    }
}
