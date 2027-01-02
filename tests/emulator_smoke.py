#!/usr/bin/env python3
"""Native Android UI regression checks. Runs with adb on an isolated emulator."""
import subprocess as sp, time, pathlib, re, xml.etree.ElementTree as ET
PKG='org.arete.discipline'
OUT=pathlib.Path('emulator-results');OUT.mkdir(exist_ok=True)
def adb(*args):return sp.check_output(['adb',*args],stderr=sp.STDOUT).decode('utf-8','replace')
def dump():
    destination='/sdcard/arete-window.xml'
    for _ in range(5):
        try:
            result=adb('shell','uiautomator','dump',destination)
            if 'dumped to:' in result and destination in result and 'ERROR:' not in result:
                return ET.fromstring(adb('shell','cat',destination))
        except (ET.ParseError, sp.CalledProcessError):
            pass
        time.sleep(.6)
    raise RuntimeError('Could not obtain a fresh Android UI hierarchy')

def dismiss_launcher_dialog(snapshot):
    nodes=list(snapshot.iter('node'))
    if not any(n.get('package')=='android' and n.get('text')=="Pixel Launcher isn't responding" for n in nodes):
        return False
    close=next((n for n in nodes if n.get('resource-id')=='android:id/aerr_close'),None)
    if close is None:
        return False
    touch(close)
    print('Closed the isolated emulator Pixel Launcher dialog',flush=True)
    return True

def find_node(name, snapshot):
    # The profile name and a recap can have the same label as a dock tab.
    if name in ('Today', 'Plan', 'You'):
        tab=next((n for n in snapshot.iter('node') if n.get('content-desc')==name and n.get('clickable')=='true'),None)
        if tab is not None:
            return tab
    return next((n for n in snapshot.iter('node')
                 if n.get('text')==name or n.get('content-desc')==name), None)

def node(name, root=None):
    for _ in range(1 if root is not None else 6):
        snapshot=root if root is not None else dump()
        if root is None and dismiss_launcher_dialog(snapshot):
            continue
        match=find_node(name,snapshot)
        if match is not None:
            return match
        time.sleep(.4)
    raise AssertionError(f'Native control not found: {name}')
