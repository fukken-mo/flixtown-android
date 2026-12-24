#!/usr/bin/env bash
set -euo pipefail
PKG=com.myflixtown.mobile
mkdir -p qa/mobile
adb shell wm size 1080x2400
adb shell wm density 420
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n "$PKG/com.flixtown.tv.LoginActivity"
sleep 8
adb shell uiautomator dump /sdcard/login.xml
adb pull /sdcard/login.xml /tmp/login.xml
adb exec-out screencap -p > qa/mobile/blank-login.png
python3 - <<'PY'
import xml.etree.ElementTree as ET
import re,subprocess
r=ET.parse('/tmp/login.xml')
nodes=list(r.iter('node'))
for field in ('username','password'):
 n=next((n for n in nodes if n.get('resource-id','').endswith('/'+field)),None)
 assert n is not None, f'{field} is not visible'
 if field=='username':
  x,y,x2,y2=map(int,re.findall(r'\d+',n.get('bounds','')))
  assert 0<=x<x2<=1080 and 0<=y<y2<=2400, f'Bad touch bounds: {n.attrib}'
  subprocess.check_call(['adb','shell','input','tap',str((x+x2)//2),str((y+y2)//2)])
PY
adb shell input text 123456
sleep 2
adb shell uiautomator dump /sdcard/typed.xml
adb pull /sdcard/typed.xml /tmp/typed.xml
grep -q '123456' /tmp/typed.xml
adb shell input keyevent 4
adb exec-out screencap -p > qa/mobile/touch-input.png
adb shell dumpsys activity activities | grep -F "$PKG"
adb shell pm clear "$PKG"
echo "PASS: APK installed, portrait sign-in displayed, touch field accepted keyboard input"
