#!/bin/bash
# Ayudante para probar la app en el POCO F8 Pro por ADB (solo ese dispositivo).
#   tools/phone.sh shot NOMBRE        captura en android/build/shots/NOMBRE.png
#   tools/phone.sh tap "Texto"        toca el elemento visible con ese texto (o content-desc)
#   tools/phone.sh back | swipeup | home
set -e
D="${POCO:-$(adb mdns services 2>/dev/null | awk '/adb-7490535-Hw6kwY/ && /_adb-tls-connect/ {print $3; exit}')}"
D="${D:-10.0.0.156:36705}"
adb connect "$D" >/dev/null 2>&1 || true
[ "$(adb -s "$D" shell getprop ro.product.model | tr -d '\r')" = "2510DPC44G" ] || { echo "El dispositivo $D no es el POCO F8 Pro" >&2; exit 1; }
S="$(cd "$(dirname "$0")/.." && pwd)/android/build/shots"; mkdir -p "$S"
case "$1" in
  shot) adb -s "$D" exec-out screencap -p > "$S/$2.png"; echo "$S/$2.png" ;;
  tap)
    adb -s "$D" shell uiautomator dump /sdcard/ui.xml >/dev/null
    B=$(adb -s "$D" shell cat /sdcard/ui.xml | python3 -c "
import re,sys
x=sys.stdin.read(); t=sys.argv[1]
for m in re.finditer(r'<node [^>]*>', x):
    n=m.group(0)
    if f'text=\"{t}\"' in n or f'content-desc=\"{t}\"' in n:
        b=re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"', n).groups(); b=list(map(int,b))
        print((b[0]+b[2])//2, (b[1]+b[3])//2); break
" "$2")
    [ -n "$B" ] || { echo "No encontré «$2»" >&2; exit 1; }
    # HyperOS a veces descarta el primer toque inyectado tras un rato sin actividad:
    # un toque previo en la esquina de la barra de estado (inofensivo) lo evita.
    adb -s "$D" shell "input tap 2 2; sleep 0.25; input tap $B"; echo "tap $2 @ $B" ;;
  xy) adb -s "$D" shell "input tap 2 2; sleep 0.25; input tap $2 $3" ;;
  back) adb -s "$D" shell input keyevent KEYCODE_BACK ;;
  swipeup) adb -s "$D" shell input swipe 578 1900 578 700 350 ;;
  home) adb -s "$D" shell am start -S -n app.lectorvoz/.MainActivity >/dev/null ;;
  *) adb -s "$D" "$@" ;;
esac
