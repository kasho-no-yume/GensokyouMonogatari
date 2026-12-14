"""Synthesize three original mono positional cues. Requires numpy and soundfile."""
from pathlib import Path
import numpy as np
import soundfile as sf

RATE = 44100
ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/gensokyou/sounds/village'


def render(name, calls):
    signal = np.zeros(RATE * 3)
    end = 0
    for start, duration, volume, f0, f1, curve, decay in calls:
        t = np.arange(round(duration * RATE)) / RATE
        u = t / duration
        freq = f0 + (f1 - f0) * u + curve * np.sin(np.pi * u)
        phase = np.cumsum(freq) * (2 * np.pi / RATE)
        env = np.minimum(1, t * 350) * np.minimum(1, (duration - t) * 80)
        env *= np.exp(-decay * u) if decay else np.sin(np.pi * u) ** 1.5
        i = round(start * RATE)
        signal[i:i + len(t)] += volume * env * (np.sin(phase) + .065 * np.sin(phase * 2))
        end = max(end, i + len(t))
    path = ROOT / (name + '.ogg')
    sf.write(path, signal[:end] * (.72 / np.max(np.abs(signal))), RATE, subtype='VORBIS')
    decoded, rate = sf.read(path)
    assert rate == RATE and decoded.ndim == 1 and .5 < np.max(np.abs(decoded)) < 1
    print(name, len(decoded), 'mono samples')


if __name__ == '__main__':
    ROOT.mkdir(parents=True, exist_ok=True)
    render('bird', [(0, .155, .85, 2400, 3600, 720, 0), (.18, .09, .6, 3300, 2470, 570, 0),
                    (.39, .19, .95, 2500, 2100, 1300, 0), (.62, .11, .45, 3050, 3300, 650, 0)])
    render('insect', [(start + n * .043, .031, gain, 4060 + n * 8, 4260, 36, 0)
                      for start in (0, .52, 1.07) for n, gain in enumerate((.4, .8, 1, .85, .55))])
    render('chime', [(start, 1.6, gain * level, freq, freq - 1, 0, decay)
                     for start, gain in ((0, 1), (.37, .38))
                     for freq, level, decay in ((1420, .7, 4), (1424, .39, 5), (2924, .25, 8), (4683, .16, 12))])
