#!/bin/bash
# Готовый XcodeGen вместо долгой сборки через brew. Версия и контрольная сумма закреплены.
set -euo pipefail
cd "$RUNNER_TEMP"
curl -fsSL --retry 5 -o xcodegen.zip https://github.com/yonaskolb/XcodeGen/releases/download/2.49.1/xcodegen.zip
echo "85a9fc411a8d0c1679093b9cd56f6cc4d6b360758eb8a0819cc730e10730f63b  xcodegen.zip" | shasum -a 256 -c -
unzip -q xcodegen.zip
echo "$RUNNER_TEMP/xcodegen/bin" >> "$GITHUB_PATH"
