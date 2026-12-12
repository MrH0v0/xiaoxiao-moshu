"""Build Ea's spatial mono cues from modal resonances, granular friction and pressure impulses."""
from pathlib import Path
import subprocess
import sys

import numpy as np
from scipy import signal


RATE = 48000
TAU = 2 * np.pi
OUT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/cleavetime/sounds"


def clock(seconds):
    return np.arange(round(seconds * RATE)) / RATE


def band(t, low, high, seed):
    """Band-limited, circular excitation. Repeating the bearing track preserves the boundary."""
    hz = np.fft.rfftfreq(len(t), 1 / RATE)
    shape = np.minimum((hz / low) ** 4, 1) / (1 + (hz / high) ** 8)
    angles = np.random.default_rng(seed).uniform(0, TAU, len(hz))
    samples = np.fft.irfft(shape * np.exp(1j * angles), n=len(t))
    return samples / samples.std()


def modes(t, frequencies, amplitudes, decays):
    return sum(amp * np.exp(-t / decay) * np.sin(TAU * hz * t)
               for hz, amp, decay in zip(frequencies, amplitudes, decays))


def gate(t, attack, tail):
    return np.clip(t / attack, 0, 1) * np.clip((t[-1] - t) / tail, 0, 1)


def echo(x, reflections):
    result = x.copy()
    for seconds, amount, cutoff in reflections:
        n = round(seconds * RATE)
        filtered = signal.sosfilt(signal.butter(2, cutoff, fs=RATE, output='sos'), x[:-n])
        result[n:] += amount * filtered
    return result


def write(name, x, peak, loop=False, preserve_attack=False):
    if len(sys.argv) > 1 and name not in sys.argv[1:]:
        return
    x = x - np.mean(x)
    scale = max(np.quantile(np.abs(x), .999), .02)
    if preserve_attack:
        scale = max(scale, .79*np.max(np.abs(x)))
    x = np.tanh(.92 * x / scale)
    x *= peak / max(np.max(np.abs(x)), .02)
    if not loop:
        x *= gate(np.arange(len(x)) / RATE, .001, .04)
    subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                    "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0",
                    "-c:a", "libvorbis", "-q:a", "6", str(OUT / f"ea_{name}.ogg")],
                   input=np.asarray(x, dtype="<f4").tobytes(), check=True)


def strike(t, at, hz, amp, decay):
    age = np.maximum(t-at, 0)
    return modes(age, hz, amp, decay) * (-np.expm1(-age/.0011))


def burst_noise(t, at, decay, noise, attack=.0012):
    age = np.maximum(t-at, 0)
    return -np.expm1(-age/attack) * np.exp(-age/decay) * noise


def window(t, start, end):
    return np.sin(np.pi*np.clip((t-start)/(end-start), 0, 1))**2


def chamber(x, seed, wet):
    # Inharmonic early returns and a short diffuse tail. High frequencies
    # die before the cavity stops resonating, leaving space for the next cue.
    t = clock(1.32)
    noise = np.random.default_rng(seed).standard_normal(t.size)
    early = np.clip((t-.018)/.028,0,1)
    dark = signal.sosfilt(signal.butter(2,950,fs=RATE,output='sos'),noise)
    ir = early*(noise*np.exp(-t/.095)*.26+dark*np.exp(-t/.33))
    ir /= np.linalg.norm(ir)
    return x + wet*signal.fftconvolve(x,ir)[:len(x)]


