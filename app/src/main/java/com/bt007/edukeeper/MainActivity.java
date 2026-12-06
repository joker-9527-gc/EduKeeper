package com.bt007.edukeeper;

import android.app.Activity;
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
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int advancedCount = 0;

    private static final String PREFS = "keeper";
    private static final String KEY_URL = "lastUrl";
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
        "  var st = { handledFor: null, phase: 'watch', tries: 0 };\n" +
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
        "  setInterval(function(){\n" +
        "    if (!window.__keeperEnabled) return;\n" +
        "    try {\n" +
        "      var vs = allVideos(document, []);\n" +
        "      var info = 'video:' + vs.length;\n" +
        "      var endedKey = null;\n" +
        "      for (var i = 0; i < vs.length; i++) {\n" +
        "        var v = vs[i];\n" +
        "        info += ' [' + Math.floor(v.currentTime) + '/' + Math.floor(v.duration) + (v.paused ? ' pause' : ' play') + ']';\n" +
        "        if (v.duration > 0 && v.currentTime > 1 && (v.ended || (v.currentTime >= v.duration - 0.5 && v.paused))) endedKey = v.currentSrc || v.src || ('idx' + i);\n" +
        "      }\n" +
        "      var doneBtn = findByText('任务完成');\n" +
        "      var nextBtn = findByText('下一任务');\n" +
        "      info += ' done:' + (doneBtn ? 'Y' : 'N') + ' next:' + (nextBtn ? 'Y' : 'N') + ' phase:' + st.phase;\n" +
        "      stat(info);\n" +
        "      if (st.phase === 'watch') {\n" +
        "        if (nextBtn && findByText('学习进度')) {\n" +
        "          realClick(nextBtn); st.handledFor = endedKey || 'card'; st.phase = 'verifyNext'; st.tries = 1; log('clicked_next_card');\n" +
        "        } else if (endedKey && st.handledFor !== endedKey && doneBtn) {\n" +
        "          realClick(doneBtn); st.handledFor = endedKey; st.phase = 'verifyDone'; st.tries = 1; log('clicked_done');\n" +
        "        } else if (nextBtn && doneBtn && endedKey && st.handledFor !== endedKey) {\n" +
        "          realClick(nextBtn); st.handledFor = endedKey; st.phase = 'verifyNext'; st.tries = 1; log('clicked_next');\n" +
        "        }\n" +
        "      } else if (st.phase === 'verifyDone') {\n" +
        "        if (nextBtn) {\n" +
        "          realClick(nextBtn); log('clicked_next'); st.phase = 'verifyNext'; st.tries = 1;\n" +
        "        } else if (doneBtn && st.tries < 6) {\n" +
        "          realClick(doneBtn); st.tries++; log('retry_done ' + st.tries);\n" +
        "        } else {\n" +
        "          log('giveup_done'); st.phase = 'watch';\n" +
        "        }\n" +
        "      } else if (st.phase === 'verifyNext') {\n" +
        "        if (nextBtn && st.tries < 8) {\n" +
        "          realClick(nextBtn); st.tries++; log('retry_next ' + st.tries);\n" +
        "        } else if (nextBtn) {\n" +
        "          log('giveup_next'); st.phase = 'watch'; st.handledFor = null;\n" +
        "        } else {\n" +
        "          log('advanced'); st.phase = 'watch'; st.handledFor = null; st.tries = 0;\n" +
        "        }\n" +
        "      }\n" +
        "    } catch(e){}\n" +
        "  }, 2000);\n" +
        "  return 'installed';\n" +
        "})()";

    public class Bridge {
        @JavascriptInterface
        public void stat(String msg) {
            handler.post(() -> {
                if (toggle != null && toggle.isChecked()) statView.setText(msg);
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
            public void onPageFinished(WebView view, String url) {
                inject();
            }
        });
        root.addView(webView);
        setContentView(root);

        final SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        final String last = prefs.getString(KEY_URL, DEFAULT_URL);
        urlInput.setText(last);
        goBtn.setOnClickListener(v -> {
            String u = urlInput.getText().toString().trim();
            if (u.isEmpty()) return;
            if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
            prefs.edit().putString(KEY_URL, u).apply();
            webView.loadUrl(u);
        });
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
