"""Bake just the three new mono cues. Timing follows the server flight and wave offsets."""
import numpy as np
from sound import air, bake, envelope, metal, pass_by, rng, swell, time


def clink(t, pitch, length):
    # Ring contact followed by an uneven pair of higher partials.
    return (.24*metal(t, pitch, length, .0007, .015)
            + .75*air(t, 1500, 10700)*envelope(t, .0003, .009)
            + .43*air(t, 310, 2300)*envelope(t, .0013, .024))


def draw_chain(t):
    v = .29*air(t, 100, 740)*swell(t,.16,.081,.117)
    for j in range(16):
        u = t - .34*(j/16)**.82 - rng.uniform(0,.009)
        v += rng.uniform(.32,.88)*clink(u,rng.uniform(359,733),.089)
    return v


def clasp(t):
    v = clink(t,263,.34)+.42*clink(t-.015,451,.24)
    v += .76*air(t, 72, 238)*envelope(t,.004,.066)
    for delay,gain in [(.06,.39),(.115,.37),(.231,.16),(.35,.08)]:
        v += gain*clink(t-delay,516,.12)
    return v


def canopy(t):
    v = np.zeros_like(t)
    for i,(start,width) in enumerate([(0,.21),(.40,.39),(1.,.61)]):
        u = t-start
        for delay in np.linspace(0,width,7+i*4):
            v += rng.uniform(.4,.74)*pass_by(u-delay,rng.uniform(210,407),rng.uniform(.91,1.29))
        v += (.43+.21*i)*air(t, 56, 175)*swell(u,width*.55+.08,.11,width*.44+.13)
        v += .19*metal(u,234,.27,.035,.036)
    return v


if __name__ == '__main__':
    bake('chain',draw_chain(time(.82)),.73)
    bake('clasp',clasp(time(1.04)),.86)
    bake('sky',canopy(time(2.59)),.96)
