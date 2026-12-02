#!/usr/bin/env python3
"""
Universal event and tactile SFX generator for Memory Lights.

Synthesizes 5 non-pack gameplay sound effects using pure Python stdlib:
    sfx_pad_click.wav     (~28 ms)  - Crisp dome-switch micro-click on player tap
    sfx_level_up.wav      (~340 ms) - Ascending major triad chime on round clear
    sfx_speed_up.wav      (~380 ms) - Energetic rising synth pulse on speed tier up
    sfx_high_score.wav    (~750 ms) - Shimmering celebration arpeggio fanfare
    sfx_blitz_victory.wav (~820 ms) - Triumphant Speed Blitz completion fanfare

Output: 44100 Hz mono 16-bit PCM, DC-removed and peak-normalized to -1.0 dBFS.
Zero external dependencies (Python standard library only).

Usage:
    python3 tools/sounds/sfx/generate.py app/src/main/res/raw
"""

import argparse
import math
import os
import struct
import wave

SAMPLE_RATE = 44100
PEAK_DBFS = -1.0


def smooth_envelope(idx: int, total: int, attack_s: float, release_s: float) -> float:
    attack_n = max(1, int(attack_s * SAMPLE_RATE))
    release_n = max(1, int(release_s * SAMPLE_RATE))
    if idx < attack_n:
        return 0.5 * (1.0 - math.cos(math.pi * idx / attack_n))
    rem = total - 1 - idx
    if rem < release_n:
        return 0.5 * (1.0 - math.cos(math.pi * rem / release_n))
    return 1.0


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
    cleaned = normalize_peak(remove_dc(samples))
    pcm = bytearray()
    for s in cleaned:
        clamped = max(-1.0, min(1.0, s))
        pcm.extend(struct.pack("<h", int(round(clamped * 32767.0))))
    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(pcm)
    print(f"  wrote {os.path.basename(path)} ({len(samples) / SAMPLE_RATE * 1000:.0f} ms)")


def synth_pad_click(duration_s: float = 0.028) -> list[float]:
    """Crisp tactile dome-switch micro-click (pseudo-noise transient + damped 1.8 kHz body)."""
    n = int(duration_s * SAMPLE_RATE)
    two_pi = 2.0 * math.pi
    lfsr = 0x5A3D
    noise_lp = 0.0
    samples: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        # Deterministic LFSR transient smoothed slightly for a crisp tactile snap
        bit = ((lfsr >> 0) ^ (lfsr >> 2) ^ (lfsr >> 3) ^ (lfsr >> 5)) & 1
        lfsr = (lfsr >> 1) | (bit << 15)
        raw_noise = 1.0 if (lfsr & 1) else -1.0
        noise_lp = noise_lp + 0.35 * (raw_noise - noise_lp)
        transient = noise_lp * math.exp(-t * 320.0) * 0.55

        # Damped resonant switch body sweeping subtly 2.1 kHz -> 1.6 kHz
        freq = 1600.0 + 500.0 * math.exp(-t * 250.0)
        body = math.sin(two_pi * freq * t) * math.exp(-t * 165.0) * 0.85
        sub = math.sin(two_pi * 420.0 * t) * math.exp(-t * 190.0) * 0.30

        env = smooth_envelope(i, n, attack_s=0.0015, release_s=0.012)
        samples.append((transient + body + sub) * env)
    return samples


def synth_note_chime(freq_hz: float, length_s: float, decay_rate: float = 11.0) -> list[float]:
    n = int(length_s * SAMPLE_RATE)
    two_pi = 2.0 * math.pi
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = smooth_envelope(i, n, attack_s=0.004, release_s=min(0.08, length_s * 0.35))
        decay = math.exp(-t * decay_rate)
        val = (
            1.00 * math.sin(two_pi * freq_hz * t)
            + 0.35 * math.sin(two_pi * freq_hz * 2.0 * t) * math.exp(-t * 16.0)
            + 0.14 * math.sin(two_pi * freq_hz * 3.0 * t) * math.exp(-t * 24.0)
        )
        out.append(val * env * decay)
    return out


def mix_notes(total_s: float, events: list[tuple[float, float, float, float, float]]) -> list[float]:
    """Mix (start_s, freq_hz, dur_s, gain, decay_rate) events into a single buffer."""
    total_n = int(total_s * SAMPLE_RATE)
    buf = [0.0] * total_n
    for start_s, freq_hz, dur_s, gain, decay_rate in events:
        start_idx = int(start_s * SAMPLE_RATE)
        tone = synth_note_chime(freq_hz, dur_s, decay_rate=decay_rate)
        for j, sample in enumerate(tone):
            idx = start_idx + j
            if 0 <= idx < total_n:
                buf[idx] += sample * gain
    return buf