def brass_lock():
    t = clock(4.06)
    bronze = np.array([77., 191., 487., 923., 1759., 3584.])
    grain = band(t, 850, 5100, 231)
    case = band(t, 180, 1100, 232)
    # Key materializes at H0. Its collar bottoms out at H18, then each of
    # the three wards hits the end of its travel 73% through its own turn.
    key = strike(t, .012, [458, 1171, 2309, 4097], [.26,.19,.15,.055], [.24,.43,.33,.18])
    key += .30 * burst_noise(t, .008, .035, grain)
    key += .25*window(t,0,.68)*band(t,1700,6850,233)
    key += .18*window(t,.07,1.09)*band(t,88,410,310)
    key += strike(t,.9,bronze,[.68,.47,.23,.12,.065,.041],[.16,.084,.084,.14,.13,.06])
    key += .95*burst_noise(t,.899,.080,case)+1.38*burst_noise(t,.904,.089,grain)
    key += .63*burst_noise(t,.948,.19,band(t,1110,7520,311))
    scratch = band(t,1230,6510,312)
    rattle = band(t,310,1790,313)
    slip = band(t,15,68,314)
    ward_time = (78-25) / (3*20)
    for i in range(3):
        start = 25/20 + i*ward_time
        seat = start + .73*ward_time
        travel = np.clip((t-start)/(seat-start), 0, 1)
        tooth = (.5+.5*np.cos(TAU*((8.7+2*i)*travel+3.3*travel**2)+.31*slip+i))**4
        weight = .73+.18*i
        # The teeth chatter through one continuous metal scrape, and the stop
        # strikes its housing twice with different amounts of travel each time.
        key += (.19+.28*tooth)*window(t,start-.07,seat+.09)**.38*(rattle+.81*scratch)
        key += weight*strike(t,seat,bronze*(1+.027*i),[.71,.42,.17,.11,.08,.036],
                             [.14,.077,.09,.14,.11,.055])
        key += weight*(1.29*burst_noise(t,seat,.054,grain)+.93*burst_noise(t,seat+.016,.09,case))
        key += .56*burst_noise(t,seat+.079-.021*i,.036,scratch)
        # Each latch excites the same hanging metal at a different overtone.
        key += strike(t,seat+.029,[863,1293,2405,4122],[.072,.068,.063,.028],[.48,.59,.36,.18])
    unwind = np.maximum(t-.89,0)
    drive = window(t,.81,3.97)**.43
    friction = TAU*(348*unwind+144*unwind**2)+.64*slip
    key += drive*(.19*band(t,1370,5810,290)+.18*np.sin(friction)+.12*np.sin(1.44*friction))
    key += (.24*drive+.68*burst_noise(t,3.707,.13,np.ones_like(t)))*band(t,65,358,291)
    key = chamber(key,315,.18)
    write('draw', echo(key, [(.031,.18,5200),(.079,.13,2900),(.153,.07,1700)]), .90, preserve_attack=True)


def treasury():
    t = clock(2.56)
    recall = (99-78)/20
    progress = np.clip(t/recall, 0, 1)
    # The high, narrowing intake travels into a large hollow cavity with a short, hard floor.
    phase = TAU*(173*t+117*t*t+96*t**3)
    breath = band(t, 160, 1370, 241)
    veins = np.sin(phase+.73*np.sin(phase*.49)) + .36*np.sin(phase*2.018+.21)
    seal = window(t,-.14,recall+.015)**.64 * (.34*breath+(.16+.26*progress)*veins)
    seal += strike(t,.0,[59,149,382,1013],[.53,.42,.24,.12],[.34,.41,.28,.19])
    seal += .20*burst_noise(t,.004,.12,band(t,560,2700,242))
    door = strike(t,recall,[53,113,224,337,804,1735],[.90,.81,.67,.30,.24,.19],[.39,.27,.29,.40,.36,.47])
    door += .65*burst_noise(t,recall,.043,band(t,330,2260,243))
    door += .39*burst_noise(t,recall+.051,.24,band(t,55,390,244),.014)
    # A contracting shower of small, uneven glass-metal reflections follows the inscription.
    for j in range(14):
        strike_at = recall*(1-(1-j/15)**1.61)
        f = 684+81*j
        seal += strike(t,strike_at,[f,f*1.55,f*2.05],[.063,.041,.024],[.14,.12,.078])
    seal *= np.clip((recall-.052-t)/.097,0,1)
    door += strike(t,recall+.022,[48,91,207,387,923],[.67,.82,.58,.35,.11],[.43,.33,.19,.26,.12])
    door += .30*burst_noise(t,recall+.014,.1,band(t,940,6100,292))
    door += .54*burst_noise(t,recall+.075,.26,band(t,470,3160,316))
    door += .23*window(t,recall+.16,2.63)**.5*band(t,105,425,317)
    seal += .27*window(t,-.24,.97)**.43*band(t,1150,5390,318)
    write('vault', echo(chamber(seal+door,319,.16),[(.061,.25,3300),(.139,.21,2350),(.263,.12,1420),(.421,.07,880)]),
          .94, preserve_attack=True)

    t = clock(2.94)
    lift, free = (142-132)/20, (179-132)/20
    steel = band(t,550,3900,248)
    grasp = strike(t,.0,[102,239,633,1127],[.72,.72,.44,.23],[.090,.075,.130,.084])
    grasp += .56*burst_noise(t,.005,.022,band(t,200,1500,245))
    grasp += .32*burst_noise(t,.028,.010,steel)
    track = np.clip((t-lift)/(free-lift),0,1)
    slide = window(t,lift-.025,free+.015)**.52
    chatter = (.5+.5*np.sin(TAU*(8.3*track+4.1*track**2)+1.4*np.sin(17*track)))**3
    flex = TAU*(349*t+86*t*t)
    grasp += strike(t,lift,[137,377,740],[.52,.41,.31],[.10,.09,.16])
    grasp += slide*((.094+.22*chatter)*steel + .15*np.sin(flex+.74*np.sin(flex*.483)))
    grasp += strike(t,free,[201,496,1179,2038,3381],[.41,.54,.38,.30,.11],[.22,.33,.27,.38,.18])
    grasp += .41*burst_noise(t,free,.049,steel)
    grasp += strike(t,.033,[73,148,416,715],[.76,.61,.45,.32],[.15,.093,.067,.038])
    grasp += slide**1.4*(.109*band(t,1510,6540,293)+.16*np.sin(TAU*(186*t+71*t*t)+1.17*np.sin(41*t)))
    grasp += .45*burst_noise(t,free+.022,.163,band(t,81,512,294))
    grasp += .72*burst_noise(t,.0,.13,band(t,1250,6100,320))
    grasp += .28*burst_noise(t,.0,.24,band(t,126,759,321))
    grasp += .31*slide*band(t,160,722,322)+.48*burst_noise(t,free,.081,band(t,710,5910,323))
    write('grasp',echo(chamber(grasp,324,.13),[(.034,.18,4200),(.096,.12,2440)]),.91,preserve_attack=True)


