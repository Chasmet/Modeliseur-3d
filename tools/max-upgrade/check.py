"""Fresh test AVD only. Nothing here interacts with a user's device or account."""
import time,subprocess,re,xml.etree.ElementTree as ET,traceback
pkg='com.chasmet.modeliseur3d'
def adb(*args):
    return subprocess.check_output(['adb',*args],text=True,timeout=240 if args[0]=='install' else 36).strip()
def shell(*args):return adb('shell',*args)
def wake():
    shell('input','keyevent','KEYCODE_WAKEUP')
    shell('wm','dismiss-keyguard')
    shell('svc','power','stayon','true')
    shell('cmd','statusbar','collapse')
def screen(resource='',title=''):
    nodes=[]
    for i in range(6):
        time.sleep(1)
        try:
            shell('uiautomator','dump','/sdcard/max-test.xml')
            nodes=list(ET.fromstring(shell('cat','/sdcard/max-test.xml')).iter('node'))
            for n in nodes:
                if n.get('package')==pkg and ((resource and n.get('resource-id')==pkg+':id/'+resource) or (title and title in n.get('text',''))):
                    print("control",resource or title,n.get('checked'))
                    return n
            if not any(n.get('package')==pkg for n in nodes):
                print("overlay",[(n.get('package'),n.get('resource-id'),n.get('text')) for n in nodes[:15]])
                wake()
                if any(n.get('resource-id')=='android:id/aerr_wait' for n in nodes):
                    tap(next(n for n in nodes if n.get('resource-id')=='android:id/aerr_wait'))
                elif any(n.get('package') in ['com.android.permissioncontroller','com.google.android.permissioncontroller'] for n in nodes):
                    shell('input','keyevent','BACK')
                elif i==2:
                    shell('input','keyevent','82')
                    shell('am','start','-W','-n',pkg+'/.StudioHubActivity')
            elif resource=="sf3d_quality_detailed" and i in (1,3):shell("input","swipe","570","1770","570","1020","500")
        except (ET.ParseError,subprocess.SubprocessError) as e:print(e)
    print([(n.get('resource-id'),n.get('text')) for n in nodes if n.get('package')==pkg])
    raise RuntimeError('missing control '+resource+title)
def tap(n):
    x,y,a,b=map(int,re.findall('[0-9]+',n.get('bounds')))
    shell('input','tap',str((x+a)//2),str((y+b)//2))
    time.sleep(.65)
def start():
    wake()
    result=shell('am','start','-W','-n',pkg+'/.StudioHubActivity')
    print(result)
    assert 'Status: ok' in result
    tap(screen('hubCreate'))
    tap(screen('sf3dButton'))
    return screen(title='Détourage IA')
def check(code):
    metadata=shell('dumpsys','package',pkg)
    assert 'versionCode='+str(code)+' ' in metadata
    return re.search(r'firstInstallTime=([^\n]+)',metadata)[1].strip()
wake()
print(adb('install','--no-incremental','base.apk'))
install=check(111)
done=False
try:
    node=start()
    assert node.get('checked')=='true'
    tap(node)
    assert screen(title='Détourage IA').get('checked')=='false'
    time.sleep(1)
    done=True
    print('111 opened and selection persisted')
except Exception:traceback.print_exc()
shell('am','force-stop',pkg)
wake()
print(adb('install','--no-incremental','-r','Modeliseur-3D-6.38.8.apk'))
assert check(112)==install
print('112 installed in place from 111, install time retained')
node=start()
assert done and node.get('checked')=='false'
print('112 opened, no uninstall, preserved cutout setting')
tap(screen('sf3d_quality_detailed'))
assert screen('sf3d_quality_detailed').get('checked')=='true'
shell('am','force-stop',pkg)
start()
assert screen('sf3d_quality_detailed').get('checked')=='true'
assert pkg not in adb('logcat','-d','-b','crash')
print('112 persisted detailed Max quality after process restart')
