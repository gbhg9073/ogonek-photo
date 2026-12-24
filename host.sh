#!/bin/bash
# Выполняет просьбы теста: открыть или перезапустить Safari
while true; do
  if [ -f /tmp/quiz_cmd ]; then
    read -r c f < <(cat /tmp/quiz_cmd; echo); date; echo "$c $f"
    [ "$c" = restart ] && { xcrun simctl terminate "$UDID" com.apple.mobilesafari; sleep 5; }
    rm -f /tmp/quiz_probe.json
    for n in 1 2 3; do xcrun simctl openurl "$UDID" "http://localhost:8123/$f.html" && break; sleep 5; done
    rm -f /tmp/quiz_cmd; date
  fi
  sleep 1
done
