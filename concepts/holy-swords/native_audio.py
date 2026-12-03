"""Cut the two film mixes into spatial mono cues at their original speed.

Usage: python native_audio.py FILMS CACHE OUTPUT
FILMS holds the MP4s from film-sources.json and tiger.int8.onnx.
Requires ffmpeg, numpy, scipy, soundfile and (on cache misses) onnxruntime.
The cache uses [mix, dialogue, music, effects estimate, phase-preserving effects].
Only channel 5, the masked original mix, enters the game. For Morgan,
grail.py also repurposes the score leakage on that channel as breath.
"""
from functools import lru_cache
from pathlib import Path
import hashlib
import json
import subprocess
import sys

import numpy as np
import soundfile as sf
from scipy import fft, ndimage, signal

SR = 44100
WINDOWS = dict(goldCharge=16, goldRelease=27, goldEnd=36, darkImpact=5,
               darkHit=16, darkArc=25, darkBlade=33, darkCharge=46, darkRelease=54, darkEnd=73)
HERE = Path(__file__).resolve().parent


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def stems(films, cache, sources):
    cache.mkdir(parents=True, exist_ok=True)
    for sword in ('excalibur', 'morgan'):
        assert sha(films / sources[sword]['source_file']) == sources[sword]['sha256']
    session = None
    for key, seconds in WINDOWS.items():
        path = cache / (key + '.wav')
        source = sources['morgan' if key.startswith('dark') else 'excalibur']
        raw = subprocess.check_output(['ffmpeg', '-v', 'error', '-ss', str(seconds), '-i',
            str(films/source['source_file']), '-t', '12', '-vn', '-map', '0:a:0', '-af',
            'pan=mono|c0=0.5*c0+0.5*c1', '-ar', str(SR), '-f', 'f32le', '-'])
        mix = np.frombuffer(raw, '<f4')[:12*SR]
        mix = np.pad(mix, (0, 12*SR-len(mix)))
        if path.exists():
            data, rate = sf.read(path, dtype='float32')
            assert rate == SR and data.shape == (len(mix), 5)
            assert np.allclose(data[:, 0], mix, atol=1e-5), f'Wrong film in {path}'
            continue
        if session is None:
            import onnxruntime as ort
            model = films / 'tiger.int8.onnx'
            assert sha(model) == '2189859ac7e89cf4d9d284c6f393e737aaa2b3233ed7ee424ad622012bce7bca'
            opts = ort.SessionOptions()
            opts.intra_op_num_threads, opts.inter_op_num_threads = 3, 1
            opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_BASIC
            opts.enable_mem_pattern = opts.enable_cpu_mem_arena = False
            session = ort.InferenceSession(str(model), opts, providers=['CPUExecutionProvider'])
        win = signal.windows.hann(2048, sym=False).astype(np.float32)
        frames = np.lib.stride_tricks.sliding_window_view(np.pad(mix, 1024, mode='reflect'), 2048)
        original = fft.rfft(frames[::512] * win).T
        inp = np.ascontiguousarray(np.stack((original.real, original.imag))[None])
        pred = session.run(None, {session.get_inputs()[0].name: inp})[0][0]
        tracks = pred[::2] + 1j*pred[1::2]
        voice, score, fx = np.abs(tracks)**2
        cleaned = original * (fx/(fx + 2.15*score + 3.5*voice + 1e-12))

        def invert(z):
            buf = np.zeros((z.shape[1]-1)*512+2048, np.float32)
            norm = np.zeros_like(buf)
            for i, frame in enumerate(fft.irfft(z.T)*win):
                sl = slice(i*512, i*512+2048)
                buf[sl] += frame
                norm[sl] += win**2
            return (buf/np.maximum(norm, 1.e-7))[1024:1024+len(mix)]

        assert np.max(abs(invert(original)-mix)) < 1.e-5
        sf.write(path, np.column_stack((mix, *map(invert, tracks), invert(cleaned))), SR, subtype='FLOAT')


def rms(x):
    return np.sqrt(np.mean(x*x))


def db(x):
    return float(20*np.log10(x+1.e-12))


def rise(x):
    x = np.clip(x, 0, 1)
    return x*x*(3-2*x)