def rotor():
    t = clock(4)
    # Three rotating loads. All oscillators, slip and noise close on the same four-second boundary.
    rotor_bed = .085*band(t,42,148,250)
    for i,(speed,root) in enumerate(((3.25,54.),(4.50,78.75),(6.75,106.25))):
        phase = TAU*speed*t + .24*np.sin(TAU*(i+1)*t/4+i*1.8) + 2.1*i
        load = (.5+.5*np.cos(phase))**4
        teeth = (.5+.5*np.cos((7-i)*phase+.44*np.sin(2*phase)))**7
        carrier = TAU*root*t + .98*np.sin(phase)+.23*np.sin(phase*3)
        metal = np.sin(carrier)+.50*np.sin(2*carrier+.22)+.22*np.sin(4*carrier)
        rotor_bed += (.078+.091*load)*metal + (.07+.055*load)*band(t,175+70*i,640+340*i,251+i)
        rotor_bed += (.024+.085*load)*teeth*band(t,920,3450,255+i)
    phase = TAU*t/4
    rotor_bed += .102*band(t,65,254,295)+.056*band(t,355,1470,296)
    # Counter-rotating sleeves slip in and out of phase across the loop boundary.
    for i,(n,hz) in enumerate(((5,231.5),(8,349.),(13,460.75))):
        beat=phase*n+.43*np.sin((n-2)*phase)+2.13*i
        catch=(.5+.5*np.sin(beat))**6
        rasp=TAU*hz*t+2.9*np.sin(beat)+.57*np.sin(52*phase)
        rotor_bed+=.105*catch*(np.sin(rasp)+.44*np.sin(2*rasp)+.55*band(t,1500,4300,440+i))
    for i,freq in enumerate((74.,110.75,223.25,449.)):
        rotor_bed += .23/(1+.5*i)*np.sin(TAU*t*freq+.71*np.sin((3+i)*phase)+.26*np.sin(13*phase))
    write('turn',rotor_bed,.73,loop=True)

    t = clock(.94)
    lock = strike(t,.0,[133,337,760,1621],[.54,.43,.39,.24],[.072,.084,.09,.075])
    lock += strike(t,.066,[81,182,438,943,1929],[.84,.67,.43,.31,.22],[.17,.20,.21,.31,.27])
    lock += .53*burst_noise(t,.065,.030,band(t,600,3640,259))
    write('ready',echo(lock,[(.058,.16,2400),(.126,.11,1600)]),.88,preserve_attack=True)


