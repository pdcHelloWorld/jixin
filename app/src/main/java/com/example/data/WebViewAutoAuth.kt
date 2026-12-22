package com.example.data

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

private const val ALLOWED_HOST = "yzwadmin.youjixin.asia"

/**
 * Surgically clears stale auth cookies and WebStorage (localStorage / IndexedDB) ONLY for the
 * Youxin admin portal origin without disturbing third-party cookies (such as China Post 11185).
 */
fun clearPortalWebViewAuthState() {
    runCatching {
        val cookieManager = CookieManager.getInstance()
        val origins = listOf(OrderApiClient.BASE_ORIGIN, "https://$ALLOWED_HOST")
        for (origin in origins) {
            val rawCookies = cookieManager.getCookie(origin).orEmpty()
            if (rawCookies.isNotBlank()) {
                rawCookies.split(';')
                    .mapNotNull { part -> part.substringBefore('=').trim().takeIf(String::isNotBlank) }
                    .distinct()
                    .forEach { cookieName ->
                        cookieManager.setCookie(
                            origin,
                            "$cookieName=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
                        )
                    }
            }
        }
        cookieManager.flush()
    }
    runCatching {
        val webStorage = WebStorage.getInstance()
        webStorage.deleteOrigin(OrderApiClient.BASE_ORIGIN)
        webStorage.deleteOrigin("https://$ALLOWED_HOST")
    }
}