def untone(x, amount):
    # A sustained narrow ridge often survives the score mask. Trim just
    # the excess above its local spectral floor. Keep broadband attacks.
    f, _, spec = signal.stft(x, SR, nperseg=4096, noverlap=3072)
    mag = ndimage.uniform_filter1d(np.abs(spec), 8, axis=1)
    floor = ndimage.uniform_filter1d(mag, 19, axis=0)
    ratio = np.minimum(1, 1.52*floor/(mag+1.e-10))
    mask = ratio**(amount*rise((f[:, None]-135)/100))
    return signal.istft(spec*mask, SR, nperseg=4096, noverlap=3072)[1][:len(x)]


class Edit:
    def __init__(self, sword, part, duration):
        self.name = sword + '_' + part
        self.loop = part == 'hold'
        self.x = np.zeros(round(duration*SR))
        self.t = np.arange(self.x.size)/SR
        self.used = []

    def mix(self, at, key, start, length, level, fade_in, fade_out, lo=36, hi=14500, trim=0):
        i = round((start-WINDOWS[key])*SR)
        x = read(key)[i:i+round(length*SR)]
        assert i >= 0 and len(x) == round(length*SR)
        self.used.append([key, start, round(start+length, 4), at])
        if trim:
            x = untone(x, trim)
        x = signal.sosfilt(signal.butter(2, [lo, hi], 'bandpass', fs=SR, output='sos'), x)
        x *= 10**(level/20)/rms(x)
        t = np.arange(len(x))/SR
        x *= np.sin(np.pi/2*rise(t/fade_in)) * np.sin(np.pi/2*rise((t[-1]-t)/fade_out))
        k = round(at*SR)
        if self.loop:
            # Wrap overlapping grains sample-accurately. No silent padding.
            assert len(x) <= len(self.x)
            self.x[(k + np.arange(len(x))) % len(self.x)] += x
        else:
            assert k >= 0 and k < len(self.x)
            self.x[k:k+len(x)] += x[:len(self.x)-k]

    def waves(self, step):
        # The advancing fronts lift the bed slightly. No repeated kick samples.
        phase = (self.t + .07) % step
        crest = rise(phase/.11)*rise((step-phase)/(.8*step))
        self.x *= .80 + (.24+.09*np.cos(2*np.pi*self.t/(4*step))) * crest

    def finish(self, level, ceiling):
        x = self.x
        if not self.loop:
            x *= rise((self.t[-1]-self.t)/.16)
        x *= 10**(level/20)/rms(x)
        # Look ahead and release smoothly. Do not square off film transients.
        mode = 'wrap' if self.loop else 'nearest'
        peak = ndimage.maximum_filter1d(abs(x), 2205, mode=mode)
        gain = np.minimum(1, 10**(ceiling/20)/(peak+1e-8))
        x *= ndimage.uniform_filter1d(gain, 1103, mode=mode)
        path = output / (self.name + '.ogg')
        subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','1','-i','-',
                        '-c:a','libvorbis','-q:a','8','-fflags','+bitexact',str(path)],
                       input=x.astype('<f4').tobytes(), check=True)
        y, sr = sf.read(path)
        assert sr == SR and len(y) == len(x) and np.corrcoef(x, y)[0,1] > .985
        peak_db = db(np.max(abs(signal.resample_poly(y, 4, 1))))
        assert peak_db < -1
        if self.loop:
            assert abs(y[-1]-y[0]) < np.percentile(abs(np.diff(y)),99)
        manifest[self.name] = dict(reference=sources[self.name.split('_')[0]]['bvid'],
            generator='native_audio.py', seconds=len(y)/SR, loop=self.loop, pitch=1,
            sample_rate=SR, rms_dbfs=round(db(rms(y)),2), true_peak_dbtp=round(peak_db,2),
            ogg_sha256=sha(path), cuts_window_start_end_at=self.used)
        print(self.name, round(db(rms(y)),1), round(peak_db,1))


@lru_cache(None)
def read(key):
    return sf.read(cache / (key + '.wav'))[0][:,4].copy()