def release():
    t = clock(3.34)
    plant, launch = 6.4/20, 12/20
    wrist = strike(t,.0,[149,358,1109],[.43,.42,.26],[.058,.055,.048])
    wrist += .39*burst_noise(t,.003,.018,band(t,560,3200,260))
    sweep = window(t,.070,plant+.01)**.72
    air = band(t,390,2750,261)
    wrist += sweep*(.56*air+.17*band(t,1300,5200,262))
    wrist += strike(t,plant,[85,176,380,899],[.68,.68,.40,.20],[.10,.085,.082,.095])
    wrist += .52*burst_noise(t,plant,.020,air)
    # The seated wrist has a short pocket of quiet. Ignition has one dry leading
    # edge, a falling pressure pitch, then a second, more distant wall of compressed air.
    age = np.maximum(t-launch,0)
    edge = strike(t,launch,[126,293,714,1637],[1.48,1.05,.62,.37],[.041,.030,.023,.016])
    edge += 1.20*burst_noise(t,launch,.032,band(t,760,6670,263),.00065)
    pitch = TAU*(43*age+10.7*(1-np.exp(-age/.105)))
    cone = (-np.expm1(-age/.004))*np.exp(-age/.33)*(1.03*np.sin(pitch)+.42*np.sin(2*pitch+.1))
    cone += .87*burst_noise(t,launch+.022,.22,band(t,88,545,264),.012)
    tear = .64*burst_noise(t,launch+.084,.32,air,.026) + .41*burst_noise(t,launch+.173,.41,band(t,67,360,265),.042)
    wave = echo(edge+cone+tear,[(.043,.20,4700),(.104,.22,2700),(.243,.14,1460),(.407,.07,890)])
    # The thrust draws the rotor bed to a single point. A short gap immediately
    # before ignition leaves headroom for the leading edge of the pressure wave.
    wrist += .34*window(t,.26,.51)**.55*(.35*np.sin(TAU*(205*t+545*t*t))+band(t,1240,4220,297))
    wrist *= np.clip((.546-t)/.056,0,1)
    # Three strained, inharmonic voices underneath the faster rotating edge.
    stress=np.interp(age,[0,.08,.23,.65,1.06,1.36,1.75,2.25],[76,82,117,144,169,201,180,96])
    grit=band(t,7,52,341)
    swell=window(age,.015,2.34)**.65
    bellow=np.zeros_like(t)
    for i,ratio in enumerate((.508,1.,1.493)):
        drive=stress*ratio*(1+.018*grit+.008*np.sin(65*t+2.1*i))
        p=np.cumsum(drive)*TAU/RATE
        bite=1.16+.94*np.sin(4.5*age-i)+.23*grit
        bellow+=np.tanh(1.42*np.sin(p+bite*np.sin(2.02*p))+.59*np.sin(2.93*p))
    blades=TAU*np.cumsum(13.+10.*np.minimum(age,1.65)+.9*grit)/RATE
    chop=(.5+.5*np.sin(blades+1.4*np.sin(12*t)))**3
    scrape=band(t,1220,4800,342)*(.20+.43*chop)
    high=TAU*np.cumsum(480+1350*np.clip(age*.73,0,1)+154*grit)/RATE
    scrape+=.32*np.sin(high+.68*np.sin(high*.72))*(.26+.74*chop)
    wave+=swell*((.50+.26*chop)*bellow+.20*air)
    wave+=window(age,.36,2.43)**.78*scrape
    wave+=1.22*burst_noise(t,launch+.016,.40,band(t,51,142,299),.009)
    wave+=.73*burst_noise(t,launch+.097,.21,band(t,244,1380,343))
    wave+=strike(t,launch+.012,[65,131,261,503],[1.15,.83,.61,.39],[.24,.17,.14,.085])
    write('release',1.32*wrist+chamber(wave,327,.156),.932,preserve_attack=True)


