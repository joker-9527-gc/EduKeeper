// EduKeeper for Windows (WebView2 edition)
//
// Same job as the Android app: host the course site in an embedded browser,
// let the user log in and watch, and inject keeper.js (logic identical to
// Android v1.6) which clicks through to the next task when a video ends.
// Uses the WebView2 runtime that ships with Windows 11, so the exe stays tiny.

#include <windows.h>
#include <shlwapi.h>
#include <string>
#include <vector>

#include "WebView2.h"
#include "keeper_js.h"

static const wchar_t* DEFAULT_URL = L"https://edu.5iai.com/";
static const int TOOLBAR_HEIGHT = 88;

static HWND g_hwnd = nullptr;
static HWND g_status = nullptr;
static HWND g_diag = nullptr;
static HWND g_urlEdit = nullptr;
static HWND g_toggle = nullptr;

static ICoreWebView2Controller* g_controller = nullptr;
static ICoreWebView2* g_webview = nullptr;

static bool g_enabled = true;
static int g_advancedCount = 0;
static std::wstring g_keeperJsW;

// ---------- small helpers ----------

static std::wstring Utf8ToWide(const unsigned char* data, size_t len) {
  if (len == 0) return L"";
  int n = MultiByteToWideChar(CP_UTF8, 0, reinterpret_cast<const char*>(data),
                              static_cast<int>(len), nullptr, 0);
  std::wstring w(n, L'\0');
  MultiByteToWideChar(CP_UTF8, 0, reinterpret_cast<const char*>(data),
                      static_cast<int>(len), &w[0], n);
  return w;
}

static std::wstring ExeDir() {
  wchar_t buf[MAX_PATH];
  GetModuleFileNameW(nullptr, buf, MAX_PATH);
  std::wstring p(buf);
  size_t pos = p.find_last_of(L'\\');
  return (pos == std::wstring::npos) ? L"." : p.substr(0, pos);
}

static std::wstring ConfigPath() { return ExeDir() + L"\\keeper-config.txt"; }

