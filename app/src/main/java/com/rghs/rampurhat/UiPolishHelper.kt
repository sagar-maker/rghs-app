package com.rghs.rampurhat

import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

object UiPolishHelper {

    private val ALLOWED_ORIGINS = setOf(
        "https://script.google.com",
        "https://script.googleusercontent.com",
        "https://*.googleusercontent.com"
    )

    private val UI_POLISH_JS = """
        (function() {
          var STYLE_ID = 'rghs-native-mobile-polish';
          var CSS = [
            '@media screen and (max-width: 900px) {',
            '  .ticker-wrap {',
            '    border-bottom: 1px solid #fecaca !important;',
            '    padding: 5px 0 !important;',
            '  }',
            '  .nav-inner {',
            '    flex-wrap: wrap !important;',
            '    align-items: center !important;',
            '    justify-content: space-between !important;',
            '    padding: 8px 12px !important;',
            '    gap: 8px !important;',
            '  }',
            '  .brand {',
            '    flex: 1 1 0% !important;',
            '    min-width: 0 !important;',
            '    flex-shrink: 1 !important;',
            '    gap: 8px !important;',
            '  }',
            '  .brand img {',
            '    width: 44px !important;',
            '    height: 44px !important;',
            '  }',
            '  .brand-text { min-width: 0 !important; }',
            '  .brand-text h1 {',
            '    font-size: clamp(12px, 3.4vw, 14px) !important;',
            '    line-height: 1.18 !important;',
            '  }',
            '  .brand-text .sub-gov {',
            '    font-size: 11px !important;',
            '    line-height: 1.2 !important;',
            '    margin-top: 1px !important;',
            '  }',
            '  .brand-text .sub-loc {',
            '    font-size: 10px !important;',
            '    line-height: 1.2 !important;',
            '  }',
            '  .menu-toggle {',
            '    display: inline-flex !important;',
            '    align-items: center !important;',
            '    justify-content: center !important;',
            '    width: 42px !important;',
            '    height: 42px !important;',
            '    padding: 0 !important;',
            '    border-radius: 11px !important;',
            '    border: 1px solid #bfdbfe !important;',
            '    background: #eff6ff !important;',
            '    color: #1e3a8a !important;',
            '    font-size: 20px !important;',
            '    line-height: 1 !important;',
            '    flex-shrink: 0 !important;',
            '    order: 2 !important;',
            '  }',
            '  .nav-links {',
            '    order: 3 !important;',
            '    width: 100% !important;',
            '    margin-top: 6px !important;',
            '    padding: 10px !important;',
            '    border-radius: 14px !important;',
            '    background: #ffffff !important;',
            '    border: 1px solid #e2e8f0 !important;',
            '    box-shadow: 0 12px 28px rgba(15, 23, 42, 0.12) !important;',
            '  }',
            '  .hero {',
            '    padding: 28px 0 46px !important;',
            '  }',
            '  .hero-actions {',
            '    display: grid !important;',
            '    grid-template-columns: 1fr 1fr !important;',
            '    gap: 10px !important;',
            '    width: 100% !important;',
            '  }',
            '  .hero-actions > button {',
            '    width: 100% !important;',
            '    justify-content: center !important;',
            '    text-align: center !important;',
            '    border-radius: 12px !important;',
            '  }',
            '  .hero-actions .btn-gold {',
            '    grid-column: 1 / -1 !important;',
            '    padding: 13px 16px !important;',
            '    font-size: 15px !important;',
            '    font-weight: 800 !important;',
            '    border-radius: 14px !important;',
            '    box-shadow: 0 6px 16px rgba(245, 158, 11, 0.35) !important;',
            '  }',
            '  .hero-actions button[onclick*="selfservice"] {',
            '    grid-column: 1 / -1 !important;',
            '    background: linear-gradient(135deg, #0f766e 0%, #059669 100%) !important;',
            '    color: #ffffff !important;',
            '    border: 1.5px solid rgba(255, 255, 255, 0.55) !important;',
            '    padding: 13px 16px !important;',
            '    font-size: 15px !important;',
            '    font-weight: 800 !important;',
            '    border-radius: 14px !important;',
            '    box-shadow: 0 8px 20px rgba(15, 118, 110, 0.42) !important;',
            '    display: inline-flex !important;',
            '    align-items: center !important;',
            '    justify-content: center !important;',
            '    gap: 6px !important;',
            '    flex-wrap: wrap !important;',
            '  }',
            '  .hero-actions button[onclick*="selfservice"]::after {',
            '    content: "ID • Fees →" !important;',
            '    font-size: 11px !important;',
            '    font-weight: 700 !important;',
            '    background: rgba(255, 255, 255, 0.22) !important;',
            '    padding: 2px 9px !important;',
            '    border-radius: 999px !important;',
            '  }',
            '  .hero-actions button[onclick*="academics"],',
            '  .hero-actions button[onclick*="hostel"] {',
            '    background: rgba(255, 255, 255, 0.14) !important;',
            '    backdrop-filter: blur(6px) !important;',
            '    border: 1px solid rgba(255, 255, 255, 0.35) !important;',
            '    padding: 11px 8px !important;',
            '    font-size: 12.6px !important;',
            '    line-height: 1.25 !important;',
            '  }',
            '  .stats-strip {',
            '    display: grid !important;',
            '    grid-template-columns: 1fr 1fr !important;',
            '    gap: 10px !important;',
            '    padding: 0 14px !important;',
            '    margin-top: -24px !important;',
            '  }',
            '  .stats-strip .stat-card {',
            '    border-radius: 16px !important;',
            '    padding: 14px 12px !important;',
            '    box-shadow: 0 8px 20px rgba(15, 23, 42, 0.08) !important;',
            '    text-align: center !important;',
            '  }',
            '}'
          ].join('\n');

          function injectIntoDoc(doc) {
            try {
              if (!doc) return;
              // Only inject into the actual RGHS app document (not GAS outer shell)
              if (!doc.querySelector('.navbar, .hero-actions, .stats-strip')) return;
              if (doc.getElementById(STYLE_ID)) return;
              var style = doc.createElement('style');
              style.id = STYLE_ID;
              style.type = 'text/css';
              style.textContent = CSS;
              (doc.body || doc.head || doc.documentElement).appendChild(style);
            } catch (err) {}
          }

          function scanFrames(win) {
            try {
              if (!win || !win.document) return;
              injectIntoDoc(win.document);
              var frames = win.document.querySelectorAll('iframe');
              for (var i = 0; i < frames.length; i++) {
                try {
                  var cw = frames[i].contentWindow;
                  if (cw && cw.document) {
                    injectIntoDoc(cw.document);
                    scanFrames(cw);
                  }
                } catch (crossOriginErr) {}
              }
            } catch (err) {}
          }

          scanFrames(window);
          var ticks = 0;
          var timer = window.setInterval(function() {
            scanFrames(window);
            ticks++;
            if (ticks >= 60) window.clearInterval(timer);
          }, 500);
          document.addEventListener('DOMContentLoaded', function() { scanFrames(window); });
          window.addEventListener('load', function() { scanFrames(window); });
        })();
    """.trimIndent()

    fun attach(webView: WebView) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    UI_POLISH_JS,
                    ALLOWED_ORIGINS
                )
            }
        } catch (_: Throwable) {
            // Safe guard for customized vendor WebView implementations
        }
    }
}
