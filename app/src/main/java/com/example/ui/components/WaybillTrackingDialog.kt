package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.TrackingChannel
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

private const val CHINA_POST_WAYBILL_URL = "https://dey.11185.cn/wx/#/waybillSearch"

private class TrackingProgressBridge(
    private val mainHandler: Handler,
    private val onStatusUpdate: (message: String, completed: Boolean) -> Unit
) {
    @JavascriptInterface
    fun onStatus(message: String?, completed: Boolean) {
        val text = message.orEmpty().trim()
        if (text.isBlank()) return
        mainHandler.post {
            onStatusUpdate(text, completed)
        }
    }
}

private fun isAllowedChinaPostHost(host: String?): Boolean {
    val normalized = host.orEmpty().lowercase()
    return normalized == "11185.cn" ||
        normalized.endsWith(".11185.cn") ||
        normalized == "ems.com.cn" ||
        normalized.endsWith(".ems.com.cn")
}

private const val DISABLE_WEBGL_DIALOG_JS = """
(function(){
  if(window.__youxinWebglDisabled)return;
  window.__youxinWebglDisabled=true;
  function wrap(proto){
    if(!proto||typeof proto.getContext!=='function')return;
    var orig=proto.getContext;
    proto.getContext=function(type){
      var t=String(type||'').toLowerCase();
      if(t==='webgl'||t==='webgl2'||t==='experimental-webgl'||t==='webkit-3d'||t==='moz-webgl'){
        return null;
      }
      return orig.apply(this,arguments);
    };
  }
  try{wrap(window.HTMLCanvasElement&&window.HTMLCanvasElement.prototype);}catch(e){}
  try{wrap(window.OffscreenCanvas&&window.OffscreenCanvas.prototype);}catch(e){}
})();
"""

private fun parkTrackingWebView(webView: WebView?) {
    if (webView == null) return
    runCatching {
        webView.evaluateJavascript(
            """
            (function(){
              if(window.__chinaPostFillTimer){clearInterval(window.__chinaPostFillTimer);window.__chinaPostFillTimer=null;}
              if(window.__chinaPostFillMutationTimer){clearTimeout(window.__chinaPostFillMutationTimer);window.__chinaPostFillMutationTimer=null;}
              if(window.__chinaPostFillObserver){try{window.__chinaPostFillObserver.disconnect();}catch(e){}window.__chinaPostFillObserver=null;}
              if(window.__chinaPostFillState){window.__chinaPostFillState=null;}
            })();
            """.trimIndent(),
            null
        )
        webView.stopLoading()
        webView.removeJavascriptInterface("ChinaPostBridge")
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = null
        webView.loadUrl("about:blank")
        (webView.parent as? ViewGroup)?.removeView(webView)
    }
}

private fun destroyCrashedTrackingWebView(webView: WebView?, mainHandler: Handler) {
    if (webView == null) return
    runCatching {
        webView.stopLoading()
        webView.removeJavascriptInterface("ChinaPostBridge")
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = null
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.removeAllViews()
    }
    mainHandler.postDelayed({
        runCatching { webView.destroy() }
    }, 350L)
}

/**
 * Fast, two-phase DOM-reactive helper for https://dey.11185.cn/wx/#/waybillSearch:
 * Phase 1: Fill the waybill input as soon as Vue mounts it (while the right button still says "取消").
 * Phase 2: Watch via MutationObserver (including characterData) for Vue to flip "取消" -> "确认",
 *          then click "确认" immediately without touching phone-tail popups.
 */
