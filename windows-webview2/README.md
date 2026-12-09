# 守课助手 — Windows WebView2 版（x64，轻量）

守课助手的 Windows 轻量版：借用 Windows 11 系统自带的 WebView2 运行时
（Edge 内核）显示课程页面，不再自带浏览器引擎，所以体积只有几百 KB。
逻辑与 Android v1.6 / Electron 版完全一致（共用同一份注入脚本 keeper.js）：
用户本人登录看课，视频播完自动点「任务完成」→「下一任务」，点完复查、
按钮还在就再点（任务完成最多 6 次、下一任务最多 8 次）；「学过了」只有
卡住时才点一次脱困，仍推不动就停手等用户。

## 用法

1. 解压 `EduKeeper-WebView2-x64.zip`。
2. 保持 `EduKeeper.exe` 和 `WebView2Loader.dll` 在同一文件夹，双击 exe 运行。
3. 在程序里登录课程站、打开一节课即可。登录状态保存在程序旁的
   `EduKeeperData` 文件夹，重启不丢失。
4. 顶部可开关守课、看状态和诊断行；地址栏可改首页，改后会记住
   （保存在同文件夹的 keeper-config.txt）。
5. 若提示缺少 WebView2 运行时：Windows 11 默认自带；实在缺失时安装
   Microsoft Edge，或下载 Microsoft Edge WebView2 Runtime 即可。

## 从源码构建

在 Linux 上交叉编译（或在装有 MinGW 的环境）：

```
# 1) 从 NuGet 下载 WebView2 SDK，只取头文件和 x64 的 WebView2Loader.dll
curl -L -o wv2.nupkg https://www.nuget.org/api/v2/package/Microsoft.Web.WebView2/1.0.2792.45
unzip wv2.nupkg "build/native/include/*" "runtimes/win-x64/native/*" -d sdk

# 2) 编译
./build.sh
```

`keeper_js.h` 由 Electron 版的 `keeper.js` 自动生成（同一份逻辑），不要单独手改。
