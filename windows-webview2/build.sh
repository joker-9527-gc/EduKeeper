#!/bin/sh
# Cross-compile the WebView2 edition for Windows x64 with MinGW.
# Requires: g++-mingw-w64-x86-64 and the WebView2 SDK extracted under sdk/
# (headers in sdk/build/native/include, WebView2Loader.dll in
#  sdk/runtimes/win-x64/native).
set -e
cd "$(dirname "$0")"
x86_64-w64-mingw32-g++ -std=c++17 -O2 -mwindows -municode \
  -I shim -I sdk/build/native/include \
  main.cpp -o EduKeeper.exe \
  -lole32 -loleaut32 -lshlwapi -static-libgcc -static-libstdc++
mkdir -p dist/EduKeeper-WebView2-x64
cp EduKeeper.exe sdk/runtimes/win-x64/native/WebView2Loader.dll README.md \
  dist/EduKeeper-WebView2-x64/
cd dist && rm -f EduKeeper-WebView2-x64.zip && \
  zip -qr EduKeeper-WebView2-x64.zip EduKeeper-WebView2-x64
echo "Built dist/EduKeeper-WebView2-x64.zip"