def synth_level_up() -> list[float]:
    """Ascending C5 -> E5 -> G5 major triad chime (~340 ms)."""
    return mix_notes(
        0.34,
        [
            (0.00, 523.25, 0.16, 0.70, 12.0),  # C5
            (0.065, 659.25, 0.18, 0.80, 11.0),  # E5
            (0.130, 783.99, 0.21, 0.95, 9.5),   # G5
        ],
    )


def synth_speed_up() -> list[float]:
    """Energetic rising synth pulse G4 -> D5 -> G5 with bright octave glide (~380 ms)."""
    total_s = 0.38
    total_n = int(total_s * SAMPLE_RATE)
    two_pi = 2.0 * math.pi
    buf = [0.0] * total_n

    # Rising pulse steps
    steps = [
        (0.00, 392.00, 0.12, 0.75),   # G4
        (0.08, 587.33, 0.13, 0.85),   # D5
        (0.16, 783.99, 0.22, 1.00),   # G5
    ]
    for start_s, f_base, dur_s, gain in steps:
        start_idx = int(start_s * SAMPLE_RATE)
        n = int(dur_s * SAMPLE_RATE)
        phase = 0.0
        for i in range(n):
            t = i / SAMPLE_RATE
            frac = i / max(1, n - 1)
            inst_f = f_base * (1.0 + 0.04 * frac)
            phase += two_pi * inst_f / SAMPLE_RATE
            env = smooth_envelope(i, n, attack_s=0.003, release_s=0.06) * math.exp(-t * 7.5)
            val = (
                0.70 * math.sin(phase)
                + 0.30 * math.sin(2.0 * phase)
                + 0.15 * math.sin(3.0 * phase) * math.exp(-t * 14.0)
            )
            idx = start_idx + i
            if idx < total_n:
                buf[idx] += val * env * gain
    return buf


def synth_high_score() -> list[float]:
    """Warm shimmering celebration arpeggio fanfare C5 -> E5 -> G5 -> B5 -> C6 (~750 ms)."""
    events = [
        (0.00, 523.25, 0.26, 0.65, 6.5),   # C5
        (0.08, 659.25, 0.28, 0.70, 6.0),   # E5
        (0.16, 783.99, 0.32, 0.75, 5.5),   # G5
        (0.24, 987.77, 0.35, 0.78, 5.0),   # B5
        (0.32, 1046.50, 0.43, 0.95, 4.2),  # C6
        # Warm chorus shimmer octave/fifth tail
        (0.32, 1049.20, 0.43, 0.35, 4.5),
        (0.32, 523.25, 0.43, 0.45, 4.5),
    ]
    return mix_notes(0.75, events)


def synth_blitz_victory() -> list[float]:
    """Triumphant Speed Blitz completion fanfare G4 -> C5 -> E5 -> G5 -> C6 (~820 ms)."""
    events = [
        (0.00, 392.00, 0.20, 0.65, 8.0),   # G4
        (0.07, 523.25, 0.22, 0.72, 7.5),   # C5
        (0.14, 659.25, 0.24, 0.78, 7.0),   # E5
        (0.22, 783.99, 0.28, 0.85, 6.0),   # G5
        (0.32, 1046.50, 0.50, 1.00, 3.8),  # C6
        # Final chord bloom (C5 + E5 + G5 + C6 shimmer)
        (0.32, 523.25, 0.50, 0.48, 4.2),
        (0.32, 659.25, 0.50, 0.42, 4.4),
        (0.32, 783.99, 0.50, 0.40, 4.5),
        (0.32, 1049.10, 0.50, 0.30, 4.2),
    ]
    return mix_notes(0.82, events)


GENERATORS = {
    "sfx_pad_click": synth_pad_click,
    "sfx_level_up": synth_level_up,
    "sfx_speed_up": synth_speed_up,
    "sfx_high_score": synth_high_score,
    "sfx_blitz_victory": synth_blitz_victory,
}


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate Memory Lights event SFX WAVs.")
    parser.add_argument("out_dir", help="Output directory (e.g. app/src/main/res/raw)")
    args = parser.parse_args()
    os.makedirs(args.out_dir, exist_ok=True)
    print(f"Generating event SFX into {args.out_dir}")
    for name, gen in GENERATORS.items():
        write_wav(os.path.join(args.out_dir, f"{name}.wav"), gen())


if __name__ == "__main__":
    main()
