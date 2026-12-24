#!/bin/bash
# Один тест; через 30 минут обрывается сам, журнал и снимки остаются
t=$1; mkdir -p shots /tmp/shots
perl -e 'alarm shift; exec @ARGV' 1800 xcodebuild test-without-building -project QuizHost.xcodeproj -scheme QuizHost -destination "id=$UDID" -derivedDataPath build \
  -parallel-testing-enabled NO -only-testing:QuizUITests/QuizTests/$t > $t.log 2>&1
ok=$?
grep -aE "ПРОВЕРКА|Test Case.*(passed|failed)" $t.log > $t.short.log || tail -30 $t.log > $t.short.log
cat $t.short.log
grep -aE "СБОЙ|СПОСОБЫ|----|passed|failed" $t.short.log | cut -c1-400 | head -9 | sed "s/^/::notice title=$t::/"
cp -R /tmp/shots/. shots/
exit $ok
