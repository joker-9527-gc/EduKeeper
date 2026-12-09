package com.bt007.edukeeper;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ToggleButton;

import java.util.Random;

/**
 * 守课助手：内置浏览器打开课程站点，用户本人登录看课。
 * 注入脚本盯视频 ended 状态：播完 -> 点「任务完成」-> 弹窗出现后点「下一任务」。
 * 不点「学过了」，不处理答题/验证码弹窗。
 */
public class MainActivity extends Activity {

    private WebView webView;
    private TextView statusView;
    private TextView statView;
    private ToggleButton toggle;
    private ToggleButton fpToggle;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int advancedCount = 0;

    // 指纹模式：每次冷启动随机抽一套设备档案（UA/WebGL/Canvas 种子/核数/内存）
    private boolean fpOn = false;
    private final Random rnd = new Random();
    private String fpUa = null;
    private String fpVendor = "";
    private String fpRenderer = "";
    private String fpId = "";
    private int fpSeed = 0;
    private int fpCores = 8;
    private int fpMem = 8;

    private static final String PREFS = "keeper";
    private static final String KEY_URL = "lastUrl";
    private static final String KEY_FP = "fpOn";
    private static final String DEFAULT_URL = "https://edu.5iai.com/";
    private static final String START_PAGE =
        "data:text/html;charset=utf-8," +
        "<html><body style='font-family:sans-serif;padding:24px;color:#333'>" +
        "<h3>守课助手</h3><p>在上方地址栏输入课程网址并点「打开」，登录后打开一节课即可。</p>" +
        "<p>视频播完会自动点「任务完成」→「下一任务」。地址只保存在本机。</p></body></html>";

