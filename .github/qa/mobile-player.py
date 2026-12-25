import pathlib, re, subprocess, time

PKG="com.myflixtown.mobile.qa"
OUT=pathlib.Path("qa/player")
OUT.mkdir(parents=True,exist_ok=True)
def adb(*args): return subprocess.check_output(["adb",*args],text=True)
def shell(*args): return adb("shell",*args)
def latest():
    logs=adb("logcat","-d","-s","FlixTownQA:I")
    (OUT/"logcat.txt").write_text(logs)
    rows=[line for line in logs.splitlines() if "player state=" in line]
    if not rows:return {}
    line=rows[-1]
    return {k:v for k,v in re.findall(r"(state|seekable|duration|root|touch|controls|pending|playing|elapsed)=([^ ]+)",line)}
def wait(predicate,label,timeout=45):
    deadline=time.monotonic()+timeout
    while time.monotonic()<deadline:
        state=latest()
        if state and predicate(state):print(label,state,flush=True);return state
        time.sleep(0.5)
    raise AssertionError(label+" timed out: "+str(latest()))
def center(rect):
    x,y,w,h=rect
    assert w>0 and h>0,rect
    return x+w//2,y+h//2
def tap(x,y):shell("input","tap",str(x),str(y))
def screenshot(name):
    with (OUT/(name+".png")).open("wb") as f:
        subprocess.check_call(["adb","exec-out","screencap","-p"],stdout=f)
def getrects(s):return [tuple(map(int,r.split(","))) for r in s["touch"].split(";")]
def at(rect,f):
    x,y,w,h=rect
    return x+round(w*f),y+h//2
def near(s,t):return abs(int(s["elapsed"])-t)<=3 and s["pending"]=="-1" and s["state"]=="3"
try:
    shell("wm","size","1080x2400")
    shell("wm","density","420")
    adb("install","-r","app/build/outputs/apk/qa/app-qa.apk")
    shell("run-as",PKG,"mkdir","-p","files")
    with open("/tmp/flix-seek-test.mp4","rb") as f:
        subprocess.run(["adb","shell","-T",f"run-as {PKG} sh -c 'cat > files/seek-test.mp4'"],stdin=f,check=True)
    shell("run-as",PKG,"ls","-l","files/seek-test.mp4")
    adb("logcat","-c")
    shell("am","start","-W","-n",PKG+"/com.flixtown.tv.PlayerActivity","--es","url",f"file:///data/user/0/{PKG}/files/seek-test.mp4","--es","title","Touch-seek-fixture")
    ready=wait(lambda s:s["seekable"]=="true" and s["state"]=="3" and int(s["duration"])>=119 and s["playing"]=="true","Local video ready")
    tap(*center(tuple(map(int,ready["root"].split(",")))))
    shown=wait(lambda s:s["controls"]=="true" and s["touch"]!="-","Controls visible")
    bar,rewind,play,forward=getrects(shown)
    tap(*center(play))
    paused=wait(lambda s:s["playing"]=="false" and s["state"]=="3","Pause by touch")
    start=int(paused["elapsed"])
    tap(*center(forward))
    wait(lambda s:near(s,start+10) and s["playing"]=="false","Forward 10 seconds")
    tap(*center(rewind))
    wait(lambda s:near(s,start) and s["playing"]=="false","Rewind 10 seconds")
    tap(*at(bar,.5))
    wait(lambda s:near(s,60) and s["playing"]=="false","Tap to middle")
    screenshot("tap-seek")
    # Drag for longer than the overlay timeout: it must stay visible and commit only at release.
    x1,y1=at(bar,.5);x2,y2=at(bar,.75)
    shell("input","swipe",str(x1),str(y1),str(x2),str(y2),"6500")
    wait(lambda s:near(s,90) and s["controls"]=="true" and s["playing"]=="false","Long touch scrub")
    screenshot("drag-seek")
    tap(*center(play))
    wait(lambda s:s["playing"]=="true" and int(s["elapsed"])>=88,"Resume after seeking")
    print("PASS: forward, rewind, tap-to-seek, long drag, pause and resume")
finally:
    latest()