private class AuthJsBridge(
    private val mainHandler: Handler,
    private val rejectedTokens: Set<String>,
    private val onTokenCaptured: (token: String, cookies: String, apiPrefix: String?) -> Unit
) {
    private val delivered = AtomicBoolean(false)

    @JavascriptInterface
    fun onAuthCaptured(rawToken: String?, detectedApiPrefix: String?) {
        val cleanToken = rawToken.orEmpty()
            .replace(Regex("""^Bearer\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleanToken.length < 6) return
        if (cleanToken in rejectedTokens) return
        if (!delivered.compareAndSet(false, true)) return
        val cookies = runCatching {
            CookieManager.getInstance().getCookie(OrderApiClient.BASE_ORIGIN).orEmpty()
        }.getOrDefault("")
        val normalizedPrefix = detectedApiPrefix?.trim()?.takeIf { it.startsWith("/") }
        mainHandler.post {
            onTokenCaptured(cleanToken, cookies, normalizedPrefix)
        }
    }
}

private fun safelyDestroyWebView(webView: WebView?, mainHandler: Handler? = null) {
    if (webView == null) return
    runCatching {
        webView.evaluateJavascript(
            "if(window.__youxinAutoAuthTimer){clearInterval(window.__youxinAutoAuthTimer);window.__youxinAutoAuthTimer=null;}",
            null
        )
        webView.stopLoading()
        webView.removeJavascriptInterface("YouxinAuthBridge")
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = null
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.removeAllViews()
    }
    val handler = mainHandler ?: Handler(Looper.getMainLooper())
    handler.postDelayed({
        runCatching { webView.destroy() }
    }, 350L)
}

/**
 * Synchronously purges stale auth keys from localStorage, sessionStorage, and document.cookie
 * inside the loaded page. Returns "1" if stale auth data existed or the SPA already redirected
 * away from /login (meaning we must reload /admin123/login cleanly so Vue boots with empty state).
 */
private fun buildPurgePortalStorageJs(): String = """
    (function() {
      var needsReload = false;
      function wipeStorage(storage) {
        if (!storage) return;
        try {
          var keysToRemove = [];
          for (var i = 0; i < storage.length; i++) {
            var k = storage.key(i);
            if (!k) continue;
            if (/token|auth|admin|user|session|login/i.test(k)) {
              var val = storage.getItem(k);
              if (/token|auth/i.test(k) && val && String(val).trim().length > 0) {
                needsReload = true;
              }
              keysToRemove.push(k);
            }
          }
          for (var j = 0; j < keysToRemove.length; j++) {
            storage.removeItem(keysToRemove[j]);
          }
        } catch (e) {}
      }
      wipeStorage(window.localStorage);
      wipeStorage(window.sessionStorage);
      try {
        var rawCookies = document.cookie ? document.cookie.split(';') : [];
        for (var c = 0; c < rawCookies.length; c++) {
          var eq = rawCookies[c].indexOf('=');
          var name = (eq > -1 ? rawCookies[c].slice(0, eq) : rawCookies[c]).trim();
          if (name) {
            document.cookie = name + '=; Max-Age=0; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
          }
        }
      } catch (e) {}
      try {
        var path = String(window.location.pathname || '').toLowerCase();
        var hasPasswordInput = !!document.querySelector('input[type="password"]');
        if (path.indexOf('login') === -1 && !hasPasswordInput) {
          needsReload = true;
        }
      } catch (e) {}
      return needsReload ? '1' : '0';
    })();
""".trimIndent()

private fun buildAutoLoginInjectionJs(
    account: String,
    password: String,
    autoSubmit: Boolean,
    rejectedTokens: Set<String>
): String {
    val quotedAccount = JSONObject.quote(account)
    val quotedPassword = JSONObject.quote(password)
    val rejectedJson = JSONArray().apply {
        rejectedTokens.forEach { put(it) }
    }.toString()
    return """
        (function() {
          if (window.__youxinAutoAuthInstalled) return;
          window.__youxinAutoAuthInstalled = true;
          var targetAccount = $quotedAccount;
          var targetPassword = $quotedPassword;
          var shouldAutoSubmit = ${if (autoSubmit) "true" else "false"};
          var rejectedList = $rejectedJson;
          var rejectedMap = Object.create(null);
          for (var r = 0; r < rejectedList.length; r++) {
            rejectedMap[String(rejectedList[r] || '').trim()] = true;
          }
          var detectedPrefix = '';
          var submitted = false;

          function cleanToken(val) {
            var s = String(val || '').trim();
            if (!s) return '';
            try {
              var parsed = JSON.parse(s);
              if (parsed && typeof parsed === 'object') {
                if (typeof parsed.value === 'string') s = parsed.value;
                else if (typeof parsed.token === 'string') s = parsed.token;
              }
            } catch (e) {}
            return String(s || '').replace(/^Bearer\s+/i, '').trim();
          }

          function isRejected(token) {
            return !token || token.length < 6 || !!rejectedMap[token];
          }

          function reportToken(token) {
            var cleaned = cleanToken(token);
            if (isRejected(cleaned)) return;
            if (window.YouxinAuthBridge) {
              window.YouxinAuthBridge.onAuthCaptured(cleaned, detectedPrefix);
            }
          }

          function extractTokenFromJsonResponse(text) {
            try {
              var root = JSON.parse(String(text || ''));
              if (!root || typeof root !== 'object') return '';
              var code = Number(root.code);
              if (code !== 1 && code !== 200) return '';
              var data = root.data;
              if (typeof data === 'string') return cleanToken(data);
              if (data && typeof data === 'object') {
                return cleanToken(data.token || data.access_token || data.admin_token || '');
              }
              return cleanToken(root.token || root.access_token || '');
            } catch (e) {
              return '';
            }
          }

          function inspectStorage(storage) {
            if (!storage) return '';
            var keys = ['token', 'Token', 'admin_token', 'adminToken', 'Authorization', 'authorization'];
            for (var i = 0; i < keys.length; i++) {
              try {
                var v = storage.getItem(keys[i]);
                var c = cleanToken(v);
                if (!isRejected(c)) return c;
              } catch (e) {}
            }
            try {
              for (var j = 0; j < storage.length; j++) {
                var k = storage.key(j);
                if (k && /token/i.test(k)) {
                  var c2 = cleanToken(storage.getItem(k));
                  if (!isRejected(c2)) return c2;
                }
              }
            } catch (e) {}
            return '';
          }

          function inspectUrlForPrefix(url) {
            try {
              var u = new URL(String(url || ''), window.location.href);
              var idx = u.pathname.indexOf('/order/lists');
              if (idx > 0) detectedPrefix = u.pathname.slice(0, idx);
            } catch (e) {}
          }

          var origSetItem = Storage.prototype.setItem;
          Storage.prototype.setItem = function(k, v) {
            origSetItem.apply(this, arguments);
            if (/token/i.test(String(k || ''))) {
              reportToken(v);
            }
          };

          if (window.XMLHttpRequest) {
            var origOpen = XMLHttpRequest.prototype.open;
            XMLHttpRequest.prototype.open = function(m, url) {
              this.__youxinUrl = String(url || '');
              inspectUrlForPrefix(url);
              return origOpen.apply(this, arguments);
            };
            var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;
            XMLHttpRequest.prototype.setRequestHeader = function(k, v) {
              if ((!shouldAutoSubmit || submitted) && /^(token|authorization)$/i.test(String(k || ''))) {
                reportToken(v);
              }
              return origSetHeader.apply(this, arguments);
            };
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.send = function() {
              var xhr = this;
              try {
                if (/login/i.test(String(xhr.__youxinUrl || ''))) {
                  xhr.addEventListener('load', function() {
                    try {
                      if (xhr.status >= 200 && xhr.status < 300) {
                        var tok = extractTokenFromJsonResponse(xhr.responseText);
                        if (tok) reportToken(tok);
                      }
                    } catch (e) {}
                  });
                }
              } catch (e) {}
              return origSend.apply(this, arguments);
            };
          }

          if (window.fetch) {
            var origFetch = window.fetch;
            window.fetch = function(input, init) {
              var url = '';
              try {
                url = typeof input === 'string' ? input : (input && input.url) || '';
                inspectUrlForPrefix(url);
                if ((!shouldAutoSubmit || submitted) && init && init.headers) {
                  var h = new Headers(init.headers);
                  var t = h.get('token') || h.get('authorization');
                  if (t) reportToken(t);
                }
              } catch (e) {}
              var promise = origFetch.apply(this, arguments);
              try {
                if (/login/i.test(String(url || '')) && promise && typeof promise.then === 'function') {
                  promise.then(function(resp) {
                    try {
                      if (resp && resp.ok && typeof resp.clone === 'function') {
                        resp.clone().text().then(function(txt) {
                          var tok = extractTokenFromJsonResponse(txt);
                          if (tok) reportToken(tok);
                        }).catch(function() {});
                      }
                    } catch (e) {}
                  }).catch(function() {});
                }
              } catch (e) {}
              return promise;
            };
          }

          function setNativeValue(el, value) {
            var proto = Object.getPrototypeOf(el);
            var descriptor = Object.getOwnPropertyDescriptor(proto, 'value') ||
              Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
            if (descriptor && descriptor.set) {
              descriptor.set.call(el, value);
            } else {
              el.value = value;
            }
            el.dispatchEvent(new Event('input', { bubbles: true }));
            el.dispatchEvent(new Event('change', { bubbles: true }));
          }

          function tryFillAndLogin() {
            // Only accept a storage token after form submission (silent mode) or in interactive mode
            // where storage was already purged clean before the user logged in.
            if (!shouldAutoSubmit || submitted) {
              var existing = inspectStorage(window.localStorage) || inspectStorage(window.sessionStorage);
              if (existing) {
                reportToken(existing);
                return;
              }
            }
            if (submitted) return;
            var pwdInput = document.querySelector('input[type="password"]');
            if (!pwdInput) return;
            var inputs = Array.from(document.querySelectorAll('input'))
              .filter(function(el) {
                var t = (el.type || 'text').toLowerCase();
                return (t === 'text' || t === 'tel' || t === 'email' || t === '') &&
                  !el.disabled && el.type !== 'hidden';
              });
            var userInput = inputs[0];
            if (userInput && userInput.value !== targetAccount) {
              setNativeValue(userInput, targetAccount);
            }
            if (pwdInput.value !== targetPassword) {
              setNativeValue(pwdInput, targetPassword);
            }
            if (shouldAutoSubmit && userInput && pwdInput && userInput.value && pwdInput.value) {
              var loginBtn = Array.from(document.querySelectorAll('button')).find(function(b) {
                return /登录|登 录|login/i.test((b.textContent || '').trim());
              }) || document.querySelector('button[type="submit"]');
              if (loginBtn && !loginBtn.disabled) {
                submitted = true;
                window.setTimeout(function() { loginBtn.click(); }, 250);
              }
            }
          }

          tryFillAndLogin();
          var pollCount = 0;
          window.__youxinAutoAuthTimer = window.setInterval(function() {
            pollCount += 1;
            tryFillAndLogin();
            if (pollCount > 45 && window.__youxinAutoAuthTimer) {
              window.clearInterval(window.__youxinAutoAuthTimer);
              window.__youxinAutoAuthTimer = null;
            }
          }, 400);
        })();
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SilentWebViewAutoLogin(
    account: String,
    password: String,
    rejectedTokens: Set<String> = emptySet(),
    onTokenCaptured: (token: String, cookies: String, apiPrefix: String?) -> Unit,
    onRendererCrash: () -> Unit
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    Box(
        modifier = Modifier
            .size(1.dp)
            .clipToBounds()
            .alpha(0f)
    ) {
        AndroidView(
            factory = { context ->
                clearPortalWebViewAuthState()
                WebView(context).apply {
                    // Use software rendering for hidden WebView to avoid emulator GPU/SwiftShader crashes
                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                    }
                    configureSecurePortalWebView(
                        webView = this,
                        mainHandler = mainHandler,
                        account = account,
                        password = password,
                        autoSubmit = true,
                        blockImages = true,
                        rejectedTokens = rejectedTokens,
                        onTokenCaptured = onTokenCaptured,
                        onRendererCrash = {
                            safelyDestroyWebView(webViewRef, mainHandler)
                            webViewRef = null
                            onRendererCrash()
                        }
                    )
                    loadUrl(OrderApiClient.ADMIN_LOGIN_PAGE_URL)
                    webViewRef = this
                }
            },
            onRelease = { view ->
                if (webViewRef === view) webViewRef = null
                safelyDestroyWebView(view, mainHandler)
            },
            modifier = Modifier.requiredSize(360.dp, 640.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InteractiveWebLoginDialog(
    account: String,
    password: String,
    rejectedTokens: Set<String> = emptySet(),
    onTokenCaptured: (token: String, cookies: String, apiPrefix: String?) -> Unit,
    onRendererCrash: () -> Unit,
    onDismiss: () -> Unit
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPageLoading by remember { mutableStateOf(true) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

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
                        Text(
                            text = stringResource(R.string.action_web_login),
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("web_login_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close)
                            )
                        }
                    }
                )
                if (isPageLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "已自动填充账号密码，登录成功后将自动返回订单页",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AndroidView(
                    factory = { context ->
                        clearPortalWebViewAuthState()
                        WebView(context).apply {
                            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                            }
                            configureSecurePortalWebView(
                                webView = this,
                                mainHandler = mainHandler,
                                account = account,
                                password = password,
                                autoSubmit = false,
                                blockImages = false,
                                rejectedTokens = rejectedTokens,
                                onPageFinishedCallback = { isPageLoading = false },
                                onTokenCaptured = onTokenCaptured,
                                onRendererCrash = {
                                    safelyDestroyWebView(webViewRef, mainHandler)
                                    webViewRef = null
                                    onRendererCrash()
                                }
                            )
                            loadUrl(OrderApiClient.ADMIN_LOGIN_PAGE_URL)
                            webViewRef = this
                        }
                    },
                    onRelease = { view ->
                        if (webViewRef === view) webViewRef = null
                        safelyDestroyWebView(view, mainHandler)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureSecurePortalWebView(
    webView: WebView,
    mainHandler: Handler,
    account: String,
    password: String,
    autoSubmit: Boolean,
    blockImages: Boolean,
    rejectedTokens: Set<String>,
    onPageFinishedCallback: () -> Unit = {},
    onTokenCaptured: (token: String, cookies: String, apiPrefix: String?) -> Unit,
    onRendererCrash: () -> Unit
) {
    CookieManager.getInstance().setAcceptCookie(true)
    runCatching { webView.clearCache(true) }
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        cacheMode = WebSettings.LOAD_NO_CACHE
        allowFileAccess = false
        allowContentAccess = false
        if (blockImages) {
            loadsImagesAutomatically = false
            blockNetworkImage = true
        }
    }
    webView.addJavascriptInterface(
        AuthJsBridge(mainHandler, rejectedTokens, onTokenCaptured),
        "YouxinAuthBridge"
    )
    val crashReported = AtomicBoolean(false)
    val purgedStaleStorage = AtomicBoolean(false)
    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri: Uri = request?.url ?: return true
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            val allowed = (scheme == "http" || scheme == "https") && host == ALLOWED_HOST
            return !allowed
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (view == null) return
            if (purgedStaleStorage.compareAndSet(false, true)) {
                view.evaluateJavascript(buildPurgePortalStorageJs()) { rawResult ->
                    val needsCleanReload = rawResult?.contains("1") == true
                    if (needsCleanReload) {
                        val normalizedCurrent = url?.substringBefore('?')?.trimEnd('/').orEmpty()
                        val normalizedLogin = OrderApiClient.ADMIN_LOGIN_PAGE_URL.trimEnd('/')
                        if (normalizedCurrent == normalizedLogin) {
                            view.reload()
                        } else {
                            view.loadUrl(OrderApiClient.ADMIN_LOGIN_PAGE_URL)
                        }
                    } else {
                        onPageFinishedCallback()
                        val js = buildAutoLoginInjectionJs(account, password, autoSubmit, rejectedTokens)
                        view.evaluateJavascript(js, null)
                    }
                }
            } else {
                onPageFinishedCallback()
                val js = buildAutoLoginInjectionJs(account, password, autoSubmit, rejectedTokens)
                view.evaluateJavascript(js, null)
            }
        }

        override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?
        ): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safelyDestroyWebView(view)
                if (crashReported.compareAndSet(false, true)) {
                    mainHandler.post { onRendererCrash() }
                }
            }
            // Return true to prevent Android from killing the host application process.
            return true
        }
    }
}
