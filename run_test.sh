#!/bin/bash
t=$1; ok=0
xcodebuild test-without-building -project QuizHost.xcodeproj -scheme QuizHost -destination "id=$UDID" -derivedDataPath build \
  -parallel-testing-enabled NO -only-testing:QuizUITests/QuizTests/$t -resultBundlePath $t.xcresult > $t.log 2>&1 || ok=1
grep -E "ПРОВЕРКА|Test Case.*(passed|failed)" $t.log || tail -30 $t.log
xcrun xcresulttool export attachments --path $t.xcresult --output-path shots/$t > /dev/null || true
exit $ok