def full_charge():
    t = clock(.86)
    # Three bearings seat in succession, exciting the same deep housing. Short
    # upper partials project through the existing rotor bed, including on small speakers.
    ring = np.zeros_like(t)
    for i, at in enumerate((.003, .048, .106)):
        root = (168, 143, 111)[i]
        ring += strike(t, at, [root, 2.48*root, 5.36*root, 11.8*root],
                       [.51, .44, .32, .22], [.14, .104, .069, .038])
        ring += (.42+.10*i)*burst_noise(t, at, .018, band(t, 730, 4210, 274+i))
    dt = np.maximum(t-.106, 0)
    phase = TAU*(51*dt+3.8*(1-np.exp(-dt/.077)))
    seating = -np.expm1(-dt/.009)*np.exp(-dt/.23)
    ring += seating*(np.sin(phase)+.47*np.sin(2*phase)+.24*band(t, 138, 520, 277))
    write('full', echo(ring, [(.064,.13,1900),(.155,.11,970)]), .93, preserve_attack=True)


def pressure():
    t = clock(8)
    phase = TAU*t/8
    drift = .55*np.sin(phase)+.29*np.sin(3*phase+1.4)+.16*np.sin(5*phase)
    root = TAU*58*t+1.9*np.sin(2*phase)+.47*np.sin(9*phase)
    core = (.34+.07*drift)*(np.sin(root)+.53*np.sin(2*root)+.27*np.sin(3*root))
    core += (.38+.11*drift)*band(t,58,276,267)
    shear = (.56+.30*np.sin(7*phase+1.4*np.sin(3*phase))+.14*np.sin(11*phase-.6))**2
    throat = (.27+.19*shear)*band(t,180,790,268)
    lip = shear*(.30*band(t,720,2360,269)+.080*band(t,2130,4930,270))
    # Continuous turbulent air and long irregular upswells under the ignition cry.
    lip += (.091+.036*drift)*band(t,1660,5530,301)
    throat += .15*band(t,324,1110,302)*(.73+.27*np.sin(5*phase+.35*np.sin(3*phase)))
    lip += (.12+.13*shear)*band(t,954,3520,328)
    # Advect the sharper bands over the bass pressure, keeping the loop periodic.
    ring=TAU*217*t+6.8*np.sin(11*phase)+1.6*np.sin(35*phase)
    edge=TAU*1061*t+17*np.sin(38*phase)+2.7*np.sin(13*phase)
    grind=(.5+.5*np.sin(134*phase+1.93*np.sin(14*phase)))**3
    surf=window(t,.90,4.14)**.75+.61*window(t,3.34,6.22)
    throat+=.16*np.sin(ring+2.2*np.sin(1.5*ring))+.115*np.sin(2*ring+.65*np.sin(14*phase))
    lip+=surf*(.21*grind*band(t,1700,5590,345)+.125*np.sin(edge+1.4*np.sin(edge)))
    lip+=surf*(.14+.26*grind)*band(t,500,2270,346)
    bed=core+throat+.85*lip
    for i,(a,h) in enumerate(((1.26,.47),(2.28,.36),(3.28,.53),(4.18,.68))):
        dt=(t-a)%8
        back=TAU*(48*dt+8.9*(1-np.exp(-dt/.15)))
        bed+=h*(-np.expm1(-dt/.023))*np.exp(-dt/.31)*(np.sin(back)+.59*np.sin(2*back)+.61*band(t,86,500,350+i))
    write('pass',bed,.90,loop=True)


def recoil():
    # Pressure returns four ticks after the final intake starts.
    t=clock(2.63)
    pre=window(t,0,.195)**.48
    suck=pre*(.52*band(t,400,3120,370)+.35*np.sin(TAU*(489*t-974*t*t)))
    a=.203
    dt=np.maximum(0,t-a)
    pitch=TAU*(31*dt+7.75*(1-np.exp(-dt/.062)))
    stop=(-np.expm1(-dt/.003))*np.exp(-dt/.47)
    body=stop*(1.12*np.sin(pitch)+.52*np.sin(2*pitch)+.32*np.sin(3*pitch))
    body+=.96*burst_noise(t,a,.48,band(t,41,272,371),.008)
    body+=.81*burst_noise(t,a,.053,band(t,930,4620,372))
    body+=.53*burst_noise(t,a+.072,.25,band(t,240,1710,373),.025)
    body+=strike(t,a+.048,[148,391,934,1879],[.43,.17,.13,.052],[.37,.69,.74,1.13])
    returns=echo(body,[(.11,.36,1500),(.34,.24,910),(.63,.18,614),(.94,.11,361)])
    write('recoil',suck+chamber(returns,374,.26),.91,preserve_attack=True)


