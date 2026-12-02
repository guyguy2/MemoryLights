#!/usr/bin/env python3
"""
Standard (default) sound pack generator for Memory Lights.

Warm classic 1978 Milton Bradley Simon square-wave tones synthesized using
band-limited odd harmonics (Fourier series with dynamic brightness decay)
so each beep opens with crisp punch and settles into a warm, polyphony-friendly
sustain tail without piercing aliasing on phone speakers.

Mapping (1978 Milton Bradley Simon hardware frequencies + octave extensions
for 6-button Memory Lights+ mode):
    BLUE   = 209.0 Hz (~G#3)
    YELLOW = 252.0 Hz (~B3)
    RED    = 310.0 Hz (~D#4)
    GREEN  = 415.0 Hz (~G#4)
    PURPLE = 494.0 Hz (B4  - octave above Yellow)
    ORANGE = 622.0 Hz (D#5 - octave above Red)
    ERROR  = Low dissonant dual-frequency razz buzzer (112->104 Hz + 119.5->111.5 Hz
             with 56->52 Hz sub-octave & warm harmonics; audible on phone speakers)

Output: 44100 Hz mono 16-bit PCM, DC-removed and peak-normalized to -1.0 dBFS.
        340 ms per button tone (smooth tail for polyphonic overlap), 550 ms error buzzer.
        Zero external dependencies (Python standard library only).

Usage:
    python3 tools/sounds/standard/generate.py app/src/main/res/raw
"""

import argparse
import math
import os
import struct
import wave

SAMPLE_RATE = 44100
BUTTON_DURATION_S = 0.34
ERROR_DURATION_S = 0.55
PEAK_DBFS = -1.0

# Classic 1978 Simon hardware pitches (4-button) + consonant octave extensions (6-button).
NOTES_HZ = {
    "blue": 209.0,
    "yellow": 252.0,
    "red": 310.0,
    "green": 415.0,
    "purple": 494.0,
    "orange": 622.0,
}

# Odd harmonics of a square wave with fast upper-harmonic brightness decay.
WARM_SQUARE_HARMONICS = (
    (1, 1.00, 0.8),
    (3, 0.28, 3.2),
    (5, 0.13, 6.0),
    (7, 0.06, 9.5),
    (9, 0.03, 14.0),
)


def smooth_envelope(idx: int, total: int, attack_s: float, release_s: float) -> float:
    """Click-free raised-cosine attack and release envelope."""
    attack_n = max(1, int(attack_s * SAMPLE_RATE))
    release_n = max(1, int(release_s * SAMPLE_RATE))
    if idx < attack_n:
        return 0.5 * (1.0 - math.cos(math.pi * idx / attack_n))
    rem = total - 1 - idx
    if rem < release_n:
        return 0.5 * (1.0 - math.cos(math.pi * rem / release_n))
    return 1.0


def synthesize_button_tone(freq_hz: float, duration_s: float = BUTTON_DURATION_S) -> list[float]:
    """Generate a warm classic Simon square-wave beep with brightness decay and smooth tail."""
    n = int(duration_s * SAMPLE_RATE)
    two_pi = 2.0 * math.pi
    samples: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        # Natural sustain decay + smooth 75 ms tail so overlapping notes blend cleanly
        decay = 1.0 - 0.18 * (t / duration_s)
        env = smooth_envelope(i, n, attack_s=0.004, release_s=0.075) * decay
        # Subtle 2nd-harmonic analog warmth on initial attack
        val = 0.08 * math.sin(two_pi * freq_hz * 2.0 * t) * math.exp(-t * 16.0)
        for harmonic, weight, h_decay in WARM_SQUARE_HARMONICS:
            val += weight * math.exp(-t * h_decay) * math.sin(two_pi * freq_hz * harmonic * t)
        samples.append(val * env)
    return samples


def synthesize_error_tone(duration_s: float = ERROR_DURATION_S) -> list[float]:
    """Generate a low dissonant classic Simon 'razz' buzzer with gentle pitch sag."""
    n = int(duration_s * SAMPLE_RATE)
    two_pi = 2.0 * math.pi
    buzz_harmonics = (
        (1, 1.00),
        (2, 0.35),
        (3, 0.42),
        (4, 0.16),
        (5, 0.20),
        (7, 0.09),
    )
    phase_sub = 0.0
    phase_1 = 0.0
    phase_2 = 0.0
    samples: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        frac = t / duration_s
        f1 = 112.0 - 8.0 * frac
        f2 = f1 + 7.5
        f_sub = f1 * 0.5
        phase_sub += two_pi * f_sub / SAMPLE_RATE
        phase_1 += two_pi * f1 / SAMPLE_RATE
        phase_2 += two_pi * f2 / SAMPLE_RATE

        env = smooth_envelope(i, n, attack_s=0.005, release_s=0.065)
        val = 0.30 * math.sin(phase_sub)
        for harmonic, weight in buzz_harmonics:
            val += weight * 0.5 * (
                math.sin(phase_1 * harmonic) + math.sin(phase_2 * harmonic)
            )
        samples.append(val * env)
    return samples


def remove_dc(samples: list[float]) -> list[float]:
    if not samples:
        return samples
    mean = sum(samples) / len(samples)
    return [s - mean for s in samples]


def normalize_peak(samples: list[float], peak_dbfs: float = PEAK_DBFS) -> list[float]:
    peak_target = 10.0 ** (peak_dbfs / 20.0)
    peak = max((abs(s) for s in samples), default=0.0)
    if peak < 1e-9:
        return samples
    scale = peak_target / peak
    return [s * scale for s in samples]


def write_wav(path: str, samples: list[float]) -> None:
    normalized = normalize_peak(remove_dc(samples))
    pcm = bytearray()
    for s in normalized:
        clamped = max(-1.0, min(1.0, s))
        pcm.extend(struct.pack("<h", int(round(clamped * 32767.0))))
    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(pcm)
    print(f"  wrote {os.path.basename(path)} ({len(samples) / SAMPLE_RATE * 1000:.0f} ms)")


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate Standard Simon sound pack WAVs.")
    parser.add_argument("out_dir", help="Output directory (e.g. app/src/main/res/raw)")
    args = parser.parse_args()
    os.makedirs(args.out_dir, exist_ok=True)
    print(f"Generating Standard pack into {args.out_dir}")
    for color, freq in NOTES_HZ.items():
        write_wav(
            os.path.join(args.out_dir, f"standard_{color}_tone.wav"),
            synthesize_button_tone(freq),
        )
    write_wav(
        os.path.join(args.out_dir, "standard_error_tone.wav"),
        synthesize_error_tone(),
    )


if __name__ == "__main__":
    main()