def bounds(n):return tuple(map(int,re.findall(r'\d+',n.get('bounds',''))))
def touch(control):
    x,y,x2,y2=bounds(control)
    adb('shell','input','tap',str((x+x2)//2),str((y+y2)//2))
    time.sleep(.65)

def tap(name):
    touch(node(name))

def task_title_field():
    return next(n for n in dump().iter('node') if n.get('class')=='android.widget.EditText')

def enter_task_title(title):
    touch(task_title_field())
    for _ in range(3):
        adb('shell','input','text',title.replace(' ','%s'))
        time.sleep(.6)
        actual=task_title_field().get('text','')
        if actual==title:
            # Hardware-keyboard emulators can leave the IME hidden. Back would
            # then dismiss the form itself and lose the new entry.
            if 'mInputShown=true' in adb('shell','dumpsys','input_method'):
                adb('shell','input','keyevent','4')
                time.sleep(.4)
            return
        adb('shell','input','keycombination','KEYCODE_CTRL_LEFT','KEYCODE_A')
        adb('shell','input','keyevent','KEYCODE_DEL')
    raise AssertionError(f'Expected {title!r} in task field, got {actual!r}')
def screenshot(name):
    with (OUT/(name+'.png')).open('wb') as f:sp.run(['adb','exec-out','screencap','-p'],stdout=f,check=True)
def require(name):node(name)
def scroll_toward_bottom(go_down):
    w,h=map(int,re.findall(r'(\d+)x(\d+)',adb('shell','wm','size'))[-1])
    start,end=(.78,.34) if go_down else (.34,.78)
    adb('shell','input','swipe',str(int(w*.2)),str(int(h*start)),str(int(w*.2)),str(int(h*end)),'300')

def reveal(name, go_down=True):
    for direction in (go_down, not go_down):
        for _ in range(5):
            snapshot=dump()
            match=find_node(name,snapshot)
            if match is not None:
                # Android exposes content beneath the floating dock. Scroll it
                # clear before tapping, including newly expanded Plan rows.
                dock=find_node('Add',snapshot)
                if dock is None or find_node('You',snapshot) is None or bounds(match)[3] <= bounds(dock)[1]:
                    return match
                scroll_toward_bottom(True)
            else:
                scroll_toward_bottom(direction)
    return node(name)

def welcome_if_needed():
    deadline=time.monotonic()+45
    while time.monotonic()<deadline:
        snapshot=dump()
        if dismiss_launcher_dialog(snapshot):
            continue
        if find_node('Add',snapshot) is not None:
            return
        start=find_node('Start',snapshot)
        if start is not None:
            require('Aretē')
            require('A day well lived.')
            tap('Hear from Aura')
            require('Meet Aura')
            tap('Done')
            tap('Start')
            require('Let’s make it yours')
            enter_task_title('Ari')
            tap('Next')
            require('A day well lived.')
            touch(reveal('Continue on this device'))
            return
        time.sleep(.4)
    raise AssertionError('Aretē did not show the Start or Add control after launch')

def launch():
    adb('shell','am','start','-W','-n',PKG+'/.CalendarActivity')
    welcome_if_needed()
    require('Add')
    require('Call Aura')
    require('Plan')
    require('You')

def check_planner():
    screenshot('00-today')
    tap('Add')
    menu=dump()
    for action in ('Task','Event','Habit'):
        node(action,root=menu)
    screenshot('00-add')
    adb('shell','input','keyevent','4')
    tap('Plan')
    rows=('Important','To-do','Calendar','Habits','Meetings','Aura')
    overview=dump()
    for detail in ('New task','Add a task','Show month','New habit','Create a habit'):
        assert find_node(detail,overview) is None, f'Unexpected expanded Plan control: {detail}'
    screenshot('00-plan')
    for row in rows:
        if find_node(row,overview) is None:
            reveal(row)
    touch(reveal('Calendar',go_down=False))
    touch(reveal('Show month'))
    touch(reveal('Show week'))
    touch(reveal('Show day brief'))
    reveal('Day brief')
    screenshot('00-calendar')
    tap('You')
    reveal('This week')
    screenshot('00-you')
    touch(reveal('My habits',go_down=False))
    reveal('Great days start with small rituals')
    screenshot('00-habits-empty')
    touch(reveal('Create a habit'))
    enter_task_title('Read philosophy')
    tap('Save habit')
    reveal('Check in Read philosophy')
    screenshot('00-habits')

def open_previous():
    tap('You')
    touch(reveal('Settings'))
    touch(reveal('More'))
    touch(reveal('Open previous Aretē'))
    time.sleep(.8)
if not adb('get-serialno').strip().startswith('emulator-'):
    raise SystemExit('Use an isolated Android emulator. This test clears Aretē data.')
try:
    adb('shell','pm','clear',PKG)
    launch()
    check_planner()
    open_previous()
    require('Checked in')
    screenshot('01-today')
    original=bounds(node('0 / 1'))
    tap('Read philosophy, incomplete')
    assert bounds(node('1 / 1'))==original,'Orb height/position changed after check-in'
    time.sleep(2)
    assert bounds(node('1 / 1'))==original,'Orb layout moved over time'
    screenshot('02-habit-checked')
    tap('Practice');require('Daily commitments');screenshot('03-practice');tap('Today');require('1 / 1')
    adb('shell','am','force-stop',PKG)
    launch()
    open_previous()
    require('1 / 1')
    tap('Create')
    tap('New task')
    enter_task_title('Review chapter')
    tap('Save')
    tap('Practice')
    tap('Tasks')
    require('Review chapter')
    screenshot('04-tasks')
    tap('Academy');tap('Lessons');tap('The sphere of control');tap('Mark lesson complete');require('FOUNDATION · COMPLETE');screenshot('05-lessons')
    tap('Mind');require('A clearer mind.');screenshot('06-mind')
    print('Native UI smoke checks passed')
finally:
    (OUT/'logcat.txt').write_text(adb('logcat','-d','-t','1200'),encoding='utf-8')
    try:screenshot('final')
    except Exception:pass
