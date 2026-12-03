"""Build a file:// preview. Read tracks, profile sections and original sword textures directly."""
import base64
import json
from pathlib import Path
import re
import numpy as np
from scipy.interpolate import CubicHermiteSpline
from scipy.spatial.transform import Rotation

folder = Path(__file__).resolve().parent
root = folder.parents[3]
src = root / 'src/main/java/dev/cleavetime/client'
textures = root / 'src/main/resources/assets/cleavetime/textures/effect'

def rows(file, name):
    code = (src / file).read_text('utf-8').split(name+' = ',1)[1].split(';',1)[0]
    return np.array([[float(x) for x in line.split(',')] for line in re.findall(r'\{([\d.,\s-]+)\}',code)])

def smooth(t):
    t = np.clip(t, 0, 1)
    return t*t*(3-2*t)

def sword_pose(black):
    # SwordMotion.Track: fixed end knots, signed angle velocities, centred body tangents.
    k = rows('SwordMotion.java', ('BLACK' if black else 'GOLD')+'_LIFT')
    v = np.zeros_like(k[:,1:10])
    v[1:-1,1:] = (k[2:,2:10]-k[:-2,2:10])/(k[2:,0]-k[:-2,0])[:,None]
    v[:,0] = k[:,10]
    lift = CubicHermiteSpline(k[:,0],k[:,1:10],v)
    # SwordCarry.eyes, MC 1.21.1 firstperson_righthand handheld, no swing/bob.
    r = Rotation.from_euler('YZ', [-90,25],degrees=True)
    axis,edge = r.apply(np.array([[1,1,0],[1,-1,0]])/np.sqrt(2))
    grip = (np.array([.56,-.52,-.72])+np.array([1.13,3.2,1.13])/16 +
            r.apply([-.3125*.68,-.3125*.68,0]))*1.16-axis*(.20+(798-839)*.00222)
    # Either edge of the symmetric blade has the same outline. Choose the one
    # facing the swing to avoid rolling the hilt by 180° when the left hand joins.
    carry = Rotation.from_matrix(np.column_stack([-edge,axis,-np.cross(edge,axis)]))
    poses=[]
    # Sample at 120 Hz. SwordStance.viewGrip + pose, right-handed level view, 64 blocks.
    for tick in np.arange(int(k[-1,0])*6+1)/6:
        angle,*_,z,y,x = lift(tick)
        g = np.array([.15+.46*x,-.37+.16*smooth((y-.92)/.96),-(.49+.205*np.clip(z/.86,0,1))])
        heading = np.array([-g[0],0.,-64.-g[2]])
        heading /= np.linalg.norm(heading)
        theta=np.deg2rad(angle)
        axis=heading*np.cos(theta)+[0,np.sin(theta),0]
        edge=heading*np.sin(theta)-[0,np.cos(theta),0]
        pose=Rotation.from_matrix(np.column_stack([edge,axis,np.cross(edge,axis)]))
        # New single-hand introduction inside the original charge window.
        lock, handoff = (11.,21.) if black else (8.,15.)
        join=np.clip((tick-lock)/(handoff-lock),0,1)
        weight=smooth(join)
        blended = carry * Rotation.from_rotvec((carry.inv()*pose).as_rotvec()*weight)
        raised=grip + [.105,.06,-.69] + np.array([.06,-.13,.065])*(1-smooth(tick/3.5))
        place=raised+(g-raised)*weight
        # Keep both contacts in view during the catch, then return exactly to the keyed pose.
        place[1]+=.27*np.sin(np.pi*join)**2
        poses.append([*blended.as_matrix().T.ravel(),*place,smooth(join/.68)])
    return np.round(poses,7).tolist()

def dataurl(p):
    return 'data:image/png;base64,' + base64.b64encode(p.read_bytes()).decode('ascii')

data = {n:rows('SwordRelic.java',n).astype(int).tolist() for n in ['BLADE','HILT','GUARD']}
data.update(poses=[sword_pose(False),sword_pose(True)],
            images=[dataurl(textures/f) for f in ['excalibur_sword.png','morgan_sword.png']]+[dataurl(folder/'river.png')])
text=(folder/'page.html').read_text('utf-8').replace('/* DATA */','const assets='+json.dumps(data,separators=(',',':'))+';')
for name in ['mesh','shaders','draw']:
    text=text.replace('/* '+name+' */',(folder/(name+'.js')).read_text('utf-8'))
(folder.parent/'preview.html').write_text(text,'utf-8')
