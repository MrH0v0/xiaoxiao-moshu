"""Generate the holy sword Foley. Args: user film effect stems (channel 5), output directory.
The reference drives spectral envelopes only. No dialogue, backing track or time scaling.
"""
import sys, tempfile, subprocess
from pathlib import Path
import numpy as np
import soundfile as sf
from scipy import signal
from scipy.ndimage import gaussian_filter1d

sr=44100
tau=2*np.pi
rng=np.random.default_rng(39153)
stems,out=map(Path,sys.argv[1:3])
out.mkdir(exist_ok=True,parents=True)
def time(duration): return np.arange(round(duration*sr))/sr
def ramp(z):
    z=np.clip(z,0,1)
    return z*z*(3-2*z)
def sweep(hz): return np.sin(tau*np.cumsum(hz)/sr)
def rms(x): return np.sqrt(np.mean(x*x))
def unit(x): return x/(1.e-8+rms(x))
def band(x,l,h):
    return signal.sosfilt(signal.butter(2,[l,h],fs=sr,btype='bandpass',output='sos'),x)
def wind(t,l,h):
    return unit(band(rng.normal(size=len(t)),l,h))
def wave(t,a,d):
    return ramp(t/a)*np.exp(-np.maximum(0,t-a)/d)
def add(x,p,y):
    i=round(p*sr)
    if i<0:y=y[-i:];i=0
    if i<len(x):x[i:i+len(y)]+=y[:len(x)-i]
def bell(t,pitch,life=.6):
    # Beating partials of steel lose the high frequencies first.
    x=np.zeros(len(t))
    for f,a in [(1,1.),(1.005,.43),(1.496,.56),(2.017,.44),(2.78,.31),(4.14,.21),(5.42,.08)]:
        x+=a*sweep(f*pitch*(1+.017*np.exp(-t*67)))*wave(t,.007,life/f**.53)
    return x
def thunder(t,bass):
    u=sweep(bass+135*np.exp(-21*t)+18*np.exp(-4*t))
    return ((.78*np.tanh(1.42*u)+.29*wind(t,53,162))*wave(t,.014,.32)
            +wind(t,130,650)*.32*wave(t,.007,.19)
            +wind(t,1200,9600)*.18*wave(t,.002,.048))
def grit(x,start,span,amount,count,dark):
    t=time(.35)
    for i in range(count):
        p=rng.random()**1.6
        f=rng.uniform(310,1490) if dark else rng.uniform(920,3250)
        life=rng.uniform(.008,.049)
        y=(sweep(f*(1-.19*ramp(t/.025)))+.50*wind(t,f/2,6*f))*wave(t,.002,life)
        add(x,start+p*span,y*amount*(1-.66*p)*rng.random())
def echo(x,decay,amount):
    t=time(decay)
    impulse=wind(t,148,6500)*wave(t-.027,.019,decay/4.)
    wet=signal.fftconvolve(x,impulse)[:len(x)]
    return x+unit(wet)*(amount*rms(x))
def imprint(name,offset,span):
    # Keep the rapid attacks of the DnR effects stem, but excite fresh noise
    # rather than propagating voice or rhythmic leakage into the result.
    x,rate=sf.read(stems/(name+'.wav'),start=round(offset*sr),frames=round(span*sr))
    assert rate==sr
    x=x[:,4]
    frame=220
    n=len(x)//frame
    t=np.arange(n*frame)/sr
    y=np.zeros_like(t)
    edges=[35,99,198,352,560,945,1460,2330,3550,5200,8200,12600]
    for l,h in zip(edges,edges[1:]):
        q=band(x,l,h)[:len(t)].reshape(n,frame)
        e=np.sqrt(np.mean(q*q,axis=1))
        e=gaussian_filter1d(e,1.15)
        y+=wind(t,l,h)*np.interp(t,(np.arange(n)+.5)*frame/sr,e)
    return unit(y*ramp(t/.012)*ramp((span-t)/.22))
def save(name,x,gain,loop=False):
    if not loop:
        t=time(len(x)/sr)
        x=band(x,30,14500)*ramp(t/.012)*ramp((t[-1]-t)/.15)
    x=.80*np.tanh(x*gain/.80)
    with tempfile.TemporaryDirectory() as temp:
        f=Path(temp)/'source.wav'
        sf.write(f,x,sr,subtype='PCM_24')
        p=out/(name+'.ogg')
        subprocess.run(['ffmpeg','-y','-loglevel','error','-i',str(f),'-c:a','libvorbis','-q:a','7',str(p)],check=True)
    y,s=sf.read(p)
    assert s==sr and abs(y).max()<1 and abs(len(y)-len(x))<2
    print(name,len(y)/s,'rms,peak dB',np.round(20*np.log10([rms(y),abs(y).max()]),1))
