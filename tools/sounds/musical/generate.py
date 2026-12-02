#!/usr/bin/env python3
"""
Musical sound pack generator for Memory Lights (pure Python stdlib).

Warm acoustic/electric piano-style pentatonic tones featuring a soft 5 ms
felt-hammer transient, 6 decaying harmonics, subtle +0.18% second-string chorus
detune, and a 420 ms natural tail so any sequence stays lush and consonant.

Mapping:
    GREEN  = C5  (523.25 Hz)
    RED    = E5  (659.25 Hz)
    YELLOW = G5  (783.99 Hz)
    BLUE   = A5  (880.00 Hz)
    PURPLE = D5  (587.33 Hz)
    ORANGE = F#5 (739.99 Hz)
    ERROR  = C5 + Db5 minor-2nd piano cluster (dissonant)

Output: 44100 Hz mono 16-bit PCM, DC-removed and peak-normalized to -1.0 dBFS.
        420 ms per file. Zero external dependencies (Python standard library only).

Usage:
    python3 tools/sounds/musical/generate.py app/src/main/res/raw
"""

import argparse
import math
import os
import struct
import wave

SAMPLE_RATE = 44100
DURATION_S = 0.42
PEAK_DBFS = -1.0

NOTES = {
    "green": 523.25,
    "red": 659.25,
    "yellow": 783.99,
    "blue": 880.00,
    "purple": 587.33,
    "orange": 739.99,
}

# 6 piano harmonics: (harmonic_num, amplitude, exponential_decay_rate)
PIANO_HARMONICS = (
    (1, 1.00, 3.6),
    (2, 0.42, 5.2),
    (3, 0.22, 7.5),
    (4, 0.11, 10.5),
    (5, 0.055, 14.0),
    (6, 0.025, 18.0),
)


def smooth_envelope(idx: int, total: int, attack_s: float, release_s: float) -> float:
    attack_n = max(1, int(attack_s * SAMPLE_RATE))
    release_n = max(1, int(release_s * SAMPLE_RATE))
    if idx < attack_n:
        return 0.5 * (1.0 - math.cos(math.pi * idx / attack_n))
    rem = total - 1 - idx
    if rem < release_n:
        return 0.5 * (1.0 - math.cos(math.pi * rem / release_n))
    return 1.0


def piano_tone(freq_hz: float, duration_s: float = DURATION_S) -> list[float]:
    n = int(duration_s * SAMPLE_RATE)
    two_pi = 2.0 * math.pi
    detuned_freq = freq_hz * 1.0018  # +0.18% second-string chorus shimmer
    lfsr = 0x7B21
    lp_noise = 0.0
    samples: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = smooth_envelope(i, n, attack_s=0.004, release_s=0.14)

        # Soft 5 ms felt-hammer attack transient
        bit = ((lfsr >> 0) ^ (lfsr >> 2) ^ (lfsr >> 3) ^ (lfsr >> 5)) & 1
        lfsr = (lfsr >> 1) | (bit << 15)
        raw = 1.0 if (lfsr & 1) else -1.0
        lp_noise = lp_noise + 0.18 * (raw - lp_noise)
        hammer = lp_noise * 0.10 * math.exp(-t * 280.0)

        val = hammer
        for h_num, amp, h_decay in PIANO_HARMONICS:
            h_env = math.exp(-t * h_decay)
            val += amp * h_env * (
                0.78 * math.sin(two_pi * freq_hz * h_num * t)
                + 0.22 * math.sin(two_pi * detuned_freq * h_num * t)
            )
        samples.append(val * env)
    return samples


def error_tone(duration_s: float = 0.44) -> list[float]:
    """C5 + Db5 minor-2nd piano cluster, deliberately dissonant."""
    n = int(duration_s * SAMPLE_RATE)
    two_pi = 2.0 * math.pi
    c5 = 523.25
    db5 = 554.37
    samples: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = smooth_envelope(i, n, attack_s=0.004, release_s=0.12) * math.exp(-t * 4.5)
        val = (
            0.60 * math.sin(two_pi * c5 * t)
            + 0.60 * math.sin(two_pi * db5 * t)
            + 0.24 * math.sin(two_pi * 2.0 * c5 * t) * math.exp(-t * 8.0)
            + 0.20 * math.sin(two_pi * 2.0 * db5 * t) * math.exp(-t * 8.0)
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
    parser = argparse.ArgumentParser(description="Generate Musical sound pack WAVs.")
    parser.add_argument("out_dir", help="Output directory (e.g. app/src/main/res/raw)")
    args = parser.parse_args()
    os.makedirs(args.out_dir, exist_ok=True)
    print(f"Generating Musical pack into {args.out_dir}")
    for color, freq in NOTES.items():
        write_wav(os.path.join(args.out_dir, f"musical_{color}_tone.wav"), piano_tone(freq))
    write_wav(os.path.join(args.out_dir, "musical_error_tone.wav"), error_tone())


if __name__ == "__main__":
    main()
