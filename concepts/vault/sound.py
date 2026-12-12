"""Original mono blade, air and metal layers for the treasury. Run once to bake the Ogg assets."""
from pathlib import Path
import numpy as np
import soundfile as sf
from scipy.signal import butter, sosfilt, fftconvolve

RATE = 48000
DST = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/cleavetime/sounds'
rng = np.random.default_rng(932851)


def time(seconds):
    return np.arange(round(seconds*RATE))/RATE


def envelope(t, attack, decay):
    u = np.maximum(t, 0)
    return -np.expm1(-u/attack) * np.exp(-u/decay)


def swell(t, peak, rise, fall):
    return np.exp(-((t-peak)/np.where(t<peak, rise, fall))**2)


def air(t, lo, hi):
    v = sosfilt(butter(3, [lo,hi], fs=RATE, btype='bandpass',output='sos'), rng.standard_normal(len(t)))
    return v / v.std()


def metal(t, hz, life, onset, motion):
    # Small beating pairs among inharmonic bending modes. The pitch moves very little.
    u = np.maximum(0,t)
    phase = u + motion*.021*np.log1p(u/.064)
    v = np.zeros(len(t))
    for i,(ratio,gain) in enumerate([(1,.48),(2.68,.39),(5.17,.51),(8.31,.7),(12.36,.42),(16.58,.25),(21.7,.14)]):
        root = hz*ratio * rng.uniform(.98,1.02)
        for offset in (0,rng.uniform(2.5,8.5)):
            tail = life*rng.uniform(.82,1.28)/(1+.18*i)
            v += gain * np.sin(2*np.pi*(root+offset)*phase+rng.uniform(0,6.28))*envelope(t,onset,tail)
    return v


def rush(u, hz, width, depth):
    # A moving band of turbulent pressure follows a short approach and a longer recession.
    n = u - .091
    phase = 2*np.pi*hz * (n - depth*.039*np.log(np.cosh(n/.039)))
    return (air(u,6,width)*np.cos(phase) + air(u,6,width)*np.sin(phase))


def pass_by(t, hz, speed):
    # Turbulent air masks the middle of the steel resonance. Pressure trails the cutting edge.
    u = t*speed
    attack = 1-np.exp(-np.maximum(u,0)/.012)
    v = .41*air(t,81,244)*swell(u,.104,.059,.094)
    v += .31*air(t,164,445)*swell(u,.093,.054,.087)
    v += .27*air(t,410,1120)*swell(u,.078,.046,.062)
    v += .14*air(t,1020,2600)*swell(u,.075,.033,.06)
    v += .16*air(t,3100,11300)*swell(u,.064,.019,.054)
    v += .15*air(t,690,4700)*swell(u,.128,.06,.105)
    v += .24*air(t,148,670)*swell(u,.16,.065,.124)
    v += .65*rush(u,hz*.69,54,.25)*swell(u,.103,.061,.096)
    v += .46*rush(u,hz*1.48,92,.34)*swell(u,.089,.053,.09)
    v += .25*rush(u,hz*2.47,175,.31)*swell(u,.073,.044,.064)
    v += .081*metal(u-.022,hz,.234,.045,.13)
    v += .052*metal(u-.056,hz*1.54,.183,.038,.084)
    v += .125*air(t,2600,10000)*swell(u,.091,.051,.097)
    # The body of the note hangs behind the hiss without a discrete attack.
    lag = np.maximum(0,u-.034)
    cycles = hz*(.68*lag + .0105*(1-np.exp(-lag*14)))
    ring = np.sin(2*np.pi*cycles) + .57*np.sin(2*np.pi*cycles*1.024)
    ring += .42*np.sin(2*np.pi*cycles*2.57) + .25*np.sin(2*np.pi*cycles*2.61)
    v += .77*ring*envelope(lag,.055,.198)
    v += .21*rush(u,hz*.72,22,.13)*swell(u,.171,.082,.142)
    return v*attack


def gate(t):
    return (.22*air(t,90,310)*swell(t,.105,.048,.145)
            + .098*air(t,1600,7800)*swell(t,.088,.05,.14)
            + .10*metal(t,391,.29,.075,.004)
            + .057*metal(t-.085,547,.21,.049,-.016)
            + .22*rush(t,287,86,.08)*swell(t,.119,.076,.174)
            + .083*air(t,520,1600)*envelope(t,.044,.25))


def mass(t):
    v = np.zeros(len(t))
    for delay in (0,.016,.056,.083,.127,.154,.20,.247,.29,.32,.382,.429):
        v += rng.uniform(.48,.89)*pass_by(t-delay,rng.uniform(235,412),rng.uniform(.89,1.34))
    v += .43*air(t,49,147)*swell(t,.295,.17,.218)
    v += .21*air(t,140,530)*swell(t,.366,.20,.19)
    v += .11*metal(t-.33,248,.28,.055,.033)
    return v


def contact(t, hz):
    v = .86*air(t,130,1720)*envelope(t,.0008,.026)
    v += .73*air(t,3150,13550)*envelope(t,.0003,.012)
    v += .59*air(t,71,245)*envelope(t,.005,.068)
    v += .102*metal(t-.002,hz,.094,.001,0)
    for d in (.017,.034,.055,.095,.116):
        v += .23*air(t,710,5690)*envelope(t-d,.0006,.009)
    return v


def bake(name, v, peak):
    # Diffuse short room tail instead of a periodic slap or a repeating tonal echo.
    t = time(.57)
    ir = air(t,200,5650)*envelope(t-.018,.008,.087)
    ir *= .23/np.linalg.norm(ir)
    v += fftconvolve(v,ir)[:len(v)]
    v = np.tanh(.6*v/np.quantile(np.abs(v),.996))
    v *= np.minimum(1,time(len(v)/RATE)[::-1]/.075)
    v *= peak/np.max(abs(v))
    sf.write(DST/f'vault_{name}.ogg',v,RATE,subtype='VORBIS')
    print(name,round(20*np.log10(v.std()),2),'dBFS')


if __name__ == '__main__':
    bake('open',gate(time(1.4)),.44)
    for name,hz,speed in [('fly',307,1.),('fly_b',258,.9),('fly_c',362,1.12)]:
        bake(name,pass_by(time(.95),hz,speed),.84)
    bake('rain',mass(time(1.43)),.97)
    bake('hit',contact(time(.71),371),.73)
    bake('hit_b',contact(time(.71),295),.68)
