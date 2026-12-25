import subprocess, time, re, xml.etree.ElementTree as ET
PKG="com.myflixtown.mobile.qa"
def adb(*args): return subprocess.check_output(["adb",*args],text=True)
def shell(*args): return adb("shell",*args)
def dump():
    shell("uiautomator","dump","/sdcard/mobile-browse.xml")
    return ET.fromstring(shell("cat","/sdcard/mobile-browse.xml"))
def find(pred,timeout=65):
    until=time.monotonic()+timeout
    while time.monotonic()<until:
        try:
            root=dump()
            for n in root.iter("node"):
                if pred(n): return n
        except Exception: pass
        time.sleep(1)
    raise AssertionError("Expected screen element did not appear")
def tap(n):
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds","")))
    shell("input","tap",str((x1+x2)//2),str((y1+y2)//2))
def named(label):
    return find(lambda n:n.get("content-desc")==label or n.get("text")==label)
def resource(label):
    return find(lambda n:n.get("resource-id","").endswith("/"+label))
def shot(name):
    with open("qa/mobile/"+name+".png","wb") as f:
        subprocess.check_call(["adb","exec-out","screencap","-p"],stdout=f)
def cards():
    grid=find(lambda n:n.get("content-desc")=="Title grid")
    return [n.get("content-desc") for n in grid.iter("node") if n.get("clickable")=="true" and n.get("content-desc") and n.get("content-desc")!="Title grid"]
def swipe(up=True):
    shell("input","swipe","540","1780" if up else "650","540","650" if up else "1780","550")
    time.sleep(1.5)
adb("install","-r","app/build/outputs/apk/qa/app-qa.apk")
shell("am","start","-W","-n",PKG+"/com.flixtown.tv.LoginActivity","--ez","demo_reset","true","--ez","demo_hold_qr","true")
tap(resource("username"));shell("input","text","0048213977")
tap(resource("password"));shell("input","text","0000731946205518")
shell("input","keyevent","4")
tap(resource("sign_in"))
# Profile choice precedes Home for new accounts.
root=find(lambda n:n.get("content-desc")=="Movies" or "current profile" in n.get("content-desc",""),90)
if "current profile" in root.get("content-desc",""):
    tap(root)
named("Movies");named("TV Shows");named("Settings")
until=time.monotonic()+90
first=[]
while time.monotonic()<until:
    first=cards()
    if len(first)>=2: break
    time.sleep(1)
assert len(first)>=2, "Demo posters did not load"
shot("movies-before-scroll")
swipe();second=cards()
assert second and second!=first, "Movies did not scroll"
shot("movies-after-scroll")
time.sleep(2)
assert cards()==second,"Movies jumped without input"
swipe(False);third=cards()
assert third!=second,"Reverse scrolling did not work"
tap(named("TV Shows"))
until=time.monotonic()+35
shows=[]
while time.monotonic()<until:
    shows=cards()
    if shows and shows!=first and shows!=second:break
    time.sleep(1)
assert shows and shows!=first and shows!=second,"TV show tab did not load"
swipe();assert cards()!=shows,"TV Shows did not scroll"
shot("shows-after-scroll")
tap(named("Settings"));named("Settings list");shot("settings")
before=dump();swipe();after=dump()
assert ET.tostring(before)!=ET.tostring(after),"Settings did not scroll"
tap(named("Movies"));assert cards(),"Movies did not return"
print("PASS: three bottom tabs, movie/series touch scrolling, no idle jump, settings scrolling, tab return")
