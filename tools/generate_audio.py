"""Render the game's original PCM sounds. Run from the project root with Python 3."""
from array import array
from math import exp, pi, sin
from pathlib import Path
from random import Random
import wave

RATE = 24000
OUTPUT = Path("app/src/main/res/raw")
OUTPUT.mkdir(parents=True, exist_ok=True)
TAU = 2 * pi

# (time, frequency, duration, amplitude, harmonic, pitch change)
CUES = {
    "menu": [(0, 440, .09, .21, .27, 95), (.04, 660, .09, .18, .16, 120)],
    "select": [(0, 870, .07, .13, .40, 90)],
    "invalid": [(0, 185, .15, .22, .55, -36)],
    "capture": [(0, 162, .17, .29, .28, -45), (.034, 392, .20, .22, .45, 84), (.09, 587, .18, .13, .42, 68)],
    "rival": [(0, 133, .16, .22, .50, -35), (.065, 242, .17, .15, .25, -53)],
    "castle": [(0, 98, .24, .26, .45, -19), (.045, 294, .23, .25, .72, 5), (.12, 443, .27, .16, .66, -2)],
    # The ring closing; the rising run is played live by "wave", one note per siege wave.
    "siege": [(0, 130.8, .26, .28, .52, -28), (.028, 261.6, .22, .17, .40, 6), (.05, 392, .2, .09, .3, 0)],
    "wave": [(0, 392, .17, .19, .48, 18)],
    "turn": [(0, 587.33, .12, .10, .30, 0), (.085, 880, .17, .09, .22, 0)],
    "alarm": [(0, 196, .30, .22, .62, -12), (0, 233.1, .30, .16, .50, -12),
              (.33, 196, .34, .22, .62, -12), (.33, 233.1, .34, .16, .50, -12)],
    "threat": [(0, 73.4, .52, .30, .72, -6), (.19, 69.3, .55, .24, .72, -6)],
    "blitz": [(i * .027, f, .096, .15, .68, 240) for i, f in enumerate([240, 490, 350, 735, 880])],
    "shield": [(0, 196, .38, .20, .34, 14), (.044, 294, .31, .19, .25, 29), (.082, 392, .32, .13, .18, 22)],
    "sabotage": [(i * .045, f, .10, .17, .66, -130) for i, f in enumerate([680, 480, 325, 203])],
    "overcharge": [(i * .05, f, .18, .16, .42, 115) for i, f in enumerate([294, 370, 440, 587, 740, 880])],
    "upgrade": [(0, 164, .16, .24, .61, 51), (.07, 330, .23, .20, .52, 47), (.15, 523, .18, .12, .27, 29)],
    "capital": [(0, 71, .38, .34, .69, -8), (.07, 196, .31, .26, .56, -20), (.16, 294, .32, .18, .25, 39), (.25, 494, .41, .16, .45, 9)],
    "victory": [(i * .104, f, .48, .17, .42, 0) for i, f in enumerate([261.63, 329.63, 392, 523.25, 659.25, 783.99])],
    "defeat": [(i * .139, f, .52, .17, .30, -3) for i, f in enumerate([392, 329.63, 261.63, 220])],
}

def save(name, samples):
    with wave.open(str(OUTPUT / (name + ".wav")), "wb") as out:
        out.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
        out.writeframes(array("h", (round(max(-1, min(1, value)) * 32760) for value in samples)).tobytes())

for name, layers in CUES.items():
    data = [0.0] * round((max(start + duration for start, _, duration, *_ in layers) + .025) * RATE)
    rng = Random(name)
    for start, frequency, duration, amplitude, harmonic, sweep in layers:
        for frame in range(round(duration * RATE)):
            time = frame / RATE
            level = min(1, time / .008) * exp(-3.4 * time / duration) * min(1, (duration - time) / .023)
            phase = TAU * (frequency * time + .5 * sweep / duration * time * time)
            wavelet = (sin(phase) + harmonic * sin(phase * 2.012)) / (1 + harmonic)
            dust = (rng.random() * 2 - 1) * (.24 if name in ("blitz", "sabotage", "capital") else .07)
            data[round(start * RATE) + frame] += amplitude * level * (wavelet + dust * exp(-44 * time))
    save(name, data)

loop = 12
music = [0.0] * (loop * RATE)
progression = [(110, 130.8, 164.8), (87.3, 130.8, 174.6), (98, 146.8, 196), (82.4, 123.5, 164.8)]
for bar, chord in enumerate(progression):
    for note, frequency in enumerate(chord):
        duration = 4.35
        offset = round((bar * 3 + note * .43) * RATE)
        for frame in range(round(duration * RATE)):
            time = frame / RATE
            envelope = min(1, time / .64) * max(0, (1 - time / duration)) ** 2
            phase = TAU * frequency * time
            music[(offset + frame) % len(music)] += envelope * (.096 * sin(phase) + .029 * sin(phase * 2.002))
save("ambient", music)