def excalibur():
    name = 'excalibur'
    s = Edit(name, 'charge', 2.60)
    # A thin blade note, a shower of sparks, then the pressure wave.
    # Keep the entire shouted invocation (23-27.8 s) out of the loop.
    s.mix(.01, 'goldCharge', 17.47,.85,-28,.058,.25,920,1540)
    s.mix(0, 'goldCharge', 19.96,2.6,-22,.018,.37)
    s.mix(.08, 'goldEnd', 40.38,1.88,-29,.36,.75,60,690)
    s.mix(1.36, 'goldEnd', 41.33,1.23,-24,.53,.52, 44,3000)
    s.finish(-22, -4)

    s = Edit(name, 'hold', 16*.55)
    s.mix(-.34, 'goldEnd', 40.77,5.65,-21,.72,.93,45,9500,.35)
    s.mix(4.38, 'goldRelease', 33.82,4.85,-22,.91,.74,52,8900,.65)
    for at, a, length, level in [(0,20.49,2.16,-29),(3.12,20,1.32,-31),
                                  (5.41,21.35,1.22,-28),(7.27,20.19,1.31,-32)]:
        s.mix(at, 'goldCharge', a,length,level,.11,.24, 1210,12400)
    s.mix(.85, 'goldCharge', 17.42,.87,-35,.21,.29,890,1610)
    s.mix(5.34, 'goldCharge', 17.36,.72,-33,.14,.18,790,1610)
    s.waves(.55)
    s.finish(-22,-5)

    s = Edit(name, 'release', 2.40)
    # The leading edge at 29.79 s coincides with the sword striking the ground.
    s.mix(0, 'goldRelease', 29.521,2.40,-15,.015,.86,37,15100,.22)
    s.x *= (.24+.76*rise((s.t-.235)/.044)) * (1-.66*rise((s.t-.58)/.81))
    s.mix(.09, 'goldRelease', 27.82,.36,-24,.095,.13, 950,13500)
    s.mix(.252, 'goldRelease', 33.087,.68,-18,.017,.50,42,460)
    s.finish(-18,-2.6)

    s = Edit(name, 'aftermath', 6.62)
    # Keep the actual burst, roll and trailing surf in one continuous take.
    s.mix(0, 'goldEnd', 38.813,6.62,-20,.009,1.34,35,14600,.17)
    s.mix(3.88, 'goldEnd', 45.12,2.68,-33,.64,.85,570,7900)
    s.finish(-19.3,-2.6)


