package com.example.data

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
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.BatchQueryOutcome
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val SILENT_CHINA_POST_URL = "https://dey.11185.cn/wx/#/waybillSearch"
private const val DEFAULT_SENDER_PHONE_TAIL = "3796"
private const val SILENT_QUERY_TIMEOUT_MS = 18_500L
private const val FAST_PATH_WATCHDOG_MS = 2_200L

private fun isAllowedSilentTrackingHost(host: String?): Boolean {
    val normalized = host.orEmpty().lowercase()
    return normalized == "11185.cn" ||
        normalized.endsWith(".11185.cn") ||
        normalized == "ems.com.cn" ||
        normalized.endsWith(".ems.com.cn")
}

private fun isMapTileHost(host: String?): Boolean {
    val h = host.orEmpty().lowercase()
    return h.endsWith(".is.autonavi.com") ||
        (h.startsWith("vdata") && h.endsWith(".amap.com")) ||
        h.endsWith(".map.gtimg.com") ||
        (h.startsWith("maponline") && h.endsWith(".bdimg.com"))
}

private const val DISABLE_WEBGL_JS = """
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

private const val CLEAR_SILENT_POST_JS = """
(function(){
  if(window.__silentPostTimer){clearInterval(window.__silentPostTimer);window.__silentPostTimer=null;}
  if(window.__silentPostMutationTimer){clearTimeout(window.__silentPostMutationTimer);window.__silentPostMutationTimer=null;}
  if(window.__silentPostObserver){try{window.__silentPostObserver.disconnect();}catch(e){}window.__silentPostObserver=null;}
  if(window.__silentPostAutoState){window.__silentPostAutoState.done=true;}
})();
"""

private fun destroySilentWebView(webView: WebView?, mainHandler: Handler) {
    if (webView == null) return
    runCatching {
        webView.evaluateJavascript(CLEAR_SILENT_POST_JS, null)
        webView.stopLoading()
        webView.removeJavascriptInterface("SilentPostBridge")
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
 * Builds the China Post automation script with optional in-SPA fast-path reset:
 * - When [fastReuseReset] is true, dismisses leftover modals, navigates hash back to
 *   #/waybillSearch, snapshots any previous DOM trace text as a stale baseline, and
 *   immediately fills + submits the new tracking number without reloading the SPA bundle.
 * - Guards against stale cross-item contamination by ignoring XHR/fetch responses arriving
 *   before search submission and ignoring DOM traces identical to the pre-submit baseline.
 */
private fun buildSilentChinaPostAutomationJs(
    trackingNumber: String,
    phoneTail: String,
    fastReuseReset: Boolean
): String {
    val quotedTracking = JSONObject.quote(trackingNumber.trim())
    val quotedTail = JSONObject.quote(phoneTail.trim())
    val fastFlag = if (fastReuseReset) "true" else "false"
    return """
        (function() {
          var trackingNo = $quotedTracking;
          var phoneTail = $quotedTail;
          var fastReuse = $fastFlag;

          // 1) Install XHR + fetch interceptors once per window
          if (!window.__silentPostNetHooked) {
            window.__silentPostNetHooked = true;
            function forwardJsonText(text) {
              if (!text || typeof text !== 'string') return;
              var st = window.__silentPostAutoState;
              if (!st || st.done || !st.searchConfirmed) return;
              var t = text.trim();
              if (t.length < 16 || (t[0] !== '{' && t[0] !== '[')) return;
              try {
                if (window.SilentPostBridge) {
                  window.SilentPostBridge.onJsonPayload(t);
                }
              } catch (e) {}
            }

            if (window.XMLHttpRequest) {
              var origSend = XMLHttpRequest.prototype.send;
              XMLHttpRequest.prototype.send = function() {
                this.addEventListener('load', function() {
                  try {
                    if (this.responseType === '' || this.responseType === 'text') {
                      forwardJsonText(this.responseText);
                    }
                  } catch (e) {}
                });
                return origSend.apply(this, arguments);
              };
            }

            if (window.fetch) {
              var origFetch = window.fetch;
              window.fetch = function() {
                return origFetch.apply(this, arguments).then(function(resp) {
                  try {
                    resp.clone().text().then(forwardJsonText).catch(function() {});
                  } catch (e) {}
                  return resp;
                });
              };
            }
          }

          if (!fastReuse && window.__silentPostAutoState && window.__silentPostAutoState.trackingNo === trackingNo && !window.__silentPostAutoState.done) {
            if (typeof window.__silentPostTick === 'function') {
              window.__silentPostTick();
            }
            return;
          }

          if (window.__silentPostTimer) window.clearInterval(window.__silentPostTimer);
          if (window.__silentPostMutationTimer) {
            window.clearTimeout(window.__silentPostMutationTimer);
            window.__silentPostMutationTimer = null;
          }
          if (window.__silentPostObserver) {
            try { window.__silentPostObserver.disconnect(); } catch (e) {}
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

          function clickOnce(el) {
            if (!el) return;
            try {
              if (typeof el.click === 'function') {
                el.click();
                return;
              }
              var rect = el.getBoundingClientRect();
              el.dispatchEvent(new MouseEvent('click', {
                bubbles: true,
                cancelable: true,
                clientX: rect.left + rect.width / 2,
                clientY: rect.top + rect.height / 2
              }));
            } catch (e) {}
          }

          var dateTimeRegex = /(\d{4}[-/.年]\d{1,2}[-/.月]\d{1,2}(?:日)?(?:\s+\d{1,2}:\d{2}(?::\d{2})?)?)/;
          var shortDateRegex = /(\d{2}-\d{2}\s+\d{2}:\d{2}(?::\d{2})?)/;
          var postalKeywordRegex = /揽收|收寄|到达|抵达|离开|发往|封发|派送|派投|投递|签收|妥投|邮件|处理中心|营业部|代收|已收件|运输/;

          function extractDomTraceList() {
            var results = [];
            var seen = {};
            function pushNode(time, desc) {
              var t = String(time || '').trim();
              var d = String(desc || '').replace(/\s+/g, ' ').trim();
              if (!d || d.length < 4 || d === t) return;
              var key = t + '|' + d;
              if (seen[key]) return;
              seen[key] = true;
              results.push({ time: t, desc: d });
            }

            var stepEls = Array.from(document.querySelectorAll('.van-step, [class*="step-item"], [class*="trace-item"], [class*="track-item"], [class*="logistics-item"], li'));
            for (var i = 0; i < stepEls.length; i++) {
              var el = stepEls[i];
              if (!isVisible(el)) continue;
              var raw = String(el.innerText || el.textContent || '').trim();
              if (!raw || raw.length < 8 || raw.length > 420) continue;
              var m = raw.match(dateTimeRegex) || raw.match(shortDateRegex);
              if (m) {
                var timeStr = m[1];
                var descStr = raw.replace(timeStr, '').replace(/\s+/g, ' ').trim();
                if (descStr.length >= 4 && (postalKeywordRegex.test(descStr) || el.className.indexOf('step') >= 0)) {
                  pushNode(timeStr, descStr);
                }
              }
            }

            if (results.length === 0) {
              var blocks = Array.from(document.querySelectorAll('div, p, section')).filter(function(el) {
                return isVisible(el) && el.children.length <= 5;
              });
              for (var j = 0; j < blocks.length; j++) {
                var b = blocks[j];
                var txt = String(b.innerText || '').trim();
                if (txt.length < 14 || txt.length > 320) continue;
                var bm = txt.match(dateTimeRegex) || txt.match(shortDateRegex);
                if (bm && postalKeywordRegex.test(txt)) {
                  var bTime = bm[1];
                  var bDesc = txt.replace(bTime, '').replace(/\s+/g, ' ').trim();
                  pushNode(bTime, bDesc);
                }
              }
            }
            return results;
          }

          function domSignature(list) {
            if (!list || !list.length) return '';
            return list.slice(0, 3).map(function(x) { return x.time + '|' + x.desc; }).join('||');
          }

          // Snapshot any existing DOM traces BEFORE fast-path navigation so stale DOM cannot leak
          var baselineSig = fastReuse ? domSignature(extractDomTraceList()) : '';

          if (fastReuse) {
            // Dismiss open modals/dialogs if any, then return Vue router hash to #/waybillSearch
            try {
              var cancelBtns = document.querySelectorAll('.van-dialog__cancel, .van-popup__close-icon, .van-number-keyboard__close');
              for (var c = 0; c < cancelBtns.length; c++) {
                if (isVisible(cancelBtns[c])) clickOnce(cancelBtns[c]);
              }
              if (!window.location.hash || window.location.hash.indexOf('waybillSearch') === -1) {
                window.location.hash = '#/waybillSearch';
              }
            } catch (e) {}
          }

          var state = {
            trackingNo: trackingNo,
            baselineSig: baselineSig,
            searchFilled: false,
            searchConfirmed: false,
            searchConfirmedAt: 0,
            clickedVerifyTrigger: false,
            tailSubmitted: false,
            tailSubmittedAt: 0,
            tailKeypadRunning: false,
            done: false,
            lastProgress: ''
          };
          window.__silentPostAutoState = state;

          function reportProgress(msg) {
            if (!msg || state.lastProgress === msg) return;
            state.lastProgress = msg;
            try {
              if (window.SilentPostBridge) window.SilentPostBridge.onProgressUpdate(msg);
            } catch (e) {}
          }

          function reportSearchSubmitted() {
            try {
              if (window.SilentPostBridge && typeof window.SilentPostBridge.onSearchSubmitted === 'function') {
                window.SilentPostBridge.onSearchSubmitted();
              }
            } catch (e) {}
          }

          function reportNoTrace(msg) {
            if (state.done || !msg) return;
            state.done = true;
            stopWatching();
            try {
              if (window.SilentPostBridge && typeof window.SilentPostBridge.onNoTraceNotice === 'function') {
                window.SilentPostBridge.onNoTraceNotice(msg);
              } else if (window.SilentPostBridge) {
                window.SilentPostBridge.onFatalNotice(msg);
              }
            } catch (e) {}
          }

          function reportFatal(msg) {
            if (state.done || !msg) return;
            state.done = true;
            stopWatching();
            try {
              if (window.SilentPostBridge) window.SilentPostBridge.onFatalNotice(msg);
            } catch (e) {}
          }

          function stopWatching() {
            if (window.__silentPostTimer) {
              window.clearInterval(window.__silentPostTimer);
              window.__silentPostTimer = null;
            }
            if (window.__silentPostMutationTimer) {
              window.clearTimeout(window.__silentPostMutationTimer);
              window.__silentPostMutationTimer = null;
            }
            if (window.__silentPostObserver) {
              try { window.__silentPostObserver.disconnect(); } catch (e) {}
              window.__silentPostObserver = null;
            }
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
            var selectors = [
              'input[placeholder*="邮件号"]',
              'input[placeholder*="运单"]',
              'input[placeholder*="单号"]',
              'input[placeholder*="快递"]',
              '.van-search input',
              'input[type="search"]'
            ];
            for (var i = 0; i < selectors.length; i++) {
              var el = document.querySelector(selectors[i]);
              if (el && isVisible(el) && !el.disabled && !el.readOnly && !el.closest('.van-dialog, .van-popup, [role="dialog"]')) {
                return el;
              }
            }
            return null;
          }

          var confirmTextRegex = /^(确认|查询|立即查询|查件|搜索)$/;

          function findSearchConfirmButton() {
            var vantAction = document.querySelector('.van-search__action');
            if (vantAction && isVisible(vantAction) && confirmTextRegex.test(cleanText(vantAction))) {
              return vantAction.querySelector('div, span, button') || vantAction;
            }
            var candidates = Array.from(document.querySelectorAll('button, [role="button"], a, div, span')).filter(function(el) {
              if (!isVisible(el) || el.disabled) return false;
              if (el.closest('.van-dialog, .van-popup, [role="dialog"]')) return false;
              var txt = cleanText(el);
              return confirmTextRegex.test(txt) && el.children.length <= 1;
            });
            candidates.sort(function(a, b) {
              return (cleanText(a) === '确认' ? 0 : 1) - (cleanText(b) === '确认' ? 0 : 1);
            });
            return candidates[0] || null;
          }

          function findDialogConfirmButton(scopeRoot) {
            var root = scopeRoot || document;
            var vantConfirm = root.querySelector('.van-dialog__confirm, .van-button--primary, .van-button--info');
            if (vantConfirm && isVisible(vantConfirm) && !vantConfirm.disabled) {
              var vt = cleanText(vantConfirm);
              if (!/取消|关闭|返回/.test(vt)) return vantConfirm;
            }
            var regex = /^(确认|确定|提交|验证|立即验证|验证并查询|确认查询|确认提交|查看物流|查看详情|查询|完成|下一步)$/;
            var btns = Array.from(root.querySelectorAll('button, [role="button"], a, div, span')).filter(function(el) {
              if (!isVisible(el) || el.disabled) return false;
              var txt = cleanText(el);
              return regex.test(txt) && el.children.length <= 2;
            });
            btns.sort(function(a, b) {
              return a.children.length - b.children.length;
            });
            return btns[0] || null;
          }

          function clickDialogConfirmWithRetry(searchRoot) {
            var btn = findDialogConfirmButton(searchRoot);
            if (btn) {
              clickOnce(btn);
            } else {
              window.setTimeout(function() {
                var retryBtn = findDialogConfirmButton(searchRoot);
                if (retryBtn) clickOnce(retryBtn);
              }, 240);
            }
          }

          function handlePhoneTailVerification(mainSearchInput) {
            if (state.tailSubmitted || state.tailKeypadRunning) return false;

            var dialogs = Array.from(document.querySelectorAll('.van-dialog, .van-popup, [role="dialog"], .el-dialog, .modal, [class*="dialog"], [class*="popup"], [class*="modal"]'))
              .filter(function(d) {
                if (!isVisible(d)) return false;
                var text = cleanText(d);
                return /尾号|手机|后4位|后四位|4位|核验|身份/.test(text);
              });

            var container = dialogs[0] || null;
            var fullPageText = cleanText(document.body);
            var isTailContext = Boolean(container) || /手机尾号|手机号后4位|手机号后四位|寄件人或收件人/.test(fullPageText);
            if (!isTailContext) return false;

            var searchRoot = container || document;
            var allInputs = Array.from(searchRoot.querySelectorAll('input')).filter(function(el) {
              if (el === mainSearchInput) return false;
              if (!isVisible(el) || el.disabled || el.readOnly) return false;
              var t = (el.type || 'text').toLowerCase();
              if (t === 'hidden' || t === 'checkbox' || t === 'radio' || t === 'button' || t === 'submit') return false;
              var ph = String(el.placeholder || '');
              if (/邮件号|运单|快递/.test(ph)) return false;
              return true;
            });

            var singleCharInputs = allInputs.filter(function(el) { return Number(el.maxLength) === 1; });
            if (singleCharInputs.length >= 4) {
              reportProgress('正在自动填入寄件手机尾号 ' + phoneTail + '…');
              for (var i = 0; i < 4; i++) {
                setNativeValue(singleCharInputs[i], phoneTail[i]);
              }
              state.tailSubmitted = true;
              state.tailSubmittedAt = Date.now();
              window.setTimeout(function() {
                clickDialogConfirmWithRetry(searchRoot);
                reportProgress('正在获取中国邮政实时轨迹…');
              }, 120);
              return true;
            }

            var tailInput = allInputs.find(function(el) {
              var ph = String(el.placeholder || '') + ' ' + String(el.name || '');
              return /尾号|手机|后4位|后四位|4位|验证/.test(ph) || Number(el.maxLength) === 4 || Boolean(container);
            });
            if (tailInput) {
              reportProgress('正在自动填入寄件手机尾号 ' + phoneTail + '…');
              setNativeValue(tailInput, phoneTail);
              state.tailSubmitted = true;
              state.tailSubmittedAt = Date.now();
              window.setTimeout(function() {
                clickDialogConfirmWithRetry(searchRoot);
                reportProgress('正在获取中国邮政实时轨迹…');
              }, 120);
              return true;
            }

            var pwdBox = searchRoot.querySelector('.van-password-input, .van-password-input__security');
            var keyboard = document.querySelector('.van-number-keyboard');
            if (pwdBox && isVisible(pwdBox)) {
              if (!keyboard || !isVisible(keyboard)) {
                clickOnce(pwdBox);
                return false;
              }
              var keys = Array.from(keyboard.querySelectorAll('.van-key, button, [role="button"], div')).filter(function(k) {
                return isVisible(k) && /^[0-9]$/.test(cleanText(k));
              });
              if (keys.length >= 10) {
                state.tailKeypadRunning = true;
                reportProgress('正在自动输入寄件手机尾号 ' + phoneTail + '…');
                var digits = phoneTail.split('');
                digits.forEach(function(d, idx) {
                  window.setTimeout(function() {
                    var keyEl = keys.find(function(k) { return cleanText(k) === d; });
                    if (keyEl) {
                      try {
                        keyEl.dispatchEvent(new Event('touchstart', { bubbles: true }));
                        keyEl.dispatchEvent(new Event('touchend', { bubbles: true }));
                      } catch (e) {}
                      clickOnce(keyEl);
                    }
                    if (idx === digits.length - 1) {
                      state.tailSubmitted = true;
                      state.tailSubmittedAt = Date.now();
                      state.tailKeypadRunning = false;
                      window.setTimeout(function() {
                        clickDialogConfirmWithRetry(searchRoot);
                        reportProgress('正在获取中国邮政实时轨迹…');
                      }, 140);
                    }
                  }, idx * 70);
                });
                return true;
              }
            }

            if (!state.clickedVerifyTrigger) {
              var triggerBtn = Array.from(searchRoot.querySelectorAll('button, [role="button"], a, div, span')).find(function(el) {
                if (!isVisible(el) || el.disabled || el.children.length > 1) return false;
                var txt = cleanText(el);
                return /^(输入手机尾号|验证手机尾号|手机尾号验证|立即验证|去验证|验证手机号)$/.test(txt);
              });
              if (triggerBtn) {
                state.clickedVerifyTrigger = true;
                clickOnce(triggerBtn);
                return true;
              }
            }

            return false;
          }

          function scrapeDomTraces() {
            if (state.done || !state.searchConfirmed) return false;
            if (Date.now() - state.searchConfirmedAt < 350) return false;

            var results = extractDomTraceList();
            if (results.length > 0) {
              var sig = domSignature(results);
              // Reject stale DOM trace leftover from a previous fast-reused query
              if (state.baselineSig && sig === state.baselineSig) {
                return false;
              }
              try {
                if (window.SilentPostBridge) {
                  window.SilentPostBridge.onDomTraces(JSON.stringify(results));
                }
              } catch (e) {}
              return true;
            }
            return false;
          }

          function checkDomWarnings() {
            if (state.done || !state.searchConfirmed) return;
            var elapsedSinceSubmit = Date.now() - Math.max(state.searchConfirmedAt, state.tailSubmittedAt);
            if (elapsedSinceSubmit < 400) return;

            var bodyText = cleanText(document.body);
            if (/向右滑动|滑动验证|拼图验证|图形验证码|安全验证|点击完成验证/.test(bodyText)) {
              reportFatal('中国邮政触发安全图形验证，请点击「跳转查询界面」手动验证');
              return;
            }
            if (state.tailSubmitted && elapsedSinceSubmit > 600 && /尾号错误|尾号不正确|手机号不一致|验证失败|尾号有误/.test(bodyText)) {
              reportFatal('手机尾号 ' + phoneTail + ' 校验未通过，可在右上角设置中修改尾号或点击「跳转查询界面」手动查询');
              return;
            }
            if (elapsedSinceSubmit > 1500 && /暂无物流信息|暂未查到|无物流轨迹|没有查询到相关|暂无轨迹|暂无相关物流|未查询到物流|暂无运单信息|无物流记录/.test(bodyText)) {
              reportNoTrace('暂未查询到该单号的物流轨迹（可能刚发货尚未上网）');
            }
          }

          function tick() {
            if (state.done) return;

            var searchInput = findSearchInput();

            // Stage 1: Fill waybill number and click "确认"
            if (!state.searchConfirmed && searchInput) {
              if (!state.searchFilled || String(searchInput.value || '').trim() !== trackingNo) {
                setNativeValue(searchInput, trackingNo);
                state.searchFilled = true;
                reportProgress('已提交单号，正在连接中国邮政…');
              }
              var confirmBtn = findSearchConfirmButton();
              if (confirmBtn) {
                state.searchConfirmed = true;
                state.searchConfirmedAt = Date.now();
                reportSearchSubmitted();
                window.setTimeout(function() {
                  clickOnce(confirmBtn);
                  try { searchInput.blur(); } catch (e) {}
                  reportProgress('正在核验并获取实时进度…');
                }, 50);
                return;
              }
            }

            // Stage 2: Automatically handle phone tail 3796 verification modal
            if (state.searchConfirmed && !state.tailSubmitted) {
              if (handlePhoneTailVerification(searchInput)) {
                return;
              }
            }

            // Stage 3: DOM timeline fallback & warning detection
            if (state.searchConfirmed) {
              if (!scrapeDomTraces()) {
                checkDomWarnings();
              }
            }
          }

          window.__silentPostTick = tick;
          tick();

          var count = 0;
          window.__silentPostTimer = window.setInterval(function() {
            count += 1;
            tick();
            if (state.done || count > 180) {
              stopWatching();
            }
          }, 100);

          var observeTarget = document.body || document.documentElement;
          if (typeof MutationObserver === 'function' && observeTarget) {
            window.__silentPostObserver = new MutationObserver(function() {
              if (state.done || window.__silentPostMutationTimer) return;
              window.__silentPostMutationTimer = window.setTimeout(function() {
                window.__silentPostMutationTimer = null;
                tick();
              }, 80);
            });
            window.__silentPostObserver.observe(observeTarget, {
              childList: true,
              subtree: true,
              characterData: true
            });
          }
        })();
    """.trimIndent()
}

private data class ActiveBridgeRequest(
    val nonce: Int,
    val trackingNumber: String,
    val phoneTail: String,
    val settled: AtomicBoolean = AtomicBoolean(false),
    val searchSubmitted: AtomicBoolean = AtomicBoolean(false)
)

private class UnifiedBridgeSession(
    val mainHandler: Handler,
    val onProgress: (Int, String) -> Unit,
    val onOutcome: (Int, BatchQueryOutcome) -> Unit
) {
    val activeRequest = AtomicReference<ActiveBridgeRequest?>(null)

    @Volatile
    var spaReady: Boolean = false

    @Volatile
    var lastOutcomeWasClean: Boolean = false

    fun clearActiveRequest(): ActiveBridgeRequest? {
        val prev = activeRequest.getAndSet(null)
        prev?.settled?.set(true)
        return prev
    }

    fun startRequest(nonce: Int, trackingNumber: String, phoneTail: String): ActiveBridgeRequest {
        val next = ActiveBridgeRequest(
            nonce = nonce,
            trackingNumber = trackingNumber,
            phoneTail = phoneTail
        )
        activeRequest.getAndSet(next)?.settled?.set(true)
        return next
    }

    @JavascriptInterface
    fun onSearchSubmitted() {
        val req = activeRequest.get() ?: return
        if (!req.settled.get()) {
            req.searchSubmitted.set(true)
        }
    }

    @JavascriptInterface
    fun onProgressUpdate(message: String?) {
        val req = activeRequest.get() ?: return
        if (req.settled.get()) return
        val text = message.orEmpty().trim()
        if (req.nonce <= 0 || text.isBlank()) return
        mainHandler.post {
            if (!req.settled.get() && activeRequest.get() === req) {
                onProgress(req.nonce, text)
            }
        }
    }

    @JavascriptInterface
    fun onJsonPayload(rawJson: String?) {
        val req = activeRequest.get() ?: return
        if (req.settled.get()) return
        val payload = rawJson.orEmpty()
        if (req.nonce <= 0 || req.trackingNumber.isBlank() || payload.length < 16) return

        val parsed = ChinaPostTraceParser.parseFromInterceptedJson(req.trackingNumber, payload)
        if (parsed != null && parsed.traces.isNotEmpty()) {
            if (req.settled.compareAndSet(false, true)) {
                lastOutcomeWasClean = true
                mainHandler.post { onOutcome(req.nonce, BatchQueryOutcome.HasTrace(parsed)) }
            }
            return
        }

        val notice = ChinaPostTraceParser.extractNoticeFromJson(payload, req.phoneTail)
        if (notice != null && notice.message.isNotBlank()) {
            if (req.settled.compareAndSet(false, true)) {
                val outcome = when (notice.kind) {
                    ChinaPostTraceParser.JsonNoticeKind.NO_TRACE -> {
                        lastOutcomeWasClean = true
                        BatchQueryOutcome.NoTrace(notice.message)
                    }
                    ChinaPostTraceParser.JsonNoticeKind.ABNORMAL -> {
                        lastOutcomeWasClean = false
                        BatchQueryOutcome.Abnormal(notice.message)
                    }
                }
                mainHandler.post { onOutcome(req.nonce, outcome) }
            }
        }
    }

    @JavascriptInterface
    fun onDomTraces(domJson: String?) {
        val req = activeRequest.get() ?: return
        if (req.settled.get()) return
        val payload = domJson.orEmpty()
        if (req.nonce <= 0 || req.trackingNumber.isBlank() || payload.length < 8) return
        val parsed = ChinaPostTraceParser.parseFromDomPayload(req.trackingNumber, payload)
        if (parsed != null && parsed.traces.isNotEmpty()) {
            if (req.settled.compareAndSet(false, true)) {
                lastOutcomeWasClean = true
                mainHandler.post { onOutcome(req.nonce, BatchQueryOutcome.HasTrace(parsed)) }
            }
        }
    }

    @JavascriptInterface
    fun onNoTraceNotice(message: String?) {
        val req = activeRequest.get() ?: return
        if (req.settled.get() || req.nonce <= 0) return
        val text = message.orEmpty().trim()
            .ifBlank { "暂未查询到该单号的物流轨迹（可能刚发货尚未上网）" }
        if (req.settled.compareAndSet(false, true)) {
            lastOutcomeWasClean = true
            mainHandler.post { onOutcome(req.nonce, BatchQueryOutcome.NoTrace(text)) }
        }
    }

    @JavascriptInterface
    fun onFatalNotice(message: String?) {
        val req = activeRequest.get() ?: return
        if (req.settled.get() || req.nonce <= 0) return
        val text = message.orEmpty().trim().ifBlank { "自动查询失败，请重试" }
        if (req.settled.compareAndSet(false, true)) {
            lastOutcomeWasClean = false
            mainHandler.post { onOutcome(req.nonce, BatchQueryOutcome.Abnormal(text)) }
        }
    }
}

/**
 * Unified, single-instance warm silent China Post tracking engine mounted once at app root.
 * Serves both single-order lookups (LogisticsBottomSheet) and sequential batch queries:
 * - Reuses ONE persistent warm WebView across all queries (zero destroy churn / renderer crashes).
 * - Attempts in-SPA fast-path hash reuse between consecutive clean queries (skipping full page reload),
 *   with an automatic 2.2s watchdog fallback to clean about:blank + full reload if the SPA is stuck.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun UnifiedSilentChinaPostEngine(
    activeTrackingNumber: String?,
    phoneTail: String,
    requestNonce: Int,
    forceFullReload: Boolean,
    onProgress: (requestNonce: Int, statusText: String) -> Unit,
    onOutcome: (requestNonce: Int, outcome: BatchQueryOutcome) -> Unit
) {
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnOutcome by rememberUpdatedState(onOutcome)
    val normalizedPhoneTail = remember(phoneTail) {
        phoneTail.filter { it.isDigit() }.takeLast(4).ifBlank { DEFAULT_SENDER_PHONE_TAIL }
    }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var rendererEpoch by remember { mutableIntStateOf(0) }

    key(rendererEpoch) {
        val bridgeSession = remember {
            UnifiedBridgeSession(
                mainHandler = mainHandler,
                onProgress = { nonce, statusText -> latestOnProgress(nonce, statusText) },
                onOutcome = { nonce, outcome -> latestOnOutcome(nonce, outcome) }
            )
        }
        var webViewRef by remember { mutableStateOf<WebView?>(null) }

        LaunchedEffect(activeTrackingNumber, normalizedPhoneTail, requestNonce, forceFullReload, webViewRef) {
            val view = webViewRef ?: return@LaunchedEffect
            val targetTracking = activeTrackingNumber?.trim().orEmpty()

            // Stop any previous in-flight JS timers cleanly
            bridgeSession.clearActiveRequest()
            runCatching {
                view.evaluateJavascript(CLEAR_SILENT_POST_JS, null)
                view.stopLoading()
            }

            if (targetTracking.isBlank() || requestNonce <= 0) {
                // Keep SPA warm when idle after clean queries; reset only if previous query errored
                if (!bridgeSession.lastOutcomeWasClean && bridgeSession.spaReady) {
                    bridgeSession.spaReady = false
                    runCatching { view.loadUrl("about:blank") }
                }
                return@LaunchedEffect
            }

            val currentUrl = runCatching { view.url.orEmpty() }.getOrDefault("")
            val canTryFastSpaReuse = !forceFullReload &&
                bridgeSession.spaReady &&
                bridgeSession.lastOutcomeWasClean &&
                currentUrl.contains("11185.cn", ignoreCase = true)

            val req = bridgeSession.startRequest(
                nonce = requestNonce,
                trackingNumber = targetTracking,
                phoneTail = normalizedPhoneTail
            )

            suspend fun startFullReloadPath() {
                bridgeSession.spaReady = false
                runCatching { view.loadUrl("about:blank") }
                delay(180L)
                if (bridgeSession.activeRequest.get() !== req || req.settled.get()) return
                latestOnProgress(requestNonce, "正在打开中国邮政查询页…")
                runCatching { view.loadUrl(SILENT_CHINA_POST_URL) }
            }

            if (canTryFastSpaReuse) {
                latestOnProgress(requestNonce, "正在复用热启引擎查询…")
                runCatching {
                    view.evaluateJavascript(
                        buildSilentChinaPostAutomationJs(
                            trackingNumber = targetTracking,
                            phoneTail = normalizedPhoneTail,
                            fastReuseReset = true
                        ),
                        null
                    )
                }

                // Fast-path watchdog: if search wasn't submitted within 2.2s, safely fall back to full reload
                delay(FAST_PATH_WATCHDOG_MS)
                if (bridgeSession.activeRequest.get() === req &&
                    !req.settled.get() &&
                    !req.searchSubmitted.get()
                ) {
                    runCatching {
                        view.evaluateJavascript(CLEAR_SILENT_POST_JS, null)
                        view.stopLoading()
                    }
                    startFullReloadPath()
                }
            } else {
                startFullReloadPath()
            }

            // Remaining overall timeout safety net
            val remainingTimeout = if (canTryFastSpaReuse) {
                (SILENT_QUERY_TIMEOUT_MS - FAST_PATH_WATCHDOG_MS).coerceAtLeast(8_000L)
            } else {
                SILENT_QUERY_TIMEOUT_MS
            }
            delay(remainingTimeout)
            if (bridgeSession.activeRequest.get() === req && req.settled.compareAndSet(false, true)) {
                bridgeSession.lastOutcomeWasClean = false
                runCatching {
                    view.evaluateJavascript(CLEAR_SILENT_POST_JS, null)
                    view.stopLoading()
                }
                latestOnOutcome(
                    requestNonce,
                    BatchQueryOutcome.Abnormal("自动查询超时，请重试或点击「跳转查询界面」查看")
                )
            }
        }

        Box(
            modifier = Modifier
                .size(1.dp)
                .clipToBounds()
                .alpha(0f)
        ) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            cacheMode = WebSettings.LOAD_DEFAULT
                            allowFileAccess = false
                            allowContentAccess = false
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = false
                            loadsImagesAutomatically = false
                            blockNetworkImage = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                        }
                        addJavascriptInterface(bridgeSession, "SilentPostBridge")

                        val injectIfActive = { view: WebView?, url: String? ->
                            val currentUrl = url ?: view?.url.orEmpty()
                            if (currentUrl.contains("11185.cn", ignoreCase = true)) {
                                bridgeSession.spaReady = true
                            }
                            val req = bridgeSession.activeRequest.get()
                            if (view != null &&
                                req != null &&
                                !req.settled.get() &&
                                req.trackingNumber.isNotBlank() &&
                                currentUrl.isNotBlank() &&
                                !currentUrl.startsWith("about:blank")
                            ) {
                                runCatching {
                                    view.evaluateJavascript(
                                        buildSilentChinaPostAutomationJs(
                                            trackingNumber = req.trackingNumber,
                                            phoneTail = req.phoneTail,
                                            fastReuseReset = false
                                        ),
                                        null
                                    )
                                }
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                if (newProgress >= 10 && view != null) {
                                    runCatching { view.evaluateJavascript(DISABLE_WEBGL_JS, null) }
                                }
                                if (newProgress >= 45) {
                                    injectIfActive(view, view?.url)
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
                                val allowed = (scheme == "https" || scheme == "http") &&
                                    isAllowedSilentTrackingHost(uri.host)
                                return !allowed
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                if (isMapTileHost(request?.url?.host)) {
                                    return WebResourceResponse(
                                        "text/plain",
                                        "utf-8",
                                        204,
                                        "No Content",
                                        emptyMap(),
                                        ByteArrayInputStream(ByteArray(0))
                                    )
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun onPageStarted(
                                view: WebView?,
                                url: String?,
                                favicon: Bitmap?
                            ) {
                                super.onPageStarted(view, url, favicon)
                                if (url != null && !url.startsWith("about:blank")) {
                                    runCatching { view?.evaluateJavascript(DISABLE_WEBGL_JS, null) }
                                }
                            }

                            override fun onPageCommitVisible(view: WebView?, url: String?) {
                                super.onPageCommitVisible(view, url)
                                if (url != null && !url.startsWith("about:blank")) {
                                    runCatching { view?.evaluateJavascript(DISABLE_WEBGL_JS, null) }
                                }
                                injectIfActive(view, url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                injectIfActive(view, url)
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    val failedReq = bridgeSession.activeRequest.getAndSet(null)
                                    bridgeSession.spaReady = false
                                    bridgeSession.lastOutcomeWasClean = false
                                    destroySilentWebView(view, mainHandler)
                                    webViewRef = null
                                    if (failedReq != null && failedReq.nonce > 0 && failedReq.settled.compareAndSet(false, true)) {
                                        mainHandler.post {
                                            latestOnOutcome(
                                                failedReq.nonce,
                                                BatchQueryOutcome.Abnormal("后台查询组件已重置，请点击重试")
                                            )
                                        }
                                    }
                                    mainHandler.post { rendererEpoch += 1 }
                                }
                                return true
                            }
                        }
                        loadUrl("about:blank")
                    }.also { created ->
                        webViewRef = created
                    }
                },
                onRelease = { view ->
                    bridgeSession.clearActiveRequest()
                    bridgeSession.spaReady = false
                    webViewRef = null
                    destroySilentWebView(view, mainHandler)
                },
                modifier = Modifier.requiredSize(390.dp, 780.dp)
            )
        }
    }
}
