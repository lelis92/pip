#!/usr/bin/env bash
# Photographs every settings page, sheet and option group through the debug Showcase, scrolling long pages,
# and keeps each screen's accessibility tree for word counts and TalkBack order.
#   SERIAL=emulator-5600 OUT=shots/after HUES="0 6 4" SCALES="1.0 1.3" android/tools/calm-shots.sh
# PAGES is a list of page[:state[:service]] items; the defaults below are the redesigned pages.
set -u
SERIAL=${SERIAL:-emulator-5600}; OUT=${OUT:?set OUT}; HUES=${HUES:-"0 6"}; SCALES=${SCALES:-"1.0 1.3"}
PAGES=${PAGES:-"bar menu PIP NOTICES CAN CAN:connected CAN:lost THINGS THINK CHARACTER FIRST LOOK BACKGROUND REACH BELLS:data KEPT MADE HANDS SERVICE::gmail SERVICE:connected:gmail SERVICE:lost:gmail SERVICE::gcal COMPUTER UPDATES grids icons sheet-connect sheet-info sheet-ability"}
A="${ADB:-$HOME/Android/Sdk/platform-tools/adb} -s $SERIAL"; mkdir -p "$OUT"
same() { python3 -I - "$1" "$2" <<'EOF'
import sys
from PIL import Image, ImageChops
a, b = (Image.open(p).convert("L").crop((0, 300, 1080, 2200)) for p in sys.argv[1:3])
sys.exit(0 if ImageChops.difference(a, b).getbbox() is None else 1)
EOF
}
for h in $HUES; do for sc in $SCALES; do for item in $PAGES; do
  IFS=: read -r page state service <<<"$item"; name="${page}${state:+-$state}${service:+-$service}_h${h}_s${sc}"
  extra=(--es page "$page" --ei hue "$h" --ef scale "$sc"); [ -n "$state" ] && extra+=(--es state "$state"); [ -n "$service" ] && extra+=(--es service "$service")
  $A shell am start -S -W -n com.arbos.pip/.Showcase "${extra[@]}" </dev/null >/dev/null; sleep 3
  for n in 1 2 3 4 5; do f="$OUT/${name}_$n.png"
    $A exec-out screencap -p >"$f" </dev/null
    $A shell uiautomator dump /sdcard/ui.xml </dev/null >/dev/null 2>&1 && $A exec-out cat /sdcard/ui.xml >"$OUT/${name}_$n.xml" </dev/null
    if [ "$n" -gt 1 ] && same "$f" "$OUT/${name}_$((n-1)).png"; then rm -f "$f" "$OUT/${name}_$n.xml"; break; fi
    $A shell input swipe 540 1900 540 900 500 </dev/null; sleep 1.0
  done; echo "$name"
done; done; done