def morgan():
    from grail import Breath
    name = 'morgan'
    field = read('darkCharge')[round(.24*SR):round(4.32*SR)]
    curse = Breath(field - .78*untone(field, 2.8))

    # Whisper voices approach during charge. Avoid continuous playback of
    # the contaminated 46-50 s phrase, including in the remote blast.
    s = Edit(name, 'charge', 3.65)
    s.mix(0, 'darkBlade', 33.07,1.73,-26,.049,.69,49,485,1.30)
    s.mix(.024, 'darkArc', 26.30,.41,-29,.014,.28,770,11300,1.55)
    s.mix(.79, 'darkEnd', 80.29,2.86,-22,.86,.64,47,239,1.33)
    curse.say(s,.09, 'm140 o200 r70 a138 h190 m106 e230', .73,-34,True)
    curse.say(s,.63, 'x180 i165 s62 a122 .90 k44 e139 r51 u172 .55 s125 a237 h147',1.07,-28)
    curse.say(s,1.65,'h136 a210 s121 x82 i135 m66 e210', .84,-31,True)
    s.mix(2.62, 'darkImpact', 15.80,.69,-27,.16,.39,510,9980,1.25)
    s.mix(2.83, 'darkBlade', 37.37,.80,-20,.028,.51,52,420,1.0)
    s.finish(-21.8,-4)

    s = Edit(name, 'hold', 24*.60)
    s.mix(-.52, 'darkEnd', 78.28,5.27,-22,.53,.92,46,225,1.06)
    s.mix(3.91, 'darkBlade', 34.86,4.44,-23,.87,.70,48,286,1.40)
    s.mix(7.68, 'darkEnd', 80.39,3.17,-22,.66,.75,44,204,1.12)
    s.mix(10.03, 'darkBlade', 35.53,4.49,-23,.75,.62,57,260,1.18)
    s.waves(.60)
    # The low rumble follows the wave fronts. The mouths use overlapping,
    # asymmetrical phrasing that can cross both a front and the loop seam.
    for at, score, scale, level, far in [
        (.12, 'h105 o230 m105 a105 r56 e175 .88 s88 e260 h97', .95,-29,False),
        (1.33,'s182 a202 x71 i162 .125 m116 e160 i218',.68,-33,True),
        (2.56,'x129 i135 .57 s88 u134 m65 e219 .111 k67 a118 r48 a264',1.13,-28,False),
        (3.18,'o171 r70 e148 h195 x165 a193',.84,-35,True),
        (4.18,'m160 o245 .54 k83 u213 r100 o168',.75,-30,True),
        (5.61,'s249 a183 s83 a98 i185 .073 h96 e183 r68 a262',1.04,-28,False),
        (6.71,'h91 u190 r83 a171 i109 x145 i276',.81,-33,False),
        (7.86,'k62 a110 r48 e205 m69 u200 .192 o250 x280',.72,-32,True),
        (8.77,'x122 i188 k53 a178 s127 e226 .73 m67 a188 e280',1.10,-27,False),
        (9.43,'o140 s170 a105 r102 e224 h210',.83,-33,True),
        (11.31,'h207 a187 m60 e120 .146 k55 u155 r68 a239 s205',.94,-29,False),
        (12.85,'s103 e231 .061 x115 i139 h72 a289 m147',1.11,-31,False),
        (13.63,'h197 a260 s168 u129 r124 o237',.73,-33,True)]:
        curse.say(s,at,score,scale,level,far)
    s.finish(-21.5,-4.7)

    s = Edit(name, 'release', 2.45)
    # Loud regular kicks dominate the edit at 57.7. Retain a short
    # high-frequency rip there and restore the weight with earlier strikes.
    s.mix(0, 'darkImpact', 15.68,.56,-21,.13,.29,355,13900,1.40)
    s.mix(.137, 'darkRelease', 57.673,.28,-22,.043,.12,1760,12800,1.36)
    s.mix(.214, 'darkImpact', 13.31,.36,-16,.011,.28,47,4900,1.43)
    s.mix(.221, 'darkArc', 26.29,.28,-21,.006,.19, 580,13000,1.23)
    s.mix(.235, 'darkBlade', 37.355,1.56,-20,.034,1.03,48,398,.88)
    s.mix(.29, 'darkBlade', 33.34,1.21,-23,.16,.57,285,8100,1.62)
    s.mix(.89, 'darkEnd', 78.74,1.56,-29,.49,.72,55,248)
    s.mix(.88, 'darkHit', 24.74,.51,-32,.094,.33,920,10800,1.55)
    s.finish(-18.5,-2.7)

    s = Edit(name, 'aftermath', 6.62)
    s.mix(0, 'darkEnd', 78.59,1.18,-23,.014,.29,42,380)
    curse.say(s,.015, 'm120 o276 x174 i154 e216',.69,-31,True)
    curse.say(s,.286, 's128 a128 k57 e208 i98 x98 a142',1.01,-26)
    s.x *= rise((1.255-s.t)/.16)
    # A quiet trough between compression and the jet. The charge is
    # consumed in the blast. Do not keep the musical drop after 83.65 s.
    s.mix(1.352, 'darkEnd', 81.78,1.82,-15,.013,.44,37,1000)
    s.mix(1.355, 'darkHit', 21.32,.87,-18,.011,.51,209,13300,1.71)
    s.mix(1.347, 'darkArc', 30.266,.42,-21,.014,.31,1000,14200,1.39)
    s.mix(1.43, 'darkBlade', 33.22,1.62,-24,.17,.74,255,8410,1.68)
    s.mix(2.73, 'darkBlade', 37.62,3.89,-24,.49,1.47,43,262,1.15)
    s.mix(3.10, 'darkImpact', 6.11,.74,-31,.10,.42,880,7920,1.55)
    curse.say(s,3.51,'h154 o173 r119 e246 .172 s105 a233',.75,-35,True)
    curse.say(s,4.22,'x165 i270 m142 a190 h244',.91,-39,True)
    s.finish(-20,-2.7)
    for part in ('charge','hold','aftermath'):
        manifest['morgan_'+part]['whisper'] = {
            'source_seconds':[46.24,50.32], 'generator':'grail.py',
            'processing':'Native-speed scrambled residue with moving vocal resonances'}


if __name__ == '__main__':
    films, cache, output = map(Path, sys.argv[1:])
    output.mkdir(parents=True, exist_ok=True)
    sources = json.loads((HERE/'film-sources.json').read_text('utf-8'))
    manifest = {}
    stems(films, cache, sources)
    excalibur()
    morgan()
    (output/'native-cues.json').write_text(json.dumps(manifest, indent=2)+'\n', 'utf-8')