static std::wstring LoadLastUrl() {
  HANDLE h = CreateFileW(ConfigPath().c_str(), GENERIC_READ, FILE_SHARE_READ,
                         nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
  if (h == INVALID_HANDLE_VALUE) return DEFAULT_URL;
  char buf[2048];
  DWORD read = 0;
  ReadFile(h, buf, sizeof(buf) - 1, &read, nullptr);
  CloseHandle(h);
  if (read == 0) return DEFAULT_URL;
  buf[read] = '\0';
  std::wstring u = Utf8ToWide(reinterpret_cast<unsigned char*>(buf), read);
  while (!u.empty() && (u.back() == L'\r' || u.back() == L'\n' || u.back() == L' '))
    u.pop_back();
  return u.empty() ? std::wstring(DEFAULT_URL) : u;
}

static void SaveLastUrl(const std::wstring& u) {
  int n = WideCharToMultiByte(CP_UTF8, 0, u.c_str(), -1, nullptr, 0, nullptr, nullptr);
  if (n <= 1) return;
  std::vector<char> buf(n);
  WideCharToMultiByte(CP_UTF8, 0, u.c_str(), -1, buf.data(), n, nullptr, nullptr);
  HANDLE h = CreateFileW(ConfigPath().c_str(), GENERIC_WRITE, 0, nullptr,
                         CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
  if (h == INVALID_HANDLE_VALUE) return;
  DWORD written = 0;
  WriteFile(h, buf.data(), static_cast<DWORD>(n - 1), &written, nullptr);
  CloseHandle(h);
}

static void SetStatus(const wchar_t* text) {
  if (g_status) SetWindowTextW(g_status, text);
}

static void ApplyScreenOn() {
  if (g_enabled) {
    SetThreadExecutionState(ES_CONTINUOUS | ES_DISPLAY_REQUIRED | ES_SYSTEM_REQUIRED);
  } else {
    SetThreadExecutionState(ES_CONTINUOUS);
  }
}

// ---------- keeper injection ----------

static void Inject() {
  if (!g_webview) return;
  // Bridge shim: the WebView2 equivalent of Android's JavascriptInterface /
  // the Electron preload. keeper.js itself is unchanged.
  std::wstring script =
      L"window.KeeperBridge={"
      L"log:function(m){window.chrome.webview.postMessage('log:'+m)},"
      L"stat:function(m){window.chrome.webview.postMessage('stat:'+m)}};\n";
  script += g_keeperJsW;
  script += L"\nwindow.__keeperEnabled = ";
  script += g_enabled ? L"true;" : L"false;";
  g_webview->ExecuteScript(script.c_str(), nullptr);
}

static void Layout() {
  if (!g_hwnd) return;
  RECT rc;
  GetClientRect(g_hwnd, &rc);
  int w = rc.right - rc.left;
  MoveWindow(g_status, 10, 6, w - 130, 24, TRUE);
  MoveWindow(g_toggle, w - 110, 6, 100, 24, TRUE);
  MoveWindow(g_diag, 10, 32, w - 20, 18, TRUE);
  MoveWindow(g_urlEdit, 10, 54, w - 110, 26, TRUE);
  HWND go = GetDlgItem(g_hwnd, 1003);
  if (go) MoveWindow(go, w - 90, 54, 80, 26, TRUE);
  if (g_controller) {
    RECT bounds = {0, TOOLBAR_HEIGHT, rc.right, rc.bottom};
    g_controller->put_Bounds(bounds);
  }
}

static void NavigateFromBar() {
  wchar_t buf[2048];
  GetWindowTextW(g_urlEdit, buf, 2048);
  std::wstring u(buf);
  size_t a = u.find_first_not_of(L" \t\r\n");
  size_t b = u.find_last_not_of(L" \t\r\n");
  if (a == std::wstring::npos) return;
  u = u.substr(a, b - a + 1);
  if (u.rfind(L"http://", 0) != 0 && u.rfind(L"https://", 0) != 0)
    u = L"https://" + u;
  SaveLastUrl(u);
  if (g_webview) g_webview->Navigate(u.c_str());
}

// ---------- COM callback helpers ----------

template <typename T>
class Callback : public T {
 public:
  // MinGW has no __uuidof() support for WebView2 interfaces, so the IID
  // (an IID_* constant from WebView2.h) is passed in explicitly.
  explicit Callback(const IID& iid) : ref_(1), iid_(iid) {}
  ULONG STDMETHODCALLTYPE AddRef() override {
    return InterlockedIncrement(&ref_);
  }
  ULONG STDMETHODCALLTYPE Release() override {
    ULONG r = InterlockedDecrement(&ref_);
    if (r == 0) delete this;
    return r;
  }
  HRESULT STDMETHODCALLTYPE QueryInterface(REFIID riid, void** ppv) override {
    if (riid == __uuidof(IUnknown) || riid == iid_) {
      *ppv = static_cast<T*>(this);
      AddRef();
      return S_OK;
    }
    *ppv = nullptr;
    return E_NOINTERFACE;
  }

 protected:
  virtual ~Callback() = default;

 private:
  long ref_;
  const IID& iid_;
};

class MessageHandler
    : public Callback<ICoreWebView2WebMessageReceivedEventHandler> {
 public:
  MessageHandler()
      : Callback(IID_ICoreWebView2WebMessageReceivedEventHandler) {}
  HRESULT STDMETHODCALLTYPE Invoke(ICoreWebView2* sender,
                                   ICoreWebView2WebMessageReceivedEventArgs* args) override {
    (void)sender;
    LPWSTR raw = nullptr;
    if (FAILED(args->TryGetWebMessageAsString(&raw)) || !raw) return S_OK;
    std::wstring msg(raw);
    CoTaskMemFree(raw);
    if (msg.rfind(L"stat:", 0) == 0) {
      if (g_toggle && SendMessageW(g_toggle, BM_GETCHECK, 0, 0) == BST_CHECKED) {
        std::wstring d = L"诊断: " + msg.substr(5);
        SetWindowTextW(g_diag, d.c_str());
      }
    } else if (msg.rfind(L"log:", 0) == 0) {
      std::wstring m = msg.substr(4);
      if (m == L"clicked_done") {
        SetStatus(L"已点「任务完成」，等「下一任务」弹窗…");
      } else if (m == L"clicked_next") {
        g_advancedCount++;
        wchar_t buf[128];
        wsprintfW(buf, L"已进入下一任务（第 %d 次），继续守课中…", g_advancedCount);
        SetStatus(buf);
      }
    }
    return S_OK;
  }
};

class NavHandler
    : public Callback<ICoreWebView2NavigationCompletedEventHandler> {
 public:
  NavHandler() : Callback(IID_ICoreWebView2NavigationCompletedEventHandler) {}
  HRESULT STDMETHODCALLTYPE Invoke(ICoreWebView2* sender,
                                   ICoreWebView2NavigationCompletedEventArgs* args) override {
    (void)sender;
    (void)args;
    Inject();
    return S_OK;
  }
};

class ControllerHandler
    : public Callback<ICoreWebView2CreateCoreWebView2ControllerCompletedHandler> {
 public:
  ControllerHandler()
      : Callback(IID_ICoreWebView2CreateCoreWebView2ControllerCompletedHandler) {}
  HRESULT STDMETHODCALLTYPE Invoke(HRESULT result,
                                   ICoreWebView2Controller* controller) override {
    if (FAILED(result) || !controller) {
      MessageBoxW(g_hwnd,
                  L"WebView2 控制器创建失败。请确认系统 WebView2 运行时正常"
                  L"（Windows 11 默认自带），或重装 Microsoft Edge 后再试。",
                  L"守课助手", MB_ICONERROR);
      return S_OK;
    }
    g_controller = controller;
    g_controller->AddRef();
    g_controller->get_CoreWebView2(&g_webview);
    g_controller->put_IsVisible(TRUE);

    ICoreWebView2Settings* settings = nullptr;
    if (SUCCEEDED(g_webview->get_Settings(&settings)) && settings) {
      settings->put_IsStatusBarEnabled(FALSE);
      settings->Release();
    }
    EventRegistrationToken tok;
    g_webview->add_WebMessageReceived(new MessageHandler(), &tok);
    g_webview->add_NavigationCompleted(new NavHandler(), &tok);

    Layout();
    std::wstring url = LoadLastUrl();
    SetWindowTextW(g_urlEdit, url.c_str());
    g_webview->Navigate(url.c_str());
    return S_OK;
  }
};

class EnvOptions : public Callback<ICoreWebView2EnvironmentOptions> {
 public:
  EnvOptions() : Callback(IID_ICoreWebView2EnvironmentOptions) {}
  HRESULT STDMETHODCALLTYPE get_AdditionalBrowserArguments(LPWSTR* value) override {
    const wchar_t* args = L"--autoplay-policy=no-user-gesture-required";
    size_t bytes = (wcslen(args) + 1) * sizeof(wchar_t);
    *value = static_cast<LPWSTR>(CoTaskMemAlloc(bytes));
    if (*value) memcpy(*value, args, bytes);
    return S_OK;
  }
  HRESULT STDMETHODCALLTYPE put_AdditionalBrowserArguments(LPCWSTR) override {
    return S_OK;
  }
  HRESULT STDMETHODCALLTYPE get_Language(LPWSTR* value) override {
    *value = nullptr;
    return S_OK;
  }
  HRESULT STDMETHODCALLTYPE put_Language(LPCWSTR) override { return S_OK; }
  HRESULT STDMETHODCALLTYPE get_TargetCompatibleBrowserVersion(LPWSTR* value) override {
    *value = nullptr;
    return S_OK;
  }
  HRESULT STDMETHODCALLTYPE put_TargetCompatibleBrowserVersion(LPCWSTR) override {
    return S_OK;
  }
  HRESULT STDMETHODCALLTYPE get_AllowSingleSignOnUsingOSPrimaryAccount(BOOL* value) override {
    *value = FALSE;
    return S_OK;
  }
  HRESULT STDMETHODCALLTYPE put_AllowSingleSignOnUsingOSPrimaryAccount(BOOL) override {
    return S_OK;
  }
};

class EnvHandler
    : public Callback<ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler> {
 public:
  EnvHandler()
      : Callback(IID_ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler) {}
  HRESULT STDMETHODCALLTYPE Invoke(HRESULT result,
                                   ICoreWebView2Environment* env) override {
    if (FAILED(result) || !env) {
      MessageBoxW(g_hwnd,
                  L"未检测到 WebView2 运行时。Windows 11 默认自带；若缺失，"
                  L"请安装 Microsoft Edge，或从微软官网下载 "
                  L"Microsoft Edge WebView2 Runtime 后再运行本程序。",
                  L"守课助手", MB_ICONERROR);
      return S_OK;
    }
    env->CreateCoreWebView2Controller(g_hwnd, new ControllerHandler());
    return S_OK;
  }
};

typedef HRESULT(WINAPI* PFN_CreateEnv)(
    PCWSTR, PCWSTR, ICoreWebView2EnvironmentOptions*,
    ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler*);

static bool StartWebView2() {
  std::wstring loader = ExeDir() + L"\\WebView2Loader.dll";
  HMODULE dll = LoadLibraryW(loader.c_str());
  if (!dll) dll = LoadLibraryW(L"WebView2Loader.dll");
  if (!dll) {
    MessageBoxW(g_hwnd,
                L"缺少 WebView2Loader.dll，请把本程序和该文件放在同一文件夹里。",
                L"守课助手", MB_ICONERROR);
    return false;
  }
  auto createEnv = reinterpret_cast<PFN_CreateEnv>(
      GetProcAddress(dll, "CreateCoreWebView2EnvironmentWithOptions"));
  if (!createEnv) return false;
  std::wstring userData = ExeDir() + L"\\EduKeeperData";
  createEnv(nullptr, userData.c_str(), new EnvOptions(), new EnvHandler());
  return true;
}

// ---------- window ----------

static LRESULT CALLBACK WndProc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
  switch (msg) {
    case WM_CREATE: {
      g_status = CreateWindowW(L"STATIC",
          L"守课中：等视频播完自动点「任务完成」→「下一任务」",
          WS_CHILD | WS_VISIBLE, 10, 6, 600, 24, hwnd, nullptr, nullptr, nullptr);
      g_toggle = CreateWindowW(L"BUTTON", L"守课开",
          WS_CHILD | WS_VISIBLE | BS_AUTOCHECKBOX, 0, 6, 100, 24,
          hwnd, reinterpret_cast<HMENU>(1001), nullptr, nullptr);
      SendMessageW(g_toggle, BM_SETCHECK, BST_CHECKED, 0);
      g_diag = CreateWindowW(L"STATIC", L"诊断: (等待页面)",
          WS_CHILD | WS_VISIBLE, 10, 32, 600, 18, hwnd, nullptr, nullptr, nullptr);
      g_urlEdit = CreateWindowW(L"EDIT", L"",
          WS_CHILD | WS_VISIBLE | WS_BORDER | ES_AUTOHSCROLL,
          10, 54, 600, 26, hwnd, reinterpret_cast<HMENU>(1002), nullptr, nullptr);
      CreateWindowW(L"BUTTON", L"打开", WS_CHILD | WS_VISIBLE,
          0, 54, 80, 26, hwnd, reinterpret_cast<HMENU>(1003), nullptr, nullptr);
      HFONT font = static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
      HWND ctrls[] = {g_status, g_toggle, g_diag, g_urlEdit};
      for (HWND c : ctrls)
        SendMessageW(c, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
      SetTimer(hwnd, 1, 5000, nullptr);
      return 0;
    }
    case WM_COMMAND: {
      int id = LOWORD(wp);
      if (id == 1003) NavigateFromBar();
      if (id == 1001) {
        g_enabled = SendMessageW(g_toggle, BM_GETCHECK, 0, 0) == BST_CHECKED;
        ApplyScreenOn();
        SetStatus(g_enabled ? L"守课中：等视频播完自动点「任务完成」→「下一任务」"
                            : L"守课已暂停（只浏览，不自动点）");
        Inject();
      }
      return 0;
    }
    case WM_TIMER:
      if (wp == 1) Inject();
      return 0;
    case WM_SIZE:
      Layout();
      return 0;
    case WM_DESTROY:
      SetThreadExecutionState(ES_CONTINUOUS);
      if (g_controller) g_controller->Close();
      PostQuitMessage(0);
      return 0;
  }
  return DefWindowProcW(hwnd, msg, wp, lp);
}

int WINAPI wWinMain(HINSTANCE hInst, HINSTANCE, LPWSTR, int nShow) {
  CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
  g_keeperJsW = Utf8ToWide(KEEPER_JS_UTF8, sizeof(KEEPER_JS_UTF8) - 1);

  WNDCLASSW wc = {};
  wc.lpfnWndProc = WndProc;
  wc.hInstance = hInst;
  wc.lpszClassName = L"EduKeeperWinClass";
  wc.hbrBackground = reinterpret_cast<HBRUSH>(COLOR_WINDOW + 1);
  wc.hCursor = LoadCursor(nullptr, IDC_ARROW);
  RegisterClassW(&wc);

  g_hwnd = CreateWindowW(L"EduKeeperWinClass", L"守课助手（Windows WebView2 版）",
                         WS_OVERLAPPEDWINDOW, CW_USEDEFAULT, CW_USEDEFAULT,
                         1280, 860, nullptr, nullptr, hInst, nullptr);
  if (!g_hwnd) return 1;
  ShowWindow(g_hwnd, nShow);
  UpdateWindow(g_hwnd);
  ApplyScreenOn();
  StartWebView2();

  MSG msg;
  while (GetMessageW(&msg, nullptr, 0, 0)) {
    TranslateMessage(&msg);
    DispatchMessageW(&msg);
  }
  CoUninitialize();
  return 0;
}
