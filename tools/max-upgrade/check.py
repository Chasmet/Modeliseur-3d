"""Fresh AVD only. Nothing here interacts with a user's device or account."""
import time,subprocess,re,xml.etree.ElementTree as ET
pkg='com.chasmet.modeliseur3d'
def adb(*args):
    return subprocess.check_output(['adb',*args],text=True,timeout=210 if args[0]=='install' else 24).strip()
def shell(*args):return adb('shell',*args)
def screen(resource='',title=''):
    nodes=[]
    for i in range(5):
        time.sleep(1.3)
        try:
            shell('uiautomator','dump','/sdcard/max-test.xml')
            nodes=list(ET.fromstring(shell('cat','/sdcard/max-test.xml')).iter('node'))
            for n in nodes:
                if n.get('package')==pkg and ((resource and n.get('resource-id')==pkg+':id/'+resource) or (title and title==n.get('text'))):
                    return n
            if resource=="sf3d_quality_detailed" and i==1: shell("input","swipe","570","1770","570","1020","500")
        except (ET.ParseError,subprocess.SubprocessError):continue
    print([(n.get('resource-id'),n.get('text')) for n in nodes if n.get('package')==pkg])
    raise RuntimeError('missing control '+resource+title)
def tap(n):
    x,y,a,b=map(int,re.findall('[0-9]+',n.get('bounds')))
    shell('input','tap',str((x+a)//2),str((y+b)//2))
    time.sleep(.65)
def start():
    print(shell('am','start','-W','-n',pkg+'/.StudioHubActivity'))
    tap(screen('hubCreate'))
    tap(screen('sf3dButton'))
    return screen(title='Détourage IA')
def check(code):
    metadata=shell('dumpsys','package',pkg)
    assert 'versionCode='+str(code)+' ' in metadata
    return re.search(r'firstInstallTime=([^\n]+)',metadata)[1].strip()
print(adb('install','--no-incremental','base.apk'))
install=check(111)
node=start()
assert node.get('checked')=='true'
tap(node)
assert screen(title='Détourage IA').get('checked')=='false'
time.sleep(1)
shell('am','force-stop',pkg)
print('111 opened and selection persisted')
print(adb('install','--no-incremental','-r','Modeliseur-3D-6.38.8.apk'))
assert check(112)==install
assert start().get('checked')=='false'
print('112 opened, no uninstall, preserved cutout setting')
tap(screen('sf3d_quality_detailed'))
assert screen('sf3d_quality_detailed').get('checked')=='true'
shell('am','force-stop',pkg)
start()
assert screen('sf3d_quality_detailed').get('checked')=='true'
assert pkg not in adb('logcat','-d','-b','crash')
print('112 persisted detailed Max quality after process restart')
