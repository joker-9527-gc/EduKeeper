# 守课助手 — Windows 版（x64）

Android 版守课助手的 Windows 桌面移植版，逻辑与 Android v1.6 完全一致：
内置浏览器打开课程站，用户本人登录看课；注入脚本按文字找按钮，
视频播完点「任务完成」→ 弹窗出现后点「下一任务」，点完复查、按钮还在就再点
（任务完成最多 6 次、下一任务最多 8 次）；「学过了」平时不点，
只有重试到上限卡住时才点一次脱困，仍推不动就停手等用户。

## 用法（打包版）

1. 解压 `EduKeeper-win32-x64.zip`。
2. 双击文件夹里的 `EduKeeper.exe` 运行（免安装）。首次运行 Windows 可能弹 SmartScreen，选「更多信息」→「仍要运行」。
3. 在程序里登录课程站、打开一节课即可。登录状态保存在本机，重启不丢失。
4. 顶部可开关守课、看状态和诊断行；地址栏可改首页，改后会记住。

## 从源码运行 / 打包

需要 Node.js：

```
npm install
npm start          # 本地运行
npm run pack       # 打包 Windows x64 到 dist/EduKeeper-win32-x64/
```

`keeper.js` 是从 Android 版 `MainActivity.java` 的注入脚本自动提取的，
与安卓端共用同一套逻辑，不要单独手改。
