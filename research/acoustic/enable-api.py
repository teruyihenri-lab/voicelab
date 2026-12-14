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
    if depth>28:return
    yield node
    try:
        for i in range(min(node.childCount,300)):
            child=node.getChildAtIndex(i)
            if child is not None:yield from walk(child,depth+1)
    except Exception: return

def normalize(text):
    return ' '.join((text or '').split()).casefold().rstrip(':')

def visible(node):
    try:
        return node.getState().contains(pyatspi.STATE_SHOWING)
    except Exception:
        return False

def labels(node):
    values=[node.name]
    try:
        t=node.queryText()
        if 0<t.characterCount<=180:
            values.append(t.getText(0,t.characterCount))
    except Exception:
        pass
    return {normalize(v) for v in values if v}

def action_for(node):
    try:
        a=node.queryAction()
        for i in range(a.nActions):
            if a.getName(i).casefold() in ('click','press','activate','toggle','check','jump','select'):
                return (node,a,i)
    except Exception:
        pass
    return None

def find(label):
    matches=[]
    points=[]
    for node in walk(pyatspi.Registry.getDesktop(0)):
        try:
            if not visible(node) or normalize(label) not in labels(node):continue
            # WebView tabs often expose a static text child of an actionable parent.
            current=node
            for _ in range(4):
                if current is None or not visible(current):break
                action=action_for(current)
                if action:
                    if not any(x[0]==action[0] for x in matches):matches.append(action)
                    break
                if current.getRoleName() in ('frame','document web','application','desktop frame','dialog'):break
                current=current.parent
            # Fallback to the center of the actual visible matching label, never guessed coordinates.
            if not action_for(node):
                try:
                    e=node.queryComponent().getExtents(pyatspi.DESKTOP_COORDS)
                    if e.width>0 and e.height>0 and e.x>=0 and e.y>=0 and e.width<=800 and e.height<=200:
                        point=(e.x+e.width//2,e.y+e.height//2)
                        if point not in points:points.append(point)
                except Exception:
                    pass
        except Exception:
            continue
    return matches,points

def diagnostics():
    # Report only predefined navigation words and roles. Never emit arbitrary UI text or credentials.
    words=('settings','other apps','general','audio','advanced','integrations','developer','control','about','appearance','account','voice')
    found=set()
    for node in walk(pyatspi.Registry.getDesktop(0)):
        try:
            if not visible(node):continue
            for label in labels(node):
                for w in words:
                    if label==w or label.startswith(w+' '):
                        found.add((w,node.getRoleName(),bool(action_for(node))))
        except Exception:
            pass
    print('Visible navigation diagnostics:', sorted(found))

def click(label,seconds=35):
    until=time.monotonic()+seconds
    while time.monotonic()<until:
        items,points=find(label)
        if len(items)==1:
            node,action,i=items[0]
            if not action.doAction(i):raise RuntimeError('UI action refused: '+label)
            time.sleep(2)
            return
        if not items and len(points)==1:
            x,y=points[0]
            pyatspi.Registry.generateMouseEvent(x,y,'b1c')
            time.sleep(2)
            return
        if len(items)>1 or (not items and len(points)>1):
            # Identically labelled nested nodes may settle after the page loads.
            time.sleep(1)
            continue
        time.sleep(.5)
    diagnostics()
    raise RuntimeError('Documented visible control missing or ambiguous: '+label)

def wait_flag(index):
    until=time.monotonic()+10
    while time.monotonic()<until:
        if flags()[index]:return
        time.sleep(.25)
    raise RuntimeError('Settings did not enable the documented API')

try:
    if flags()!=(True,True):
        if not any(find('Other apps')):
            click('Settings',45)
        click('Other apps',45)
        if not flags()[0]:
            click('Allow other apps to control VoiceChange');wait_flag(0)
        if not flags()[1]:
            click('Use voices on their own audio');wait_flag(1)
    print('Documented local control and audio enabled')
except Exception as e:
    # Exceptions here contain only our controlled UI labels, not tokens.
    print('UI activation blocked:',str(e) if isinstance(e,RuntimeError) else type(e).__name__)
    sys.exit(1)
