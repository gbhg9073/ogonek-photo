#!/bin/bash
# Один тест, до двух попыток: на медленном Mac сама iOS иногда не отвечает. Журналы обеих попыток сохраняются
t=$1; mkdir -p shots
for n in 1 2; do
  rm -rf /tmp/shots /tmp/quiz_exit; mkdir -p /tmp/shots shots/$n
  perl -e 'alarm shift; exec @ARGV' 1500 xcodebuild test-without-building -project QuizHost.xcodeproj -scheme QuizHost -destination "id=$UDID" -derivedDataPath build \
    -collect-test-diagnostics never -parallel-testing-enabled NO -only-testing:QuizUITests/QuizTests/$t > $t.$n.log 2>&1
  ok=$?
  grep -aE "ПРОВЕРКА|Test Case.*(passed|failed)|QuizTests.swift.*error" $t.$n.log > $t.$n.short.log || tail -30 $t.$n.log > $t.$n.short.log
  echo "попытка $n"; cat $t.$n.short.log; cp -R /tmp/shots/. shots/$n/
  [ $ok = 0 ] && break
done
exit $ok