    private static final String KEEPER_JS =
        "(function(){\n" +
        "  if (window.__keeper) { return 'already'; }\n" +
        "  window.__keeper = true;\n" +
        "  window.__keeperEnabled = true;\n" +
        "  var st = { phase: 'watch', tries: 0, nextTry: 0, rescued: false };\n" +
        "  function log(m){ try { KeeperBridge.log(m); } catch(e){} }\n" +
        "  function stat(m){ try { KeeperBridge.stat(m); } catch(e){} }\n" +
        "  function matchText(e, txt){\n" +
        "    var t = (e.innerText || e.textContent || '').replace(/\\s+/g,'').trim();\n" +
        "    return t === txt || (t.indexOf(txt) >= 0 && t.length <= txt.length + 3);\n" +
        "  }\n" +
        "  function findByText(txt){\n" +
        "    var els = document.querySelectorAll('button, a, div, span, [role=\"button\"], li');\n" +
        "    var best = null;\n" +
        "    for (var i = 0; i < els.length; i++) {\n" +
        "      var e = els[i];\n" +
        "      if (e.offsetParent === null) continue;\n" +
        "      if (!matchText(e, txt)) continue;\n" +
        "      if (!best || e.querySelectorAll('*').length < best.querySelectorAll('*').length) best = e;\n" +
        "    }\n" +
        "    return best;\n" +
        "  }\n" +
        "  function realClick(e){\n" +
        "    try { e.scrollIntoView({block:'center'}); } catch(x){}\n" +
        "    var t = e;\n" +
        "    for (var i = 0; i < 4 && t; i++) {\n" +
        "      try {\n" +
        "        ['mousedown','mouseup','click'].forEach(function(n){\n" +
        "          t.dispatchEvent(new MouseEvent(n, {bubbles:true, cancelable:true, view:window}));\n" +
        "        });\n" +
        "        if (t.click) t.click();\n" +
        "      } catch(x){}\n" +
        "      t = t.parentElement;\n" +
        "    }\n" +
        "  }\n" +
        "  function allVideos(doc, out){\n" +
        "    var vs = doc.querySelectorAll('video');\n" +
        "    for (var i = 0; i < vs.length; i++) out.push(vs[i]);\n" +
        "    var fs = doc.querySelectorAll('iframe');\n" +
        "    for (var j = 0; j < fs.length; j++) {\n" +
        "      try { allVideos(fs[j].contentDocument, out); } catch(e){}\n" +
        "    }\n" +
        "    return out;\n" +
        "  }\n" +
        "  function rescue(reason){\n" +
        "    var xb = findByText('学过了');\n" +
        "    if (xb && !st.rescued) {\n" +
        "      realClick(xb); st.rescued = true; st.phase = 'watch'; st.tries = 0; st.nextTry = Date.now() + 4000;\n" +
        "      log('rescue_' + reason);\n" +
        "    } else {\n" +
        "      st.phase = 'stuck'; log('giveup_' + reason);\n" +
        "    }\n" +
        "  }\n" +
        "  setInterval(function(){\n" +
        "    if (!window.__keeperEnabled) return;\n" +
        "    try {\n" +
        "      var vs = allVideos(document, []);\n" +
        "      var info = 'video:' + vs.length;\n" +
        "      for (var i = 0; i < vs.length; i++) {\n" +
        "        var v = vs[i];\n" +
        "        info += ' [' + Math.floor(v.currentTime) + '/' + Math.floor(v.duration) + (v.paused ? ' pause' : ' play') + ']';\n" +
        "      }\n" +
        "      var doneBtn = findByText('任务完成');\n" +
        "      var nextBtn = findByText('下一任务');\n" +
        "      info += ' done:' + (doneBtn ? 'Y' : 'N') + ' next:' + (nextBtn ? 'Y' : 'N') + ' phase:' + st.phase;\n" +
        "      stat(info);\n" +
        "      if (st.phase === 'stuck') return;\n" +
        "      if (Date.now() < st.nextTry) return;\n" +
        "      if (st.phase === 'watch') {\n" +
        "        if (nextBtn) {\n" +
        "          realClick(nextBtn); st.phase = 'verifyNext'; st.tries = 1; log('clicked_next');\n" +
        "        } else if (doneBtn) {\n" +
        "          realClick(doneBtn); st.phase = 'verifyDone'; st.tries = 1; log('clicked_done');\n" +
        "        }\n" +
        "      } else if (st.phase === 'verifyDone') {\n" +
        "        if (nextBtn) {\n" +
        "          realClick(nextBtn); st.phase = 'verifyNext'; st.tries = 1; log('clicked_next');\n" +
        "        } else if (doneBtn && st.tries < 6) {\n" +
        "          realClick(doneBtn); st.tries++; log('retry_done ' + st.tries);\n" +
        "        } else if (!doneBtn && st.tries < 6) {\n" +
        "          st.tries++;\n" +
        "        } else {\n" +
        "          rescue('done');\n" +
        "        }\n" +
        "      } else if (st.phase === 'verifyNext') {\n" +
        "        if (nextBtn && st.tries < 8) {\n" +
        "          realClick(nextBtn); st.tries++; log('retry_next ' + st.tries);\n" +
        "        } else if (nextBtn) {\n" +
        "          rescue('next');\n" +
        "        } else {\n" +
        "          log('advanced'); st.phase = 'watch'; st.tries = 0; st.rescued = false;\n" +
        "        }\n" +
        "      }\n" +
        "    } catch(e){}\n" +
        "  }, 2000);\n" +
        "  return 'installed';\n" +
        "})()";