def contacts():
    t = clock(.66)
    bite = .87*band(t,1600,7200,80)*np.exp(-104*t) + .50*band(t,260,1420,81)*np.exp(-42*t)
    thud = modes(t,[94,181,426,1104],[.86,.57,.32,.16],[.075,.064,.055,.033])
    release = .21*band(t,680,2430,82)*np.exp(-((t-.078)/.040)**2)
    snap=strike(t,.009,[243,612,1761],[.60,.56,.26],[.091,.050,.042])
    write('hit', echo(snap+bite+thud+release,[(.033,.19,2100),(.079,.10,1000)]), .88)
    t = clock(2.45)
    crush = .82*band(t,45,240,92)*np.exp(-2.45*t)
    crack = .66*band(t,780,4700,93)*np.exp(-63*t)
    floor = np.sin(TAU*(37*t + 4.2*(1-np.exp(-t/.12)))) * .70*np.exp(-2.8*t)
    stones = np.zeros_like(t)
    rng = np.random.default_rng(97)
    for n, start in enumerate((.047,.089,.158,.24,.39,.52,.71,.92,1.14,1.44)):
        dt = np.maximum(t-start,0); root = rng.uniform(108,245)
        knock = modes(dt,[root,root*2.36,root*3.85],[.65,.33,.19],[.065,.047,.044])
        stones += (dt>0) * (.88-.063*n) * (knock + .55*band(t,420,2330,101+n)*np.exp(-69*dt))
    # After the first dry edge, the compressed bed heaves and a broader wall of dust comes back.
    heave = np.maximum(0,t-.134)
    ring = np.sin(TAU*(48*heave + 5.4*(1-np.exp(-heave/.19)))) * np.exp(-2.35*heave)
    shove = (1-np.exp(-heave*37)) * (ring*.76 + .48*band(t,95,390,122)*np.exp(-2.8*heave))
    grit = .34*band(t,500,2900,123)*np.exp(-((t-.42)/.21)**2)
    # Descending, tearing strata following the shorter contact sound.
    fault=crush+crack+floor+.63*stones+shove+grit
    for i,at in enumerate((.05,.13,.29,.52,.89)):
        dt=np.maximum(t-at,0)
        stress=TAU*((51-i*4)*dt+6.8*(1-np.exp(-dt/.13)))
        fault+=(1-.13*i)*burst_noise(t,at,.225,band(t,97,610,380+i)+.78*np.sin(stress),.004)
    write('fault', echo(fault,[(.105,.27,1380),(.245,.18,850),(.49,.12,410)]), .91)


def strata():
    # A loopable travelling stress bed. The first fracture has its separate, non-looping attack.
    t = clock(5)
    shear = .52 + .23*np.sin(TAU*.8*t + .65*np.sin(TAU*.4*t)) + .13*np.sin(TAU*2.4*t)
    bed = shear*(.49*band(t,34,126,131) + .36*band(t,112,352,132))
    stone = np.zeros_like(t)
    rng = np.random.default_rng(144)
    carrier = band(t,370,2540,148)
    for when in (.08,.34,.62,.79,1.27,1.56,1.92,2.04,2.42,2.93,3.17,3.72,4.08,4.37,4.76):
        dt = (t-when) % 5
        root = rng.uniform(106,205)
        weight = rng.uniform(.22,.68)
        knock = modes(dt,[root,2.23*root,3.71*root],[.62,.31,.17],[.11,.052,.035])
        stone += weight*(knock + .57*carrier*np.exp(-33*dt))*(1-np.exp(-280*dt))
    drag = (.5+.5*np.sin(TAU*1.6*t + 1.5*np.sin(TAU*.4*t)))**4
    write('strata',bed + stone + .30*drag*band(t,195,980,153),.82,loop=True)


if __name__ == "__main__":
    cues = {brass_lock: {'draw'}, treasury: {'vault', 'grasp'}, rotor: {'turn', 'ready'},
            full_charge: {'full'}, release: {'release'}, pressure: {'pass'}, recoil: {'recoil'}, contacts: {'hit', 'fault'}, strata: {'strata'}}
    requested = set(sys.argv[1:])
    unknown = requested - set.union(*cues.values())
    if unknown:
        sys.exit('Unknown EA cue: ' + ', '.join(sorted(unknown)))
    for generate, names in cues.items():
        if not requested or requested & names:
            generate()