private fun buildChinaPostFillAndConfirmJs(
    trackingNumber: String,
    forceRestart: Boolean = false
): String {
    val quotedTracking = JSONObject.quote(trackingNumber.trim())
    return """
        (function() {
          var trackingNo = $quotedTracking;
          var forceRestart = ${if (forceRestart) "true" else "false"};

          if (window.__chinaPostFillState && !forceRestart) {
            // Re-kick immediately if not yet confirmed (e.g. called again on onPageFinished)
            if (!window.__chinaPostFillState.confirmed && typeof window.__chinaPostFillTick === 'function') {
              window.__chinaPostFillTick();
            }
            return;
          }
          if (window.__chinaPostFillTimer) {
            window.clearInterval(window.__chinaPostFillTimer);
          }
          if (window.__chinaPostFillMutationTimer) {
            window.clearTimeout(window.__chinaPostFillMutationTimer);
            window.__chinaPostFillMutationTimer = null;
          }
          if (window.__chinaPostFillObserver) {
            try { window.__chinaPostFillObserver.disconnect(); } catch (e) {}
          }

          var state = {
            filled: false,
            filledAt: 0,
            confirmed: false,
            lastStatus: ''
          };
          window.__chinaPostFillState = state;

          function reportStatus(msg, done) {
            if (!msg || (state.lastStatus === msg && !done)) return;
            state.lastStatus = msg;
            try {
              if (window.ChinaPostBridge) {
                window.ChinaPostBridge.onStatus(msg, Boolean(done));
              }
            } catch (e) {}
          }

          function stopWatching() {
            if (window.__chinaPostFillTimer) {
              window.clearInterval(window.__chinaPostFillTimer);
              window.__chinaPostFillTimer = null;
            }
            if (window.__chinaPostFillMutationTimer) {
              window.clearTimeout(window.__chinaPostFillMutationTimer);
              window.__chinaPostFillMutationTimer = null;
            }
            if (window.__chinaPostFillObserver) {
              try { window.__chinaPostFillObserver.disconnect(); } catch (e) {}
              window.__chinaPostFillObserver = null;
            }
          }

          function isVisible(el) {
            if (!el) return false;
            var style = window.getComputedStyle(el);
            if (!style || style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) {
              return false;
            }
            var rect = el.getBoundingClientRect();
            return rect.width > 0 && rect.height > 0;
          }

          function cleanText(el) {
            return String((el && (el.innerText || el.textContent)) || '').replace(/\s+/g, '').trim();
          }

          function setNativeValue(el, value) {
            try { el.focus(); } catch (e) {}
            var proto = Object.getPrototypeOf(el);
            var desc = Object.getOwnPropertyDescriptor(proto, 'value') ||
              Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value') ||
              Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value');
            if (desc && desc.set) {
              desc.set.call(el, value);
            } else {
              el.value = value;
            }
            try {
              el.dispatchEvent(new Event('compositionstart', { bubbles: true }));
              el.dispatchEvent(new Event('compositionend', { bubbles: true }));
            } catch (e) {}
            try {
              el.dispatchEvent(new InputEvent('input', { bubbles: true, data: value, inputType: 'insertText' }));
            } catch (e) {
              el.dispatchEvent(new Event('input', { bubbles: true }));
            }
            el.dispatchEvent(new Event('change', { bubbles: true }));
          }

          function findSearchInput() {
            var prioritySelectors = [
              'input[placeholder*="邮件号"]',
              'input[placeholder*="运单"]',
              'input[placeholder*="单号"]',
              'input[placeholder*="快递"]',
              '.van-search input',
              '.van-field__control',
              'input[type="search"]'
            ];
            for (var i = 0; i < prioritySelectors.length; i++) {
              var el = document.querySelector(prioritySelectors[i]);
              if (el && isVisible(el) && !el.disabled && !el.readOnly && !el.closest('.van-dialog, .van-popup, [role="dialog"]')) {
                return el;
              }
            }
            var inputs = Array.from(document.querySelectorAll('input, textarea')).filter(function(el) {
              if (!isVisible(el) || el.disabled || el.readOnly) return false;
              var t = (el.type || 'text').toLowerCase();
              if (t === 'hidden' || t === 'checkbox' || t === 'radio' || t === 'button' || t === 'submit') return false;
              if (el.closest('.van-dialog, .van-popup, [role="dialog"]')) return false;
              return true;
            });
            return inputs[0] || null;
          }

          var confirmTextRegex = /^(确认|查询|立即查询|查件|搜索)$/;

          function findConfirmButton() {
            // Priority 1: Vant search right-side action — ONLY after Vue flips "取消" -> "确认"
            var vantAction = document.querySelector('.van-search__action');
            if (vantAction && isVisible(vantAction)) {
              var actionText = cleanText(vantAction);
              if (confirmTextRegex.test(actionText)) {
                return vantAction.querySelector('div, span, button') || vantAction;
              }
            }
            // Priority 2: Exact text match for "确认" / "查询" / "立即查询" (never matching "取消" or "查询历史")
            var candidates = Array.from(document.querySelectorAll('button, [role="button"], a, div, span')).filter(function(el) {
              if (!isVisible(el) || el.disabled) return false;
              if (el.closest('.van-dialog, .van-popup, [role="dialog"]')) return false;
              var txt = cleanText(el);
              if (!confirmTextRegex.test(txt)) return false;
              return el.children.length <= 1;
            });
            candidates.sort(function(a, b) {
              var aIsConfirm = cleanText(a) === '确认' ? 0 : 1;
              var bIsConfirm = cleanText(b) === '确认' ? 0 : 1;
              if (aIsConfirm !== bIsConfirm) return aIsConfirm - bIsConfirm;
              return a.children.length - b.children.length;
            });
            return candidates[0] || null;
          }

          function triggerClick(el) {
            try {
              if (typeof el.click === 'function') {
                el.click();
                return;
              }
              var rect = el.getBoundingClientRect();
              var cx = rect.left + rect.width / 2;
              var cy = rect.top + rect.height / 2;
              el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, clientX: cx, clientY: cy }));
            } catch (e) {}
          }

          function tryFillAndConfirm() {
            if (state.confirmed) return;
            var inputEl = findSearchInput();
            if (!inputEl) return;

            // Phase 1: Fill the tracking number immediately even while right-side button still says "取消"
            if (!state.filled || String(inputEl.value || '').trim() !== trackingNo) {
              setNativeValue(inputEl, trackingNo);
              state.filled = true;
              state.filledAt = Date.now();
              reportStatus('已填入单号，正在点击确认…', false);
            }

            // Phase 2: Click "确认" as soon as Vue flips "取消" -> "确认"
            var confirmBtn = findConfirmButton();
            if (confirmBtn) {
              state.confirmed = true;
              stopWatching();
              window.setTimeout(function() {
                triggerClick(confirmBtn);
                try { inputEl.blur(); } catch (e) {}
                reportStatus('已自动填入单号并点击确认', true);
              }, 60);
              return;
            }

            // Fallback: if after 1.4s no explicit confirm button appeared, submit via Enter key
            if (state.filled && Date.now() - state.filledAt > 1400) {
              state.confirmed = true;
              stopWatching();
              try {
                inputEl.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                inputEl.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                var form = inputEl.closest('form');
                if (form) form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
                inputEl.blur();
              } catch (e) {}
              reportStatus('已填入单号，请确认查询结果', true);
            }
          }

          window.__chinaPostFillTick = tryFillAndConfirm;
          tryFillAndConfirm();

          var ticks = 0;
          window.__chinaPostFillTimer = window.setInterval(function() {
            ticks += 1;
            tryFillAndConfirm();
            if (state.confirmed || ticks > 120) {
              stopWatching();
            }
          }, 100);

          var observeTarget = document.body || document.documentElement;
          if (typeof MutationObserver === 'function' && observeTarget) {
            window.__chinaPostFillObserver = new MutationObserver(function() {
              if (state.confirmed || window.__chinaPostFillMutationTimer) return;
              window.__chinaPostFillMutationTimer = window.setTimeout(function() {
                window.__chinaPostFillMutationTimer = null;
                tryFillAndConfirm();
              }, 80);
            });
            window.__chinaPostFillObserver.observe(observeTarget, {
              childList: true,
              subtree: true,
              characterData: true
            });
          }
        })();
    """.trimIndent()
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WaybillTrackingDialog(
    trackingNumber: String,
    channel: TrackingChannel = TrackingChannel.CHINA_POST,
    reusableWebViewHolder: Array<WebView?>? = null,
    onDismiss: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val latestTrackingNumber by rememberUpdatedState(trackingNumber)
    val targetUrl = CHINA_POST_WAYBILL_URL
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val isWebViewAlive = remember { AtomicBoolean(false) }
    var loadProgress by remember { mutableIntStateOf(15) }
    var isPageLoading by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("正在打开查件页…") }
    var rendererCrashed by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    fun injectFillScript(view: WebView?, forceRestart: Boolean) {
        if (view == null || !isWebViewAlive.get()) return
        runCatching {
            view.evaluateJavascript(
                buildChinaPostFillAndConfirmJs(
                    trackingNumber = latestTrackingNumber,
                    forceRestart = forceRestart
                ),
                null
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isWebViewAlive.set(false)
            webViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.label_tracking_dialog_title),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = trackingNumber,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoCodeFontFamily
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("tracking_dialog_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                rendererCrashed = false
                                isPageLoading = true
                                loadProgress = 15
                                statusText = "正在重新加载查件页…"
                                val current = webViewRef
                                if (current != null && isWebViewAlive.get()) {
                                    current.loadUrl(targetUrl)
                                } else {
                                    reloadNonce += 1
                                }
                            },
                            modifier = Modifier.testTag("tracking_dialog_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.action_refresh)
                            )
                        }
                    }
                )

                if (isPageLoading) {
                    LinearProgressIndicator(
                        progress = { (loadProgress / 100f).coerceIn(0.12f, 0.98f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Compact status strip with one-tap refill assist
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    border = BorderStroke(0.5.dp, extColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    statusText = "正在重新填入单号…"
                                    injectFillScript(webViewRef, forceRestart = true)
                                }
                                .testTag("tracking_refill_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.AutoFixHigh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = stringResource(R.string.action_refill_tracking),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                if (rendererCrashed) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = AppIcons.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "查询页面渲染进程已重置，请点击重试",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = {
                                    rendererCrashed = false
                                    isPageLoading = true
                                    loadProgress = 15
                                    statusText = "正在重新打开查件页…"
                                    reloadNonce += 1
                                },
                                modifier = Modifier.testTag("tracking_crash_retry_button")
                            ) {
                                Text(text = stringResource(R.string.action_retry))
                            }
                        }
                    }
                } else {
                    key(reloadNonce) {
                        AndroidView(
                            factory = { context ->
                                val pooled = reusableWebViewHolder?.get(0)
                                val webView = if (pooled != null) {
                                    (pooled.parent as? ViewGroup)?.removeView(pooled)
                                    pooled
                                } else {
                                    WebView(context).also { created ->
                                        reusableWebViewHolder?.set(0, created)
                                    }
                                }
                                webView.apply {
                                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(
                                            WebView.RENDERER_PRIORITY_IMPORTANT,
                                            false
                                        )
                                    }
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        cacheMode = WebSettings.LOAD_DEFAULT
                                        userAgentString = WebSettings.getDefaultUserAgent(context)
                                        allowFileAccess = false
                                        allowContentAccess = false
                                        setSupportMultipleWindows(false)
                                        javaScriptCanOpenWindowsAutomatically = false
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                    }
                                    removeJavascriptInterface("ChinaPostBridge")
                                    addJavascriptInterface(
                                        TrackingProgressBridge(mainHandler) { msg, completed ->
                                            statusText = msg
                                            if (completed) {
                                                isPageLoading = false
                                                loadProgress = 100
                                            }
                                        },
                                        "ChinaPostBridge"
                                    )
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            loadProgress = newProgress.coerceIn(10, 100)
                                            if (newProgress >= 10 && view != null) {
                                                runCatching { view.evaluateJavascript(DISABLE_WEBGL_DIALOG_JS, null) }
                                            }
                                            // Idempotent early injection (JS guards against duplicate runs on same window)
                                            if (newProgress >= 60) {
                                                injectFillScript(view, forceRestart = false)
                                            }
                                            if (newProgress >= 85) {
                                                isPageLoading = false
                                            }
                                        }
                                    }
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val uri: Uri = request?.url ?: return true
                                            val scheme = uri.scheme?.lowercase()
                                            if (scheme == "about") return false
                                            val allowed = (scheme == "https" || scheme == "http") &&
                                                isAllowedChinaPostHost(uri.host)
                                            return !allowed
                                        }

                                        override fun onPageStarted(
                                            view: WebView?,
                                            url: String?,
                                            favicon: Bitmap?
                                        ) {
                                            super.onPageStarted(view, url, favicon)
                                            if (url != null && url != "about:blank") {
                                                runCatching { view?.evaluateJavascript(DISABLE_WEBGL_DIALOG_JS, null) }
                                            }
                                        }

                                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                                            super.onPageCommitVisible(view, url)
                                            if (url != "about:blank") {
                                                runCatching { view?.evaluateJavascript(DISABLE_WEBGL_DIALOG_JS, null) }
                                                injectFillScript(view, forceRestart = false)
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            if (url == "about:blank") return
                                            isPageLoading = false
                                            loadProgress = 100
                                            injectFillScript(view, forceRestart = false)
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                isWebViewAlive.set(false)
                                                if (reusableWebViewHolder?.get(0) === view) {
                                                    reusableWebViewHolder?.set(0, null)
                                                }
                                                destroyCrashedTrackingWebView(view, mainHandler)
                                                mainHandler.post {
                                                    webViewRef = null
                                                    isPageLoading = false
                                                    rendererCrashed = true
                                                }
                                            }
                                            return true
                                        }
                                    }
                                    isWebViewAlive.set(true)
                                    loadUrl(targetUrl)
                                    webViewRef = this
                                }
                            },
                            onRelease = { view ->
                                isWebViewAlive.set(false)
                                if (webViewRef === view) {
                                    webViewRef = null
                                }
                                if (reusableWebViewHolder?.get(0) === view) {
                                    parkTrackingWebView(view)
                                } else {
                                    destroyCrashedTrackingWebView(view, mainHandler)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}