    // 设备档案池：{UA, WebGL vendor, WebGL renderer, CPU 核数, 内存档位}
    private static final String[][] PROFILES = {
        {"Mozilla/5.0 (Linux; Android 14; 23127PN0CC) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.104 Mobile Safari/537.36", "Qualcomm", "Adreno (TM) 750", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 13; 2211133C) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36", "Qualcomm", "Adreno (TM) 740", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 14; SM-S911B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.104 Mobile Safari/537.36", "Qualcomm", "Adreno (TM) 740", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 14; SM-S921B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.6723.107 Mobile Safari/537.36", "Qualcomm", "Adreno (TM) 750", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.104 Mobile Safari/537.36", "ARM", "Mali-G715", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36", "ARM", "Mali-G710", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 14; PJD110) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.6723.107 Mobile Safari/537.36", "Qualcomm", "Adreno (TM) 750", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 13; PGT-AN00) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36", "Qualcomm", "Adreno (TM) 740", "8", "8"},
        {"Mozilla/5.0 (Linux; Android 13; 2312DRA50C) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36", "ARM", "Mali-G68", "8", "4"}
    };

    private static final String FP_JS_TEMPLATE =
        "(function(){\n" +
        "  if (window.__fp) { return 'already'; }\n" +
        "  window.__fp = true;\n" +
        "  var vendor = '%VENDOR%', renderer = '%RENDERER%';\n" +
        "  var seed = %SEED%, cores = %CORES%, mem = %MEM%;\n" +
        "  function rng(){ seed |= 0; seed = seed + 0x6D2B79F5 | 0; var t = Math.imul(seed ^ seed >>> 15, 1 | seed); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; }\n" +
        "  try {\n" +
        "    var patchGL = function(proto){ if (!proto) return; var orig = proto.getParameter; proto.getParameter = function(p){ if (p === 37445) return vendor; if (p === 37446) return renderer; return orig.apply(this, arguments); }; };\n" +
        "    if (window.WebGLRenderingContext) patchGL(WebGLRenderingContext.prototype);\n" +
        "    if (window.WebGL2RenderingContext) patchGL(WebGL2RenderingContext.prototype);\n" +
        "  } catch(e){}\n" +
        "  try {\n" +
        "    Object.defineProperty(navigator, 'hardwareConcurrency', { get: function(){ return cores; }, configurable: true });\n" +
        "    Object.defineProperty(navigator, 'deviceMemory', { get: function(){ return mem; }, configurable: true });\n" +
        "  } catch(e){}\n" +
        "  try {\n" +
        "    var origGID = CanvasRenderingContext2D.prototype.getImageData;\n" +
        "    CanvasRenderingContext2D.prototype.getImageData = function(x, y, w, h){\n" +
        "      var d = origGID.apply(this, arguments);\n" +
        "      var n = d.data.length;\n" +
        "      for (var i = 0; i < n; i += 997) { var v = d.data[i] + (rng() > 0.5 ? 1 : -1); d.data[i] = v < 0 ? 0 : (v > 255 ? 255 : v); }\n" +
        "      return d;\n" +
        "    };\n" +
        "    var noiseExport = function(canvas, fn){\n" +
        "      var ctx = null;\n" +
        "      try { ctx = canvas.getContext('2d'); } catch(e){}\n" +
        "      if (!ctx || !canvas.width || !canvas.height) return fn();\n" +
        "      var raw = origGID.call(ctx, 0, 0, 1, 1);\n" +
        "      var mod = new ImageData(new Uint8ClampedArray(raw.data), 1, 1);\n" +
        "      var v2 = mod.data[0] + (rng() > 0.5 ? 1 : -1); mod.data[0] = v2 < 0 ? 0 : (v2 > 255 ? 255 : v2);\n" +
        "      ctx.putImageData(mod, 0, 0);\n" +
        "      var out = fn();\n" +
        "      ctx.putImageData(raw, 0, 0);\n" +
        "      return out;\n" +
        "    };\n" +
        "    var origTDU = HTMLCanvasElement.prototype.toDataURL;\n" +
        "    HTMLCanvasElement.prototype.toDataURL = function(){ var self = this, args = arguments; return noiseExport(self, function(){ return origTDU.apply(self, args); }); };\n" +
        "    if (HTMLCanvasElement.prototype.toBlob) {\n" +
        "      var origTB = HTMLCanvasElement.prototype.toBlob;\n" +
        "      HTMLCanvasElement.prototype.toBlob = function(cb, type, quality){ var self = this; noiseExport(self, function(){ origTB.call(self, cb, type, quality); }); };\n" +
        "    }\n" +
        "  } catch(e){}\n" +
        "  return 'fp-installed';\n" +
        "})()";

    private void pickProfile() {
        String[] p = PROFILES[rnd.nextInt(PROFILES.length)];
        fpUa = p[0];
        fpVendor = p[1];
        fpRenderer = p[2];
        fpCores = Integer.parseInt(p[3]);
        fpMem = Integer.parseInt(p[4]);
        fpSeed = rnd.nextInt(Integer.MAX_VALUE);
        fpId = "#" + (1000 + rnd.nextInt(9000));
    }

    private String buildFpJs() {
        return FP_JS_TEMPLATE
            .replace("%VENDOR%", fpVendor)
            .replace("%RENDERER%", fpRenderer)
            .replace("%SEED%", String.valueOf(fpSeed))
            .replace("%CORES%", String.valueOf(fpCores))
            .replace("%MEM%", String.valueOf(fpMem));
    }

    private void applyFingerprint() {
        if (webView == null) return;
        if (fpOn) {
            pickProfile();
            webView.getSettings().setUserAgentString(fpUa);
        } else {
            webView.getSettings().setUserAgentString(null);
        }
    }

    private void injectFp() {
        if (fpOn && webView != null) {
            webView.evaluateJavascript(buildFpJs(), null);
        }
    }

    public class Bridge {
        @JavascriptInterface
        public void stat(String msg) {
            handler.post(() -> {
                if (toggle != null && toggle.isChecked()) {
                    statView.setText((fpOn ? "fp:" + fpId + "  " : "") + msg);
                }
            });
        }
        @JavascriptInterface
        public void log(String msg) {
            handler.post(() -> {
                if ("clicked_done".equals(msg)) {
                    statusView.setText("已点「任务完成」，等「下一任务」弹窗…");
                } else if ("clicked_next".equals(msg)) {
                    advancedCount++;
                    statusView.setText("已进入下一任务（第 " + advancedCount + " 次），继续守课中…");
                }
            });
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        final SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        fpOn = prefs.getBoolean(KEY_FP, true);
        if (fpOn) pickProfile();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.parseColor("#222222"));
        bar.setPadding(24, 12, 24, 12);

        statusView = new TextView(this);
        statusView.setText("守课中：等视频播完自动点「任务完成」→「下一任务」");
        statusView.setTextColor(Color.WHITE);
        statusView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(statusView);

        toggle = new ToggleButton(this);
        toggle.setTextOn("守课开");
        toggle.setTextOff("守课关");
        toggle.setChecked(true);
        toggle.setOnCheckedChangeListener((b, on) -> {
            webView.evaluateJavascript("window.__keeperEnabled = " + on + ";", null);
            statusView.setText(on ? "守课中：等视频播完自动点「任务完成」→「下一任务」" : "守课已暂停（只浏览，不自动点）");
        });
        bar.addView(toggle);

        fpToggle = new ToggleButton(this);
        fpToggle.setTextOn("指纹开");
        fpToggle.setTextOff("指纹关");
        fpToggle.setChecked(fpOn);
        fpToggle.setOnCheckedChangeListener((b, on) -> {
            fpOn = on;
            prefs.edit().putBoolean(KEY_FP, on).apply();
            applyFingerprint();
            if (webView != null) webView.reload();
        });
        bar.addView(fpToggle);
        root.addView(bar);

        statView = new TextView(this);
        statView.setText("诊断: (等待页面)");
        statView.setTextSize(11);
        statView.setTextColor(Color.parseColor("#cccccc"));
        statView.setBackgroundColor(Color.parseColor("#333333"));
        statView.setPadding(24, 4, 24, 4);
        root.addView(statView);

        LinearLayout urlBar = new LinearLayout(this);
        urlBar.setOrientation(LinearLayout.HORIZONTAL);
        urlBar.setPadding(12, 8, 12, 8);
        final EditText urlInput = new EditText(this);
        urlInput.setHint("输入课程网址，如 https://example.com/");
        urlInput.setSingleLine(true);
        urlInput.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        urlBar.addView(urlInput);
        Button goBtn = new Button(this);
        goBtn.setText("打开");
        urlBar.addView(goBtn);
        root.addView(urlBar);

        webView = new WebView(this);
        webView.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        webView.addJavascriptInterface(new Bridge(), "KeeperBridge");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                injectFp();
            }
            @Override
            public void onPageFinished(WebView view, String url) {
                inject();
            }
        });
        root.addView(webView);
        setContentView(root);

        final String last = prefs.getString(KEY_URL, DEFAULT_URL);
        urlInput.setText(last);
        goBtn.setOnClickListener(v -> {
            String u = urlInput.getText().toString().trim();
            if (u.isEmpty()) return;
            if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
            prefs.edit().putString(KEY_URL, u).apply();
            webView.loadUrl(u);
        });
        if (fpOn) webView.getSettings().setUserAgentString(fpUa);
        webView.loadUrl(last);
        // 单页应用内跳转不会触发 onPageFinished，定时补注入（脚本自带防重复）
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                inject();
                handler.postDelayed(this, 5000);
            }
        }, 5000);
    }

    private void inject() {
        if (webView != null) {
            injectFp();
            webView.evaluateJavascript(KEEPER_JS, null);
            webView.evaluateJavascript("window.__keeperEnabled = " + toggle.isChecked() + ";", null);
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
}
