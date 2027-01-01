package com.rghs.rampurhat

import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

object PrintBridgeHelper {

    private const val BRIDGE_NAME = "RGHSPrintBridge"

    private val ALLOWED_ORIGINS = setOf(
        "https://script.google.com",
        "https://script.googleusercontent.com",
        "https://*.googleusercontent.com"
    )

    private val PRINT_SHIM_JS = """
        (function() {
          function getBridge() {
            if (window.$BRIDGE_NAME && typeof window.$BRIDGE_NAME.postMessage === 'function') {
              return window.$BRIDGE_NAME;
            }
            try {
              if (window.parent && window.parent !== window && window.parent.$BRIDGE_NAME &&
                  typeof window.parent.$BRIDGE_NAME.postMessage === 'function') {
                return window.parent.$BRIDGE_NAME;
              }
            } catch (err) {}
            try {
              if (window.top && window.top !== window && window.top.$BRIDGE_NAME &&
                  typeof window.top.$BRIDGE_NAME.postMessage === 'function') {
                return window.top.$BRIDGE_NAME;
              }
            } catch (err) {}
            return null;
          }

          function sanitizeFilename(raw) {
            return String(raw || 'RGHS_Document')
              .replace(/[^a-zA-Z0-9_\-]/g, '_')
              .replace(/_+/g, '_')
              .replace(/^_|_$/g, '')
              .slice(0, 64) || 'RGHS_Document';
          }

          function replaceCanvasesWithImages(doc, originalRoot, clonedRoot) {
            try {
              var origCanvases = originalRoot.querySelectorAll('canvas');
              var cloneCanvases = clonedRoot.querySelectorAll('canvas');
              var len = Math.min(origCanvases.length, cloneCanvases.length);
              for (var i = 0; i < len; i++) {
                try {
                  var dataUrl = origCanvases[i].toDataURL('image/png');
                  if (dataUrl && dataUrl.length > 32) {
                    var img = doc.createElement('img');
                    img.src = dataUrl;
                    img.className = cloneCanvases[i].className || '';
                    if (cloneCanvases[i].style && cloneCanvases[i].style.cssText) {
                      img.style.cssText = cloneCanvases[i].style.cssText;
                    }
                    img.style.maxWidth = '100%';
                    if (cloneCanvases[i].parentNode) {
                      cloneCanvases[i].parentNode.replaceChild(img, cloneCanvases[i]);
                    }
                  }
                } catch (err) {}
              }
            } catch (err) {}
          }

          function removeUnsafeOrInteractiveNodes(root) {
            var removeSelectors = [
              'script', 'noscript', '.receipt-actions', '.no-print',
              '.ticker-wrap', '.navbar', '.site-footer', '.ss-tabs',
              '.rghs-lightbox', '.rghs-modal', '.rghs-app-section',
              '.btn-app-hero', '.footer-app-link', '.lp-tabs', '.lp-head-actions'
            ];
            for (var s = 0; s < removeSelectors.length; s++) {
              try {
                var nodes = root.querySelectorAll(removeSelectors[s]);
                for (var j = 0; j < nodes.length; j++) {
                  if (nodes[j].parentNode) nodes[j].parentNode.removeChild(nodes[j]);
                }
              } catch (err) {}
            }
          }

          function collectAllStyles(doc) {
            var parts = [];
            try {
              var nodes = doc.querySelectorAll('style, link[rel="stylesheet"]');
              for (var i = 0; i < nodes.length; i++) {
                parts.push(nodes[i].outerHTML);
              }
            } catch (err) {}
            return parts.join('\n');
          }

          function isElementVisible(win, el) {
            if (!el) return false;
            try {
              var cs = win.getComputedStyle(el);
              if (cs.display === 'none' || cs.visibility === 'hidden') return false;
              var rect = el.getBoundingClientRect();
              return rect.width > 0 && rect.height > 0;
            } catch (err) {
              return false;
            }
          }

          function buildPrintDocument(win) {
            var doc = win.document;
            var bodyClass = '';
            var jobTitle = 'RGHS_Document';
            var contentHtml = '';
            var extraCss = '' +
              'html, body { background: #ffffff !important; margin: 0 !important; padding: 0 !important; ' +
              '-webkit-print-color-adjust: exact !important; print-color-adjust: exact !important; }' +
              '.receipt-actions, .no-print { display: none !important; }' +
              'img { max-width: 100%; }' +
              '@page { size: A4 portrait; margin: 7mm 8mm; }';

            var sfRoot = doc.getElementById('sfPrintRoot');
            var lpOverlay = doc.getElementById('lpModalOverlay');
            var receipt = doc.getElementById('receiptSection');

            if (doc.body && doc.body.classList.contains('sf-printing') && sfRoot) {
              bodyClass = 'sf-printing';
              jobTitle = 'RGHS_Session_Fee_Receipt';
              var sfClone = sfRoot.cloneNode(true);
              replaceCanvasesWithImages(doc, sfRoot, sfClone);
              removeUnsafeOrInteractiveNodes(sfClone);
              sfClone.style.display = 'block';
              contentHtml = sfClone.outerHTML;
              extraCss += '#sfPrintRoot { display: block !important; width: 100% !important; }';
            } else if (doc.body && doc.body.classList.contains('lp-printing') && lpOverlay) {
              bodyClass = 'lp-printing';
              jobTitle = 'RGHS_School_Policy';
              var lpClone = lpOverlay.cloneNode(true);
              removeUnsafeOrInteractiveNodes(lpClone);
              lpClone.style.display = 'block';
              lpClone.style.position = 'static';
              lpClone.style.background = '#ffffff';
              lpClone.style.overflow = 'visible';
              contentHtml = lpClone.outerHTML;
            } else if (receipt && isElementVisible(win, receipt)) {
              var appIdEl = doc.getElementById('r_appId');
              var appId = appIdEl && appIdEl.textContent ? appIdEl.textContent.trim() : '';
              jobTitle = sanitizeFilename(appId ? ('RGHS_Admission_' + appId) : 'RGHS_Admission_Receipt');
              var rcptClone = receipt.cloneNode(true);
              replaceCanvasesWithImages(doc, receipt, rcptClone);
              removeUnsafeOrInteractiveNodes(rcptClone);
              rcptClone.style.display = 'block';
              contentHtml = '<div class="portal-container" style="box-shadow:none;border:none;margin:0;padding:0;max-width:100%;width:100%;background:#fff;">' +
                rcptClone.outerHTML + '</div>';
              extraCss += '#receiptSection { display: block !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; margin: 0 !important; padding: 18px 22px !important; border: 2px solid #000 !important; border-radius: 4px !important; page-break-inside: avoid !important; break-inside: avoid !important; }' +
                '.receipt-header { display: flex !important; flex-direction: row !important; flex-wrap: nowrap !important; justify-content: space-between !important; align-items: center !important; gap: 14px !important; border-bottom: 2px solid #1e293b !important; padding-bottom: 12px !important; margin-bottom: 16px !important; }' +
                '.receipt-logo { width: 112px !important; height: 112px !important; border-radius: 50% !important; object-fit: cover !important; flex-shrink: 0 !important; }' +
                '.receipt-photo { width: 96px !important; height: 116px !important; object-fit: cover !important; border: 2px solid #1e293b !important; border-radius: 4px !important; flex-shrink: 0 !important; }' +
                '.receipt-table { width: 100% !important; border-collapse: collapse !important; font-size: 13px !important; margin-bottom: 16px !important; }' +
                '.receipt-table th, .receipt-table td { border: 1px solid #cbd5e1 !important; padding: 7.5px 10px !important; text-align: left !important; }' +
                '.receipt-table th { background: #e2e8f0 !important; width: 32% !important; color: #1e293b !important; font-weight: 700 !important; }';
            } else {
              var bodyClone = doc.body ? doc.body.cloneNode(true) : doc.createElement('body');
              if (doc.body) replaceCanvasesWithImages(doc, doc.body, bodyClone);
              removeUnsafeOrInteractiveNodes(bodyClone);
              contentHtml = bodyClone.innerHTML;
            }

            var baseUri = 'https://script.google.com/';
            try {
              if (doc.baseURI && /^https?:\/\//i.test(doc.baseURI)) {
                baseUri = doc.baseURI;
              }
            } catch (err) {}

            var html = '<!doctype html><html><head>' +
              '<meta charset="utf-8">' +
              '<meta name="viewport" content="width=device-width, initial-scale=1.0">' +
              '<base href="' + baseUri.replace(/"/g, '&quot;') + '">' +
              '<title>' + jobTitle + '</title>' +
              collectAllStyles(doc) +
              '<style>' + extraCss + '</style>' +
              '</head><body class="' + bodyClass + '">' +
              contentHtml +
              '</body></html>';

            return { html: html, title: jobTitle };
          }

          function installOnWindow(win) {
            try {
              if (!win || !win.document) return;
              if (win.__rghsPrintShimInstalled) return;
              win.__rghsPrintShimInstalled = true;

              var nativePrint = win.print ? win.print.bind(win) : null;
              var customPrint = function() {
                try {
                  var bridge = getBridge();
                  if (bridge) {
                    var payload = buildPrintDocument(win);
                    bridge.postMessage(JSON.stringify({
                      type: 'print',
                      title: payload.title,
                      html: payload.html
                    }));
                    win.setTimeout(function() {
                      try { win.dispatchEvent(new win.Event('afterprint')); } catch (err) {}
                    }, 400);
                    return;
                  }
                } catch (err) {}
                if (nativePrint) {
                  try { nativePrint(); } catch (err) {}
                }
              };

              win.print = customPrint;
            } catch (err) {}
          }

          function hookSameOriginChildFrames(win) {
            try {
              var frames = win.document ? win.document.querySelectorAll('iframe') : [];
              for (var i = 0; i < frames.length; i++) {
                try {
                  var cw = frames[i].contentWindow;
                  if (cw && cw.document) {
                    installOnWindow(cw);
                    hookSameOriginChildFrames(cw);
                  }
                } catch (crossOriginErr) {}
              }
            } catch (err) {}
          }

          installOnWindow(window);
          hookSameOriginChildFrames(window);

          // Re-check periodically for GAS dynamically written #userHtmlFrame (document.open/write)
          var checks = 0;
          var timer = window.setInterval(function() {
            installOnWindow(window);
            hookSameOriginChildFrames(window);
            checks++;
            if (checks >= 60) window.clearInterval(timer);
          }, 500);

          document.addEventListener('DOMContentLoaded', function() {
            hookSameOriginChildFrames(window);
          });
          window.addEventListener('load', function() {
            hookSameOriginChildFrames(window);
          });
        })();
    """.trimIndent()

    fun attach(
        webView: WebView,
        onPrintHtml: (html: String, jobTitle: String) -> Unit
    ) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                WebViewCompat.addWebMessageListener(
                    webView,
                    BRIDGE_NAME,
                    ALLOWED_ORIGINS
                ) { _, message, _, _, _ ->
                    val raw = message.data ?: return@addWebMessageListener
                    try {
                        val json = JSONObject(raw)
                        if (json.optString("type") == "print") {
                            val html = json.optString("html")
                            val title = json.optString("title", "RGHS_Document")
                            if (html.isNotBlank()) {
                                onPrintHtml(html, title)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    PRINT_SHIM_JS,
                    ALLOWED_ORIGINS
                )
            }
        } catch (_: Throwable) {
            // Safe guard for customized vendor WebView implementations
        }
    }
}
