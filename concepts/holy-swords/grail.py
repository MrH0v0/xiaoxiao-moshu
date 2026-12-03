"""Turn the musical bleed from Morgan's charge into an unvoiced whisper.

Sound source: short fragments of the original film. The formant trajectories
shape their spectrum only. No speech sample, note generator or resampling.
"""
import numpy as np
from scipy import ndimage, signal

SR = 44100


def rms(x):
    return np.sqrt(np.mean(x*x) + 1e-20)


def band(x, low, high):
    return signal.sosfilt(signal.butter(2, (low, high), fs=SR,
                          btype="bandpass", output="sos"), x)


class Breath:
    def __init__(self, residue):
        self.rng = np.random.default_rng(413)
        # Reduce the peaks of individual notes before granulating. Keep the
        # original phase and some of the film's coarse spectral texture.
        f, power = signal.welch(residue, SR, nperseg=8192)
        floor = ndimage.gaussian_filter1d(power, 2)
        gain = np.maximum(floor, floor.max() * 1e-5)**-.47
        self.air = signal.fftconvolve(residue, signal.firwin2(
            2049, f, gain, fs=SR), mode="same")

    def grains(self, length):
        # Scramble the metre and cut the pitch contours without slowing the
        # source. Use random gaps and grain lengths to avoid a buzzy carrier.
        buf = np.zeros(length + 4096)
        i = 0
        while i < length + 2048:
            size = self.rng.integers(740, 1950)
            k = self.rng.integers(0, len(self.air) - size)
            grain = self.air[k:k+size]
            buf[i:i+size] += np.hanning(size)*grain/rms(grain)
            i += int(size*self.rng.uniform(.15,.33))
        return buf[2048:2048+length]

    # Three mouth resonances, gain of the vowel and of the fricative,
    # then the centre frequency of the fricative. Lower, darker mouths
    # answer the close whisper. A silent closure is marked by a period.
    mouth = {
        'a': (805,1320,2750,1,0,3100), 'i': (345,2370,3140,.77,0,4100),
        'e': (570,1920,2670,.93,0,3400), 'u': (364,1160,2500,.65,0,2280),
        'o': (520, 968,2520,.90,0,2280), 'm': (243,1160,2530,.27,0,2700),
        'r': (430,1360,1810,.49,0,2260), 'h': (680,1280,2540,.37,.13,2390),
        's': (365,2160,2970,.07,.52,6150), 'x': (476,1970,2600,.09,.53,4060),
        'k': (430,1470,2570,.16,.39,2520), '.': (390,1430,2420,0,0,2740)
    }

    def phrase(self, score, scale, far=False):
        # Durations vary independently of the pressure waves. Vowel slides
        # and short consonants give the material speech rhythm, without a
        # line of dialogue or a sustained fundamental.
        knots = [0.]
        states = [self.mouth['.']]
        t = 0.
        for token in score.split():
            d = int(token[1:])*.001
            state = self.mouth[token[0]]
            knots.extend([t+min(d*.38,.068), t+d-min(d*.28,.055)])
            states.extend([state,state])
            t += d
        knots.append(t+.08)
        states.append(self.mouth['.'])
        x = self.grains(round((t+.12)*SR))
        f, time, spec = signal.stft(x, SR, nperseg=1536, noverlap=1280)
        first, second, third, voice, hiss, centre = (
            np.interp(time, knots, v) for v in np.array(states).T)
        tract = scale*np.interp(time, [0,.17*t,.63*t,t], [1.06,1,.99,.917])
        freq = f[:,None]/tract

        def resonance(at, width):
            return 1/(1+((freq-at)/width)**2)

        mask = voice*(resonance(first,83)+.70*resonance(second,114)
                      +.49*resonance(third,147)+.15*resonance(3610,260))
        mask += hiss*(.93*resonance(centre,684)+.38*resonance(centre*1.36,911))
        shaped = signal.istft(spec*mask, SR, nperseg=1536, noverlap=1280)[1][:len(x)]
        dry = band(shaped, 126, 3900 if far else 8600)
        dry /= rms(dry)
        # A sparse reflected breath plus a diffuse tail. Keep it mono for
        # OpenAL distance and direction. Replies use more tail than the lead.
        n = round(.64*SR)
        impulse = self.grains(n)*np.exp(-np.arange(n)/(.123*SR))
        impulse[:int(.035*SR)] = 0
        wet = band(signal.fftconvolve(dry, impulse), 250, 3600)
        wet *= (.64 if far else .20)/rms(wet)
        wet[:len(dry)] += dry
        wet[int(.109*SR):int(.109*SR)+len(dry)] += .14*dry
        return wet

    def say(self, edit, at, score, scale, db, far=False):
        y = self.phrase(score, scale, far)*10**(db/20)
        k = round(at*SR)
        if edit.loop:
            edit.x[(k+np.arange(len(y))) % len(edit.x)] += y
        else:
            edit.x[k:k+len(y)] += y[:len(edit.x)-k]
