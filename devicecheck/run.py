import subprocess,time,re,os
os.makedirs("shots",exist_ok=True); P="io.github.sbxdev3d.cimaise.debug"
def sh(c): 
    r=subprocess.run("adb "+c,shell=True,capture_output=True,text=True); return r.stdout+r.stderr
def shot(n): time.sleep(2); subprocess.run(f"adb exec-out screencap -p > shots/{n}.png",shell=True)
def tap(t,last=False):
    for _ in range(4):
        sh("shell uiautomator dump /sdcard/u.xml"); x=sh("shell cat /sdcard/u.xml")
        m=re.findall(r'(?:text|content-desc)="%s"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%re.escape(t),x)
        if m:
            a,b,c,d=map(int,m[-1 if last else 0]); sh(f"shell input tap {(a+c)//2} {(b+d)//2}"); time.sleep(1.5); return
        time.sleep(1.5)
    print("NOT FOUND",t); shot("missing-"+t.replace(" ","_"))
print(sh("install -r app/build/outputs/apk/debug/app-debug.apk"))
sh("logcat -c"); sh(f"shell am start -W -n {P}/io.github.sbxdev3d.cimaise.MainActivity"); shot("01-permission")
sh("push devicecheck/music /sdcard/Music/"); print(sh("shell content call --uri content://media --method scan_volume --arg external_primary")); time.sleep(5)
sh(f"shell pm grant {P} android.permission.READ_MEDIA_AUDIO")
print(sh(f"shell am start -W -n {P}/io.github.sbxdev3d.cimaise.MainActivity")); time.sleep(4); shot("02-home-first")
tap("Albums",True); shot("03-albums"); tap("Recently added"); shot("04-albums-title")
tap("Afterimage"); shot("05-album"); tap("Play"); time.sleep(33); tap("Next track"); shot("06-playing")
tap("Playlist",True); shot("07-playlist"); tap("Bands",True); shot("08-bands"); tap("Halden Row"); shot("09-band")
tap("Low Tide Radio"); tap("Play"); time.sleep(34); tap("Next track"); time.sleep(1)
tap("Home",True); shot("10-home-stats")
sh("shell input keyevent HOME"); time.sleep(2); print("BACKGROUND:",[l.strip() for l in sh("shell dumpsys media_session").splitlines() if "state=PlaybackState" in l or "description=" in l][:4])
sh("shell cmd statusbar expand-notifications"); shot("11-notification"); sh("shell cmd statusbar collapse")
sh("shell input keyevent MEDIA_PAUSE"); time.sleep(1); print("PAUSED:",[l.strip() for l in sh("shell dumpsys media_session").splitlines() if "state=PlaybackState" in l][:2])
sh(f"shell am start -n {P}/io.github.sbxdev3d.cimaise.MainActivity"); time.sleep(2)
tap("Settings"); shot("12-settings"); tap("Dark"); shot("13-settings-dark"); tap("Back"); shot("14-home-dark")
l=sh("logcat -d"); open("shots/logcat.txt","w").write(l)
print("CRASHES:",[x for x in l.splitlines() if "FATAL EXCEPTION" in x or "ANR in" in x])
print("LAUNCH:",[x for x in l.splitlines() if "Displayed "+P in x])
i=l.find("FATAL EXCEPTION"); print(l[i-200:i+3000] if i>0 else "no crash")