for dark,name in enumerate(['excalibur','morgan']):
    full=3 if dark else 2
    step=.60 if dark else .55
    def current(t):
        if dark:
            drift=74+2*np.sin(t*1.9)+1.7*np.sin(t*4.3)
            growl=np.tanh(2.2*(sweep(drift)+.59*sweep(drift*1.484)+.29*wind(t,207,418)))
            return .34*growl+.16*wind(t,41,184)+.10*wind(t,255,827)+.029*wind(t,2450,5500)
        haze=.16*sweep(270+.7*np.sin(2*t))+.13*sweep(538+2*np.cos(4*t))
        return haze+.15*wind(t,71,241)+.056*wind(t,613,1368)+.04*wind(t,3160,7400)
    def pulse(x,p,strength,n):
        t=time(1.3)
        y=.38*sweep((59 if dark else 84)+65*np.exp(-16*t))*wave(t,.021,.17)
        y+=.14*wind(t,155,1150)*wave(t,.065,.22)
        if dark:
            y+=.12*wind(t,1300,4100)*wave(t,.06,.072)
            y+=.08*bell(t,rng.uniform(132,160),.28)
        else:
            y+=.11*bell(t, [1076,1622,2152,809][n%4],.42)
        add(x,p,y*strength)
    t=time(full+.68)
    rise=ramp(t/full)
    x=current(t)*(.08+.54*rise)
    src=imprint('darkCharge' if dark else 'goldCharge',1.40 if dark else 4.24,full)
    add(x,0,src*.094)
    for i,p in enumerate([.32,.61,.84]):pulse(x,p*full,.45+.2*i,i)
    suck=wind(t,220,2400)*.12+sweep((130+88*rise) if dark else (542+535*rise))*.12
    x+=suck*rise*ramp((full-t)/.13)
    add(x,full-.16,.49*thunder(time(.82),52 if dark else 66))
    if not dark:add(x,full-.11,.25*bell(time(.79),807))
    grit(x,.18,full,.054,32,dark)
    x*=ramp((full+.60-t)/.60)
    save(name+'_charge',echo(x,.7,.20),.41)
    # Eight different crests circulate in one seamless sustain. Crossfade both
    # continuously excited beds at the same phase along their last 0.42 s.
    period=8*step
    t=time(period+.42)
    x=current(t)*.80
    for i in range(9):pulse(x,i*step,.62+.16*np.sin(i*tau/8),i)
    grit(x,.1,period,.077,38,dark)
    x=band(echo(x,.81,.24),33,12200)
    n=round(period*sr)
    tail=x[n:];fade=ramp(np.arange(len(tail))/len(tail))
    x[:len(tail)]=tail*np.cos(fade*tau/4)+x[:len(tail)]*np.sin(fade*tau/4)
    save(name+'_hold',x[:n],.44,True)
    # A brief suction, the steel tip passing the ear, then the low air slam.
    t=time(2.85)
    p=.226 if dark else .269
    u=np.maximum(t-p,0)
    z=ramp(t/p)
    x=(.17*wind(t,203,1150)+.10*wind(t,1860,7800)+.10*sweep(780-516*z))*z*ramp((p-t)/.048)
    src=imprint('darkRelease' if dark else 'goldRelease',3.685 if dark else 2.732,2.60)
    add(x,0,.158*src*(.26+.74*ramp((t[:len(src)]-p+.05)/.06)))
    add(x,p,thunder(time(2.3),46 if dark else 55))
    add(x,p-.027,bell(time(1.8),462 if dark else 1077,.34)*.27)
    # Doppler fall after contact. The energy tears away from the listener.
    run=.15*wind(t,158,591)+.09*wind(t,1170,4310)+.16*sweep((96 if dark else 154)+351*np.exp(-u*8))
    x+=run*wave(t-p,.063,.56)
    grit(x,p,1.4,.21,86,True)
    if dark:add(x,p+.166,.49*thunder(time(1.6),59))
    save(name+'_release',echo(x,1.34,.33),.68)
    # Remote impact plays at the *actual* landfall. The dark core implodes
    # at 1.27 s, with the strongest report at 1.50 s. Offset the
    # audio transients for the measured local render and device latency.
    t=time(6.625)
    jet=1.365 if dark else .012
    u=t-jet
    x=np.zeros(len(t))
    if dark:
        add(x,.01,thunder(time(1.34),74)*.35)
        press=ramp(t/1.18)
        x+=(.24*sweep(91+127*press)+wind(t,327,1640)*.139+current(t)*.39)*press*ramp((1.331-t)/.12)
        add(x,1.153,bell(time(.75),578,.17)*.24)
        grit(x,.19,1.1,.091,24,True)
    add(x,jet,1.10*thunder(time(2),47 if dark else 62))
    x+=(current(t)*.48+.24*wind(t,60,295)+.117*wind(t,750,3270))*wave(u,.13,2.17)
    times=([.68,1.49,2.50,3.52] if dark else [.69,1.52,2.57,3.72,4.86])
    for i,k in enumerate(times):
        add(x,jet+k,thunder(time(1.18),57+i*3)*(.46 if dark else .30)*(.72**i))
        add(x,jet+k,.07*bell(time(1.18),[294,439,586][i%3] if dark else [538,808,1076][i%3],.57)*(.8**i))
    grit(x,jet+.06,3,.19,116,True)
    grit(x,jet+1.8,3,.058,49,dark)
    save(name+'_aftermath',echo(x,1.87,.39),.68)
