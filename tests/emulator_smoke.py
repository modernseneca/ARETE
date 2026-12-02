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

def node(name, root=None):
    for _ in range(1 if root is not None else 4):
        snapshot=root if root is not None else dump()
        for n in snapshot.iter('node'):
            if n.get('text')==name or n.get('content-desc')==name:
                return n
        time.sleep(.4)
    raise AssertionError(f'Native control not found: {name}')
def bounds(n):return tuple(map(int,re.findall(r'\d+',n.get('bounds',''))))
def tap(name):
    x,y,x2,y2=bounds(node(name));adb('shell','input','tap',str((x+x2)//2),str((y+y2)//2));time.sleep(.65)
def screenshot(name):
    with (OUT/(name+'.png')).open('wb') as f:sp.run(['adb','exec-out','screencap','-p'],stdout=f,check=True)
def require(name):node(name)
def launch():adb('shell','am','start','-W','-n',PKG+'/.MainActivity');time.sleep(1.7)
if not adb('get-serialno').strip().startswith('emulator-'):
    raise SystemExit('Use an isolated Android emulator. This test clears ARETĒ data.')
try:
    adb('shell','pm','clear',PKG);launch();require('0 / 4');require('Checked in');screenshot('01-today')
    original=bounds(node('0 / 4'));tap('Read philosophy, incomplete');require('1 / 4');assert bounds(node('1 / 4'))==original,'Orb height/position changed after check-in';time.sleep(2);assert bounds(node('1 / 4'))==original,'Orb layout moved over time';screenshot('02-habit-checked')
    tap('Practice');require('Daily commitments');screenshot('03-practice');tap('Today');require('1 / 4')
    adb('shell','am','force-stop',PKG);launch();require('1 / 4')
    tap('Create');tap('New task');r=dump();edit=next(n for n in r.iter('node') if n.get('class')=='android.widget.EditText');x,y,x2,y2=bounds(edit);adb('shell','input','tap',str((x+x2)//2),str((y+y2)//2));adb('shell','input','text','Review%schapter');time.sleep(.5);adb('shell','input','keyevent','4');time.sleep(.5);tap('Save');tap('Practice');tap('Tasks');require('Review chapter');screenshot('04-tasks')
    tap('Academy');tap('Lessons');tap('The sphere of control');tap('Mark lesson complete');require('FOUNDATION · COMPLETE');screenshot('05-lessons')
    tap('Mind');require('A clearer mind.');screenshot('06-mind')
    print('Native UI smoke checks passed')
finally:
    (OUT/'logcat.txt').write_text(adb('logcat','-d','-t','1200'),encoding='utf-8')
    try:screenshot('final')
    except Exception:pass
