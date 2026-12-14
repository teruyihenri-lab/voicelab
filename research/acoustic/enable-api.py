"""Operate only the documented visible settings of a fresh test installation.
Do not edit app preferences or print the local API token."""
import json, os, sys, time
from pathlib import Path
import pyatspi

control=Path(os.environ['XDG_DATA_HOME'])/'io.voicechange.desktop'/'control.json'

def flags():
    try:
        c=json.loads(control.read_text())
        return c.get('enabled') is True,c.get('audio') is True
    except (OSError,ValueError):
        return False,False

def walk(node,depth=0):
    if depth>16:return
    yield node
    try:
        for i in range(min(node.childCount,300)):
            child=node.getChildAtIndex(i)
            if child is not None:yield from walk(child,depth+1)
    except Exception: return

def find(label):
    matches=[]
    for node in walk(pyatspi.Registry.getDesktop(0)):
        try:
            if node.name.strip().casefold()!=label.casefold():continue
            if node.getRoleName() not in ('push button','toggle button','check box','switch','page tab','menu item','radio button'):continue
            if not node.getState().contains(pyatspi.STATE_SHOWING):continue
            action=node.queryAction()
            for i in range(action.nActions):
                if action.getName(i).casefold() in ('click','press','activate','toggle','check'):
                    matches.append((node,action,i));break
        except Exception:continue
    return matches

def click(label,seconds=15):
    until=time.monotonic()+seconds
    while time.monotonic()<until:
        items=find(label)
        if len(items)==1:
            node,action,i=items[0]
            if not action.doAction(i):raise RuntimeError('UI action refused: '+label)
            time.sleep(1)
            return
        if len(items)>1:raise RuntimeError('Ambiguous UI control: '+label)
        time.sleep(.5)
    raise RuntimeError('Documented visible control not accessible: '+label)

def wait_flag(index):
    until=time.monotonic()+10
    while time.monotonic()<until:
        if flags()[index]:return
        time.sleep(.25)
    raise RuntimeError('Settings did not enable the documented API')

try:
    if flags()!=(True,True):
        click('Settings',30)
        click('Other apps')
        if not flags()[0]:
            click('Allow other apps to control VoiceChange');wait_flag(0)
        if not flags()[1]:
            click('Use voices on their own audio');wait_flag(1)
    print('Documented local control and audio enabled')
except Exception as e:
    # Exceptions here contain only our controlled UI labels, not tokens.
    print('UI activation blocked:',str(e) if isinstance(e,RuntimeError) else type(e).__name__)
    sys.exit(1)
