#!/usr/bin/env python3
"""Deterministic procedural horror SFX generator for Haunted Dorm (pure Python stdlib).

Generates 36 distinct mono 16-bit 22050 Hz PCM WAV files in app/src/main/res/raw/
for match start, countdown, sleep/lock, build, upgrades, turret/tech attacks,
ghost door scratches, door breaks, ghost roars, ghost skills, alarms, eliminations,
repair, coins, victory, and defeat.
"""

from __future__ import annotations

import argparse
import math
import random
import struct
import wave
from pathlib import Path
from typing import Callable

SAMPLE_RATE = 22050
TWO_PI = 2.0 * math.pi


def clamp(x: float, lo: float = -1.0, hi: float = 1.0) -> float:
    return lo if x < lo else (hi if x > hi else x)


def soft_clip(samples: list[float], drive: float = 1.8) -> list[float]:
    norm = math.tanh(drive) if drive > 0 else 1.0
    return [math.tanh(x * drive) / norm for x in samples]


def biquad_filter(
    samples: list[float],
    mode: str,
    cutoff_hz: float,
    q: float = 0.707,
) -> list[float]:
    """Direct Form II Transposed biquad filter (lowpass, highpass, bandpass)."""
    freq = max(20.0, min(cutoff_hz, SAMPLE_RATE * 0.45))
    omega = TWO_PI * freq / SAMPLE_RATE
    sn = math.sin(omega)
    cs = math.cos(omega)
    alpha = sn / (2.0 * max(0.1, q))

    if mode == "lowpass":
        b0 = (1.0 - cs) * 0.5
        b1 = 1.0 - cs
        b2 = (1.0 - cs) * 0.5
    elif mode == "highpass":
        b0 = (1.0 + cs) * 0.5
        b1 = -(1.0 + cs)
        b2 = (1.0 + cs) * 0.5
    elif mode == "bandpass":
        b0 = alpha
        b1 = 0.0
        b2 = -alpha
    else:
        raise ValueError(f"Unsupported biquad mode: {mode}")

    a0 = 1.0 + alpha
    a1 = -2.0 * cs
    a2 = 1.0 - alpha

    b0 /= a0
    b1 /= a0
    b2 /= a0
    a1 /= a0
    a2 /= a0

    z1 = 0.0
    z2 = 0.0
    out = [0.0] * len(samples)
    for i, x in enumerate(samples):
        y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        out[i] = y
    return out


def add_reverb(
    samples: list[float],
    wet: float = 0.28,
    decay: float = 0.42,
) -> list[float]:
    """Multi-tap damped dark hallway reverb with prime tap delays (~29, 47, 79, 127 ms)."""
    tap_ms = (29.0, 47.0, 79.0, 127.0)
    tap_delays = [max(1, int(SAMPLE_RATE * ms / 1000.0)) for ms in tap_ms]
    tap_gains = [decay * g for g in (0.65, 0.50, 0.36, 0.24)]

    n = len(samples)
    wet_buf = [0.0] * n
    for delay, gain in zip(tap_delays, tap_gains):
        lp = 0.0
        for i in range(delay, n):
            # One-pole lowpass damping inside tap feed + mild feedback
            inp = samples[i - delay] + wet_buf[i - delay] * 0.25
            lp += 0.32 * (inp - lp)
            wet_buf[i] += lp * gain

    dry = 1.0 - min(0.5, wet * 0.4)
    return [dry * s + wet * w for s, w in zip(samples, wet_buf)]


def remove_dc_and_fade(
    samples: list[float],
    fade_in_ms: float = 4.0,
    fade_out_ms: float = 8.0,
) -> list[float]:
    n = len(samples)
    if n == 0:
        return samples
    mean = sum(samples) / n
    out = [s - mean for s in samples]

    fade_in_n = min(n // 4, max(1, int(SAMPLE_RATE * fade_in_ms / 1000.0)))
    fade_out_n = min(n // 3, max(1, int(SAMPLE_RATE * fade_out_ms / 1000.0)))
    for i in range(fade_in_n):
        out[i] *= i / fade_in_n
    for i in range(fade_out_n):
        idx = n - 1 - i
        out[idx] *= i / fade_out_n
    return out


def normalize_peak(samples: list[float], target_peak: float = 0.85) -> list[float]:
    peak = max((abs(s) for s in samples), default=0.0)
    if peak < 1e-9:
        return [0.0] * len(samples)
    scale = target_peak / peak
    return [clamp(s * scale, -1.0, 1.0) for s in samples]


def finalize(
    samples: list[float],
    target_peak: float = 0.85,
    fade_in_ms: float = 4.0,
    fade_out_ms: float = 8.0,
) -> list[float]:
    cleaned = remove_dc_and_fade(samples, fade_in_ms=fade_in_ms, fade_out_ms=fade_out_ms)
    return normalize_peak(cleaned, target_peak=target_peak)


def make_noise(n: int, rng: random.Random) -> list[float]:
    return [rng.uniform(-1.0, 1.0) for _ in range(n)]


def synth_sine_sweep(
    duration: float,
    start_hz: float,
    end_hz: float,
    amp: float = 1.0,
    exp_decay: float = 0.0,
) -> list[float]:
    n = int(SAMPLE_RATE * duration)
    out = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / n
        freq = start_hz + (end_hz - start_hz) * t
        phase += TWO_PI * freq / SAMPLE_RATE
        env = math.exp(-t * exp_decay) if exp_decay > 0.0 else 1.0
        out[i] = math.sin(phase) * env * amp
    return out


def mix_into(dst: list[float], src: list[float], offset_sec: float = 0.0, gain: float = 1.0) -> None:
    start = int(offset_sec * SAMPLE_RATE)
    for i, s in enumerate(src):
        idx = start + i
        if 0 <= idx < len(dst):
            dst[idx] += s * gain


# ---------------------------------------------------------------------------
# Sound Generators (36 total)
# ---------------------------------------------------------------------------

def gen_start_bell() -> list[float]:
    rng = random.Random(101)
    dur = 1.02
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Midnight blackout inharmonic bronze bell + tritone overtones + sub drone
    partials = [
        (164.81, 0.55, 2.3),
        (233.08, 0.42, 2.8),  # tritone clash
        (332.5, 0.30, 3.6),
        (468.0, 0.22, 4.4),
        (742.0, 0.14, 5.8),
        (68.0, 0.45, 1.5),   # dark sub-drone
    ]
    for freq, amp, dec in partials:
        phase = rng.uniform(0.0, TWO_PI)
        for i in range(n):
            t = i / SAMPLE_RATE
            vib = 1.0 + 0.004 * math.sin(TWO_PI * 3.8 * t)
            phase += TWO_PI * freq * vib / SAMPLE_RATE
            out[i] += math.sin(phase) * math.exp(-t * dec) * amp
    # Initial striker transient
    strike = biquad_filter(make_noise(int(SAMPLE_RATE * 0.05), rng), "bandpass", 1400.0, q=1.5)
    for i, s in enumerate(strike):
        out[i] += s * math.exp(-i / (SAMPLE_RATE * 0.012)) * 0.5
    out = add_reverb(out, wet=0.36, decay=0.48)
    return finalize(out, target_peak=0.86, fade_in_ms=3.0, fade_out_ms=25.0)


def gen_start_wind() -> list[float]:
    rng = random.Random(102)
    dur = 1.00
    n = int(SAMPLE_RATE * dur)
    noise = make_noise(n, rng)
    # Cold hallway wind sweep
    wind1 = biquad_filter(noise, "bandpass", 420.0, q=2.8)
    wind2 = biquad_filter(noise, "bandpass", 920.0, q=3.5)
    out = [0.0] * n
    for i in range(n):
        t = i / n
        swell = math.sin(math.pi * t) ** 0.75
        gust = 0.65 + 0.35 * math.sin(TWO_PI * 2.2 * t)
        out[i] = (wind1[i] * 0.8 + wind2[i] * 0.45) * swell * gust
    # Creaky dorm door groan + minor-2nd ghost pad
    phase_creak = 0.0
    pad_a, pad_b = 0.0, 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        # Creak around 0.15..0.65s
        if 0.12 <= t <= 0.68:
            ct = (t - 0.12) / 0.56
            creak_f = 195.0 + 75.0 * math.sin(ct * 11.0) - 45.0 * ct
            phase_creak += TWO_PI * creak_f / SAMPLE_RATE
            creak_env = math.sin(math.pi * ct) * (0.6 + 0.4 * math.sin(TWO_PI * 28.0 * ct))
            out[i] += math.tanh(math.sin(phase_creak) * 2.1) * creak_env * 0.24
        pad_a += TWO_PI * 146.83 / SAMPLE_RATE
        pad_b += TWO_PI * 155.56 / SAMPLE_RATE  # minor 2nd tension
        p_env = math.sin(math.pi * (t / dur)) * 0.18
        out[i] += (math.sin(pad_a) + math.sin(pad_b)) * p_env
    out = add_reverb(out, wet=0.35, decay=0.46)
    return finalize(out, target_peak=0.84, fade_in_ms=10.0, fade_out_ms=30.0)


def gen_start_heartbeat() -> list[float]:
    rng = random.Random(103)
    dur = 1.00
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Double sub-bass heartbeat at t=0.05s and t=0.28s
    for offset, f_hi, f_lo, gain in [(0.04, 92.0, 38.0, 0.95), (0.27, 84.0, 34.0, 0.78)]:
        thump = synth_sine_sweep(0.18, f_hi, f_lo, amp=gain, exp_decay=6.5)
        mix_into(out, thump, offset_sec=offset)
    # Detuned eerie music-box tritone 3-note motif
    notes = [(0.22, 587.33), (0.48, 830.61), (0.72, 554.37)]
    for offset, freq in notes:
        m_len = int(SAMPLE_RATE * 0.28)
        p1, p2 = 0.0, 0.0
        note_buf = [0.0] * m_len
        for i in range(m_len):
            t = i / SAMPLE_RATE
            p1 += TWO_PI * freq / SAMPLE_RATE
            p2 += TWO_PI * (freq * 1.012) / SAMPLE_RATE  # eerie detune
            env = math.exp(-t * 9.5)
            note_buf[i] = (math.sin(p1) + 0.6 * math.sin(p2) + 0.25 * math.sin(p1 * 2.0)) * env * 0.28
        mix_into(out, note_buf, offset_sec=offset)
    # Subtle cold air bed
    hiss = biquad_filter(make_noise(n, rng), "lowpass", 650.0)
    for i in range(n):
        out[i] += hiss[i] * 0.04
    out = add_reverb(out, wet=0.32, decay=0.45)
    return finalize(out, target_peak=0.85, fade_in_ms=4.0, fade_out_ms=25.0)


def gen_countdown_tick() -> list[float]:
    rng = random.Random(201)
    dur = 0.24
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Antique hallway clock click + ominous low heartbeat pulse
    click = biquad_filter(make_noise(int(SAMPLE_RATE * 0.03), rng), "bandpass", 2400.0, q=3.2)
    for i, s in enumerate(click):
        out[i] += s * math.exp(-i / (SAMPLE_RATE * 0.004)) * 0.9
    wood = synth_sine_sweep(0.06, 980.0, 620.0, amp=0.45, exp_decay=12.0)
    mix_into(out, wood, 0.0)
    pulse = synth_sine_sweep(0.18, 95.0, 42.0, amp=0.65, exp_decay=8.5)
    mix_into(out, pulse, 0.015)
    out = add_reverb(out, wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.84, fade_in_ms=2.0, fade_out_ms=10.0)


def gen_sleep_lock_1() -> list[float]:
    rng = random.Random(301)
    dur = 0.42
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Iron deadbolt clank at 0.02s and 0.11s
    for off, f0 in [(0.01, 1450.0), (0.10, 1820.0)]:
        clank = biquad_filter(make_noise(int(SAMPLE_RATE * 0.06), rng), "bandpass", f0, q=4.0)
        for i, s in enumerate(clank):
            idx = int(off * SAMPLE_RATE) + i
            if idx < n:
                out[idx] += s * math.exp(-i / (SAMPLE_RATE * 0.010)) * 0.75
        ring = synth_sine_sweep(0.08, f0 * 0.75, f0 * 0.68, amp=0.35, exp_decay=10.0)
        mix_into(out, ring, off)
    # Creaky bed spring groan 0.16..0.39s
    p = 0.0
    for i in range(int(0.16 * SAMPLE_RATE), n):
        t = (i - int(0.16 * SAMPLE_RATE)) / (SAMPLE_RATE * 0.26)
        freq = 280.0 - 95.0 * t + 18.0 * math.sin(TWO_PI * 16.0 * t)
        p += TWO_PI * freq / SAMPLE_RATE
        env = math.sin(math.pi * min(1.0, t)) * math.exp(-t * 2.0)
        out[i] += math.tanh(math.sin(p) * 1.8) * env * 0.28
    out = add_reverb(out, wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.84, fade_in_ms=3.0, fade_out_ms=12.0)


def gen_sleep_lock_2() -> list[float]:
    rng = random.Random(302)
    dur = 0.42
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Muffled dorm door shut + heavy bolt lock + faint eerie harmonic
    slam = biquad_filter(make_noise(int(SAMPLE_RATE * 0.12), rng), "lowpass", 360.0)
    for i, s in enumerate(slam):
        out[i] += s * math.exp(-i / (SAMPLE_RATE * 0.025)) * 0.9
    thud = synth_sine_sweep(0.14, 140.0, 48.0, amp=0.85, exp_decay=9.0)
    mix_into(out, thud, 0.0)
    bolt = biquad_filter(make_noise(int(SAMPLE_RATE * 0.05), rng), "bandpass", 2200.0, q=4.5)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.008)) * 0.65 for i, s in enumerate(bolt)], 0.15)
    eerie = synth_sine_sweep(0.24, 311.13, 293.66, amp=0.18, exp_decay=4.0)
    mix_into(out, eerie, 0.16)
    out = add_reverb(out, wet=0.25, decay=0.36)
    return finalize(out, target_peak=0.84, fade_in_ms=3.0, fade_out_ms=12.0)


def gen_build_1() -> list[float]:
    rng = random.Random(401)
    dur = 0.30
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Heavy dark wood/stone thud + metallic latch click
    thud = synth_sine_sweep(0.16, 175.0, 52.0, amp=0.90, exp_decay=9.5)
    mix_into(out, thud, 0.0)
    wood_noise = biquad_filter(make_noise(int(SAMPLE_RATE * 0.09), rng), "bandpass", 420.0, q=1.8)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.018)) * 0.55 for i, s in enumerate(wood_noise)], 0.0)
    latch = synth_sine_sweep(0.08, 1280.0, 860.0, amp=0.36, exp_decay=14.0)
    mix_into(out, latch, 0.09)
    out = add_reverb(out, wet=0.18, decay=0.30)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=10.0)


def gen_build_2() -> list[float]:
    rng = random.Random(402)
    dur = 0.30
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Quick metallic ratchet ticks + hollow mechanical lock
    for off, f in [(0.0, 1550.0), (0.055, 1850.0), (0.11, 2150.0)]:
        tick = biquad_filter(make_noise(int(SAMPLE_RATE * 0.028), rng), "bandpass", f, q=3.5)
        mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.006)) * 0.65 for i, s in enumerate(tick)], off)
    lock = synth_sine_sweep(0.14, 240.0, 78.0, amp=0.75, exp_decay=9.0)
    mix_into(out, lock, 0.13)
    chime = synth_sine_sweep(0.12, 660.0, 650.0, amp=0.22, exp_decay=7.5)
    mix_into(out, chime, 0.14)
    out = add_reverb(out, wet=0.20, decay=0.30)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=10.0)


def gen_upgrade_1() -> list[float]:
    rng = random.Random(501)
    dur = 0.45
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Dark arcane power-up: low thump + ascending minor-triad ghostly bell shimmer
    mix_into(out, synth_sine_sweep(0.14, 150.0, 58.0, amp=0.72, exp_decay=8.0), 0.0)
    notes = [(0.02, 329.63), (0.11, 392.00), (0.20, 493.88), (0.29, 659.25)]
    for off, f in notes:
        seg = synth_sine_sweep(0.18, f, f * 1.006, amp=0.34, exp_decay=6.5)
        over = synth_sine_sweep(0.14, f * 2.01, f * 2.0, amp=0.14, exp_decay=8.5)
        mix_into(out, seg, off)
        mix_into(out, over, off)
    air = biquad_filter(make_noise(n, rng), "bandpass", 1800.0, q=2.5)
    for i in range(n):
        t = i / n
        out[i] += air[i] * math.sin(math.pi * t) * 0.08
    out = add_reverb(out, wet=0.28, decay=0.40)
    return finalize(out, target_peak=0.85, fade_in_ms=3.0, fade_out_ms=14.0)


def gen_upgrade_2() -> list[float]:
    rng = random.Random(502)
    dur = 0.45
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Iron reinforcement clang + ascending coil charge + crisp chime
    clang = biquad_filter(make_noise(int(SAMPLE_RATE * 0.08), rng), "bandpass", 1600.0, q=3.8)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.015)) * 0.6 for i, s in enumerate(clang)], 0.0)
    mix_into(out, synth_sine_sweep(0.28, 220.0, 740.0, amp=0.42, exp_decay=3.2), 0.03)
    mix_into(out, synth_sine_sweep(0.18, 880.0, 880.0, amp=0.38, exp_decay=6.0), 0.23)
    mix_into(out, synth_sine_sweep(0.16, 1318.5, 1318.5, amp=0.22, exp_decay=7.0), 0.26)
    out = add_reverb(out, wet=0.26, decay=0.38)
    return finalize(out, target_peak=0.85, fade_in_ms=3.0, fade_out_ms=14.0)


def gen_upgrade_3() -> list[float]:
    rng = random.Random(503)
    dur = 0.45
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Ritual bronze bell harmonic rise + spectral whoosh + dark bass pulse
    mix_into(out, synth_sine_sweep(0.20, 110.0, 55.0, amp=0.65, exp_decay=6.5), 0.0)
    for off, f in [(0.03, 293.66), (0.13, 440.00), (0.23, 587.33)]:
        bell = synth_sine_sweep(0.22, f, f * 0.995, amp=0.36, exp_decay=5.5)
        bell_h = synth_sine_sweep(0.18, f * 2.41, f * 2.40, amp=0.14, exp_decay=7.5)
        mix_into(out, bell, off)
        mix_into(out, bell_h, off)
    whoosh = biquad_filter(make_noise(n, rng), "bandpass", 1200.0, q=1.8)
    for i in range(n):
        t = i / n
        out[i] += whoosh[i] * (t * (1.0 - t) * 4.0) * 0.16
    out = add_reverb(out, wet=0.30, decay=0.42)
    return finalize(out, target_peak=0.85, fade_in_ms=3.0, fade_out_ms=14.0)


def gen_upgrade_max() -> list[float]:
    rng = random.Random(510)
    dur = 0.65
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Heavy sub-gong + shimmering dark-sacred chord + hall reverb tail
    mix_into(out, synth_sine_sweep(0.32, 130.0, 44.0, amp=0.85, exp_decay=4.8), 0.0)
    chord_freqs = [293.66, 440.00, 523.25, 659.25, 880.00]
    for idx, f in enumerate(chord_freqs):
        off = idx * 0.045
        tone = synth_sine_sweep(0.45, f, f * 1.004, amp=0.32, exp_decay=3.6)
        shimmer = synth_sine_sweep(0.35, f * 2.01, f * 2.0, amp=0.12, exp_decay=5.0)
        mix_into(out, tone, off)
        mix_into(out, shimmer, off)
    spark = biquad_filter(make_noise(n, rng), "highpass", 2800.0)
    for i in range(n):
        t = i / n
        out[i] += spark[i] * math.exp(-t * 5.0) * 0.12
    out = add_reverb(out, wet=0.35, decay=0.46)
    return finalize(out, target_peak=0.86, fade_in_ms=4.0, fade_out_ms=20.0)


def gen_turret_1() -> list[float]:
    rng = random.Random(601)
    dur = 0.16
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    mix_into(out, synth_sine_sweep(0.13, 520.0, 125.0, amp=0.78, exp_decay=10.0), 0.0)
    crack = biquad_filter(make_noise(n, rng), "bandpass", 1900.0, q=2.0)
    for i in range(n):
        out[i] += crack[i] * math.exp(-(i / n) * 12.0) * 0.55
    out = soft_clip(out, drive=1.5)
    return finalize(out, target_peak=0.82, fade_in_ms=2.0, fade_out_ms=8.0)


def gen_turret_2() -> list[float]:
    rng = random.Random(602)
    dur = 0.16
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Spectral plasma FM zap + mechanical snap
    p_car, p_mod = 0.0, 0.0
    for i in range(n):
        t = i / n
        f_car = 780.0 - 590.0 * (t ** 0.7)
        f_mod = 210.0 - 90.0 * t
        p_mod += TWO_PI * f_mod / SAMPLE_RATE
        p_car += TWO_PI * (f_car + 180.0 * math.sin(p_mod)) / SAMPLE_RATE
        out[i] = math.sin(p_car) * math.exp(-t * 8.5) * 0.75
    snap = biquad_filter(make_noise(int(SAMPLE_RATE * 0.04), rng), "highpass", 1500.0)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.008)) * 0.45 for i, s in enumerate(snap)], 0.0)
    return finalize(out, target_peak=0.82, fade_in_ms=2.0, fade_out_ms=8.0)


def gen_turret_3() -> list[float]:
    rng = random.Random(603)
    dur = 0.16
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Deeper crossfire shot + metallic resonance
    mix_into(out, synth_sine_sweep(0.14, 380.0, 92.0, amp=0.85, exp_decay=9.0), 0.0)
    mix_into(out, synth_sine_sweep(0.10, 1120.0, 740.0, amp=0.28, exp_decay=12.0), 0.0)
    puff = biquad_filter(make_noise(n, rng), "bandpass", 1100.0, q=1.7)
    for i in range(n):
        out[i] += puff[i] * math.exp(-(i / n) * 11.0) * 0.45
    return finalize(out, target_peak=0.82, fade_in_ms=2.0, fade_out_ms=8.0)


def gen_tech_1() -> list[float]:
    rng = random.Random(611)
    dur = 0.36
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # High-voltage Tesla/EMP crackling electric arc
    noise = biquad_filter(make_noise(n, rng), "bandpass", 2800.0, q=2.2)
    p = 0.0
    for i in range(n):
        t = i / n
        f = 180.0 + 95.0 * math.sin(TWO_PI * 22.0 * t)
        p += TWO_PI * f / SAMPLE_RATE
        buzz = math.tanh(math.sin(p) * 3.5)
        gate = 1.0 if ((i // 260 + rng.randint(0, 2)) % 3 != 0) else 0.25
        env = math.exp(-t * 4.5)
        out[i] = (buzz * 0.48 + noise[i] * 0.72 * gate) * env
    out = add_reverb(soft_clip(out, 1.7), wet=0.22, decay=0.35)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=12.0)


def gen_tech_2() -> list[float]:
    rng = random.Random(612)
    dur = 0.36
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Guillotine razor metallic slash sweep + heavy cleave thud
    sweep = biquad_filter(make_noise(int(SAMPLE_RATE * 0.22), rng), "bandpass", 3200.0, q=3.0)
    mix_into(out, [s * math.sin(math.pi * i / len(sweep)) * 0.75 for i, s in enumerate(sweep)], 0.0)
    ring = synth_sine_sweep(0.24, 2400.0, 1480.0, amp=0.38, exp_decay=6.5)
    mix_into(out, ring, 0.02)
    cleave = synth_sine_sweep(0.18, 165.0, 46.0, amp=0.88, exp_decay=7.5)
    mix_into(out, cleave, 0.14)
    out = add_reverb(out, wet=0.24, decay=0.36)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=12.0)


def gen_tech_3() -> list[float]:
    rng = random.Random(613)
    dur = 0.36
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Barbed mine / talisman seal blast + sub detonation
    blast_n = biquad_filter(make_noise(n, rng), "lowpass", 1450.0)
    for i in range(n):
        t = i / n
        out[i] += blast_n[i] * math.exp(-t * 5.8) * 0.85
    mix_into(out, synth_sine_sweep(0.26, 210.0, 42.0, amp=0.92, exp_decay=6.0), 0.0)
    seal = synth_sine_sweep(0.16, 1180.0, 790.0, amp=0.28, exp_decay=8.5)
    mix_into(out, seal, 0.01)
    out = add_reverb(soft_clip(out, 1.8), wet=0.24, decay=0.36)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=12.0)


def gen_door_scratch_1() -> list[float]:
    rng = random.Random(701)
    dur = 0.32
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Sharp claw scrape (bandpass friction noise sweep) + door thud
    raw_n = make_noise(n, rng)
    scrape1 = biquad_filter(raw_n, "bandpass", 1650.0, q=3.8)
    scrape2 = biquad_filter(raw_n, "bandpass", 2850.0, q=4.5)
    for i in range(n):
        t = i / n
        env = math.sin(math.pi * min(1.0, t / 0.85)) * math.exp(-t * 2.5) if t < 0.85 else 0.0
        rasp = 0.65 + 0.35 * math.sin(TWO_PI * 46.0 * t)
        out[i] = (scrape1[i] * 0.7 + scrape2[i] * 0.55) * env * rasp
    mix_into(out, synth_sine_sweep(0.14, 140.0, 52.0, amp=0.75, exp_decay=8.5), 0.0)
    out = add_reverb(soft_clip(out, 1.6), wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=10.0)


def gen_door_scratch_2() -> list[float]:
    rng = random.Random(702)
    dur = 0.32
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Heavy double ghostly door pounding + frame rattle
    for off, gain in [(0.0, 0.92), (0.14, 0.78)]:
        thud = synth_sine_sweep(0.14, 130.0, 44.0, amp=gain, exp_decay=8.5)
        mix_into(out, thud, off)
        rattle = biquad_filter(make_noise(int(SAMPLE_RATE * 0.11), rng), "bandpass", 520.0, q=2.2)
        mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.025)) * gain * 0.65 for i, s in enumerate(rattle)], off)
    out = add_reverb(soft_clip(out, 1.7), wet=0.24, decay=0.35)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=10.0)


def gen_door_scratch_3() -> list[float]:
    rng = random.Random(703)
    dur = 0.32
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Double quick claw rake + low guttural snarl
    for off in (0.0, 0.12):
        seg_n = int(SAMPLE_RATE * 0.11)
        s = biquad_filter(make_noise(seg_n, rng), "bandpass", 2200.0, q=4.2)
        mix_into(out, [x * math.sin(math.pi * i / seg_n) * 0.8 for i, x in enumerate(s)], off)
    snarl = synth_sine_sweep(0.24, 118.0, 74.0, amp=0.55, exp_decay=4.0)
    snarl = soft_clip(snarl, drive=2.6)
    mix_into(out, snarl, 0.03)
    out = add_reverb(out, wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=10.0)


def gen_door_break_1() -> list[float]:
    rng = random.Random(711)
    dur = 0.72
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Wood/door shatter crash + splintering noise bursts + banshee screech
    mix_into(out, synth_sine_sweep(0.28, 165.0, 36.0, amp=0.95, exp_decay=5.2), 0.0)
    crash = biquad_filter(make_noise(n, rng), "lowpass", 2600.0)
    for i in range(n):
        t = i / n
        out[i] += crash[i] * math.exp(-t * 4.8) * 0.75
    for off in (0.04, 0.11, 0.19, 0.28):
        spl = biquad_filter(make_noise(int(SAMPLE_RATE * 0.07), rng), "bandpass", 2400.0, q=2.5)
        mix_into(out, [x * math.exp(-i / (SAMPLE_RATE * 0.018)) * 0.65 for i, x in enumerate(spl)], off)
    screech = synth_sine_sweep(0.45, 920.0, 410.0, amp=0.32, exp_decay=3.5)
    mix_into(out, soft_clip(screech, 2.0), 0.08)
    out = add_reverb(out, wet=0.32, decay=0.45)
    return finalize(out, target_peak=0.87, fade_in_ms=3.0, fade_out_ms=18.0)


def gen_door_break_2() -> list[float]:
    rng = random.Random(712)
    dur = 0.72
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Iron hinges wrenching + heavy crash + deep demonic growl
    wrench = synth_sine_sweep(0.18, 640.0, 980.0, amp=0.45, exp_decay=4.0)
    mix_into(out, soft_clip(wrench, 2.2), 0.0)
    mix_into(out, synth_sine_sweep(0.32, 145.0, 34.0, amp=0.95, exp_decay=4.5), 0.10)
    clang = biquad_filter(make_noise(int(SAMPLE_RATE * 0.35), rng), "bandpass", 1300.0, q=1.8)
    mix_into(out, [x * math.exp(-i / (SAMPLE_RATE * 0.09)) * 0.7 for i, x in enumerate(clang)], 0.10)
    growl = synth_sine_sweep(0.42, 110.0, 62.0, amp=0.55, exp_decay=2.8)
    mix_into(out, soft_clip(growl, 2.8), 0.18)
    out = add_reverb(out, wet=0.32, decay=0.44)
    return finalize(out, target_peak=0.87, fade_in_ms=3.0, fade_out_ms=18.0)


def gen_ghost_roar_1() -> list[float]:
    rng = random.Random(801)
    dur = 0.85
    n = int(SAMPLE_RATE * dur)
    # Deep distorted abyssal Dream-Hunter roar with dual vocal formants
    raw = [0.0] * n
    p1, p2, p_sub = 0.0, 0.0, 0.0
    for i in range(n):
        t = i / n
        f0 = 115.0 - 45.0 * (t ** 0.8) + 8.0 * math.sin(TWO_PI * 19.0 * t)
        p1 += TWO_PI * f0 / SAMPLE_RATE
        p2 += TWO_PI * (f0 * 1.498) / SAMPLE_RATE
        p_sub += TWO_PI * (f0 * 0.5) / SAMPLE_RATE
        # Saw-like rich harmonic source
        voice = (
            math.sin(p1)
            + 0.55 * math.sin(p1 * 2.0)
            + 0.35 * math.sin(p1 * 3.0)
            + 0.45 * math.sin(p2)
            + 0.50 * math.sin(p_sub)
        )
        env = min(1.0, t / 0.10) * math.exp(-max(0.0, t - 0.12) * 2.6)
        raw[i] = voice * env + rng.uniform(-0.18, 0.18) * env
    f1 = biquad_filter(raw, "bandpass", 360.0, q=2.2)
    f2 = biquad_filter(raw, "bandpass", 880.0, q=2.6)
    out = [0.75 * a + 0.55 * b + 0.30 * c for a, b, c in zip(f1, f2, raw)]
    out = add_reverb(soft_clip(out, 2.5), wet=0.34, decay=0.46)
    return finalize(out, target_peak=0.86, fade_in_ms=5.0, fade_out_ms=22.0)


def gen_ghost_roar_2() -> list[float]:
    rng = random.Random(802)
    dur = 0.85
    n = int(SAMPLE_RATE * dur)
    # Spectral wail/shriek descent with minor-2nd detune + sub rumble
    raw = [0.0] * n
    p1, p2, p_sub = 0.0, 0.0, 0.0
    for i in range(n):
        t = i / n
        f = 540.0 - 330.0 * (t ** 0.75) + 16.0 * math.sin(TWO_PI * 13.0 * t)
        p1 += TWO_PI * f / SAMPLE_RATE
        p2 += TWO_PI * (f * 1.059) / SAMPLE_RATE  # minor-2nd shriek clash
        p_sub += TWO_PI * 64.0 / SAMPLE_RATE
        env = min(1.0, t / 0.09) * math.exp(-max(0.0, t - 0.10) * 2.8)
        raw[i] = (math.sin(p1) + 0.85 * math.sin(p2) + 0.45 * math.sin(p_sub) + rng.uniform(-0.22, 0.22)) * env
    shriek = biquad_filter(raw, "bandpass", 920.0, q=1.6)
    out = [0.65 * s + 0.45 * r for s, r in zip(shriek, raw)]
    out = add_reverb(soft_clip(out, 2.2), wet=0.36, decay=0.48)
    return finalize(out, target_peak=0.86, fade_in_ms=5.0, fade_out_ms=22.0)


def gen_ghost_roar_3() -> list[float]:
    rng = random.Random(803)
    dur = 0.85
    n = int(SAMPLE_RATE * dur)
    # Guttural AM-fluttering monster snarl + rising eerie overtone
    raw = [0.0] * n
    p1, p_over = 0.0, 0.0
    for i in range(n):
        t = i / n
        f0 = 88.0 + 26.0 * math.sin(math.pi * t)
        p1 += TWO_PI * f0 / SAMPLE_RATE
        p_over += TWO_PI * (310.0 + 180.0 * t) / SAMPLE_RATE
        flutter = 0.55 + 0.45 * math.sin(TWO_PI * 34.0 * t)
        env = min(1.0, t / 0.08) * math.exp(-max(0.0, t - 0.15) * 2.5)
        gravel = math.tanh((math.sin(p1) + 0.6 * math.sin(p1 * 2.0) + rng.uniform(-0.25, 0.25)) * 2.4)
        raw[i] = (gravel * flutter + 0.28 * math.sin(p_over)) * env
    out = biquad_filter(raw, "lowpass", 1900.0)
    out = add_reverb(out, wet=0.32, decay=0.45)
    return finalize(out, target_peak=0.86, fade_in_ms=5.0, fade_out_ms=22.0)


def gen_ghost_skill_1() -> list[float]:
    rng = random.Random(811)
    dur = 0.68
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Reverse swell into deep EMP shockwave bass drop + ring-mod static
    swell_n = int(SAMPLE_RATE * 0.22)
    swell = biquad_filter(make_noise(swell_n, rng), "bandpass", 1400.0, q=2.0)
    for i in range(swell_n):
        t = i / swell_n
        out[i] += swell[i] * (t ** 2) * 0.65
    # Bass drop at 0.20s
    drop = synth_sine_sweep(0.46, 240.0, 34.0, amp=0.95, exp_decay=3.8)
    mix_into(out, drop, 0.20)
    p_a, p_b = 0.0, 0.0
    for i in range(int(0.20 * SAMPLE_RATE), n):
        t = (i - int(0.20 * SAMPLE_RATE)) / (SAMPLE_RATE * 0.48)
        p_a += TWO_PI * (420.0 - 240.0 * t) / SAMPLE_RATE
        p_b += TWO_PI * 137.0 / SAMPLE_RATE
        ring = math.sin(p_a) * math.sin(p_b)
        out[i] += ring * math.exp(-t * 4.5) * 0.42
    out = add_reverb(soft_clip(out, 1.9), wet=0.30, decay=0.42)
    return finalize(out, target_peak=0.86, fade_in_ms=4.0, fade_out_ms=18.0)


def gen_ghost_skill_2() -> list[float]:
    rng = random.Random(812)
    dur = 0.68
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Escalating blood-moon rage howl + rapid dark pulse
    p = 0.0
    for i in range(n):
        t = i / n
        f = 185.0 + 290.0 * (t ** 0.65) * math.exp(-max(0.0, t - 0.55) * 3.0)
        p += TWO_PI * f / SAMPLE_RATE
        pulse = 0.6 + 0.4 * math.sin(TWO_PI * 18.0 * t)
        env = min(1.0, t / 0.08) * math.exp(-max(0.0, t - 0.25) * 2.4)
        raw = math.tanh((math.sin(p) + 0.5 * math.sin(p * 1.5) + rng.uniform(-0.15, 0.15)) * 2.3)
        out[i] = raw * pulse * env
    mix_into(out, synth_sine_sweep(0.30, 110.0, 46.0, amp=0.65, exp_decay=4.0), 0.05)
    out = add_reverb(out, wet=0.32, decay=0.44)
    return finalize(out, target_peak=0.86, fade_in_ms=4.0, fade_out_ms=18.0)


def gen_alarm_1() -> list[float]:
    rng = random.Random(901)
    dur = 0.58
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Haunted dorm urgent dissonant klaxon (minor-2nd alternating) + echo
    p1, p2 = 0.0, 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        phase_idx = int(t / 0.145) % 2
        f = 698.46 if phase_idx == 0 else 739.99  # F5 vs F#5 tension
        p1 += TWO_PI * f / SAMPLE_RATE
        p2 += TWO_PI * (f * 0.5) / SAMPLE_RATE
        local_t = (t % 0.145) / 0.145
        env = min(1.0, local_t / 0.08) * math.exp(-local_t * 2.2) * math.exp(-t * 0.8)
        out[i] = (math.tanh(math.sin(p1) * 1.7) * 0.6 + math.sin(p2) * 0.3) * env
    # Subtle static hiss
    hiss = biquad_filter(make_noise(n, rng), "bandpass", 1500.0, q=2.0)
    for i in range(n):
        out[i] += hiss[i] * 0.05
    out = add_reverb(out, wet=0.28, decay=0.40)
    return finalize(out, target_peak=0.85, fade_in_ms=3.0, fade_out_ms=16.0)


def gen_alarm_2() -> list[float]:
    rng = random.Random(902)
    dur = 0.58
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Panic double heartbeat + chilling iron school-bell strikes
    mix_into(out, synth_sine_sweep(0.16, 105.0, 42.0, amp=0.82, exp_decay=7.5), 0.0)
    mix_into(out, synth_sine_sweep(0.16, 98.0, 40.0, amp=0.72, exp_decay=7.5), 0.24)
    for off in (0.02, 0.16, 0.30, 0.44):
        b1 = synth_sine_sweep(0.14, 1046.5, 1038.0, amp=0.38, exp_decay=9.0)
        b2 = synth_sine_sweep(0.14, 1108.7, 1100.0, amp=0.26, exp_decay=10.0)
        mix_into(out, b1, off)
        mix_into(out, b2, off)
    _ = rng.random()
    out = add_reverb(out, wet=0.28, decay=0.42)
    return finalize(out, target_peak=0.85, fade_in_ms=3.0, fade_out_ms=16.0)


def gen_eliminated_1() -> list[float]:
    rng = random.Random(951)
    dur = 0.72
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Classic horror sting: sudden dissonant cluster + heavy sub boom
    mix_into(out, synth_sine_sweep(0.36, 120.0, 32.0, amp=0.95, exp_decay=3.8), 0.0)
    cluster = [440.0, 466.16, 622.25, 880.0]
    for f in cluster:
        tone = synth_sine_sweep(0.55, f, f * 0.96, amp=0.30, exp_decay=4.2)
        mix_into(out, tone, 0.01)
    burst = biquad_filter(make_noise(int(SAMPLE_RATE * 0.25), rng), "bandpass", 1800.0, q=1.5)
    mix_into(out, [x * math.exp(-i / (SAMPLE_RATE * 0.05)) * 0.55 for i, x in enumerate(burst)], 0.0)
    out = add_reverb(soft_clip(out, 1.8), wet=0.35, decay=0.46)
    return finalize(out, target_peak=0.86, fade_in_ms=3.0, fade_out_ms=20.0)


def gen_eliminated_2() -> list[float]:
    rng = random.Random(952)
    dur = 0.72
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Chilling descending breathy wail + hollow slam echo
    mix_into(out, synth_sine_sweep(0.24, 150.0, 40.0, amp=0.85, exp_decay=5.5), 0.0)
    wail = synth_sine_sweep(0.58, 740.0, 220.0, amp=0.48, exp_decay=3.2)
    breath = biquad_filter(make_noise(n, rng), "bandpass", 1100.0, q=2.5)
    mix_into(out, wail, 0.03)
    for i in range(n):
        t = i / n
        out[i] += breath[i] * math.sin(math.pi * t) * math.exp(-t * 2.4) * 0.45
    out = add_reverb(out, wet=0.36, decay=0.48)
    return finalize(out, target_peak=0.86, fade_in_ms=3.0, fade_out_ms=20.0)


def gen_repair() -> list[float]:
    rng = random.Random(961)
    dur = 0.38
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Metallic wrench clink + protective harmonic swell
    clink = biquad_filter(make_noise(int(SAMPLE_RATE * 0.06), rng), "bandpass", 2100.0, q=4.5)
    mix_into(out, [x * math.exp(-i / (SAMPLE_RATE * 0.009)) * 0.65 for i, x in enumerate(clink)], 0.0)
    mix_into(out, synth_sine_sweep(0.14, 980.0, 1180.0, amp=0.32, exp_decay=8.0), 0.01)
    mix_into(out, synth_sine_sweep(0.28, 392.0, 587.33, amp=0.42, exp_decay=4.0), 0.06)
    mix_into(out, synth_sine_sweep(0.24, 587.33, 783.99, amp=0.25, exp_decay=4.5), 0.09)
    out = add_reverb(out, wet=0.25, decay=0.36)
    return finalize(out, target_peak=0.84, fade_in_ms=2.0, fade_out_ms=12.0)


def gen_coin() -> list[float]:
    rng = random.Random(971)
    dur = 0.22
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Dark metallic coin clink dual-tone chime
    mix_into(out, synth_sine_sweep(0.11, 1318.5, 1318.5, amp=0.55, exp_decay=9.0), 0.0)
    mix_into(out, synth_sine_sweep(0.15, 1975.5, 1975.5, amp=0.48, exp_decay=7.5), 0.05)
    tick = biquad_filter(make_noise(int(SAMPLE_RATE * 0.02), rng), "highpass", 2800.0)
    mix_into(out, [x * math.exp(-i / (SAMPLE_RATE * 0.004)) * 0.35 for i, x in enumerate(tick)], 0.0)
    out = add_reverb(out, wet=0.18, decay=0.28)
    return finalize(out, target_peak=0.82, fade_in_ms=2.0, fade_out_ms=10.0)


def gen_victory() -> list[float]:
    rng = random.Random(981)
    dur = 0.95
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Dawn breaking over dorm: dark rumble resolving to warm rising major bell chord
    mix_into(out, synth_sine_sweep(0.30, 110.0, 65.41, amp=0.55, exp_decay=4.5), 0.0)
    notes = [(0.04, 392.00), (0.17, 493.88), (0.30, 587.33), (0.43, 783.99)]
    for off, f in notes:
        mix_into(out, synth_sine_sweep(0.48, f, f, amp=0.36, exp_decay=3.2), off)
        mix_into(out, synth_sine_sweep(0.35, f * 2.0, f * 2.0, amp=0.14, exp_decay=4.8), off)
    _ = rng.random()
    out = add_reverb(out, wet=0.32, decay=0.44)
    return finalize(out, target_peak=0.85, fade_in_ms=4.0, fade_out_ms=24.0)


def gen_defeat() -> list[float]:
    rng = random.Random(991)
    dur = 1.05
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Descending tritone/diminished funeral bells + heavy sub-drone tail
    notes = [(0.02, 466.16), (0.26, 392.00), (0.50, 329.63), (0.72, 233.08)]
    for off, f in notes:
        mix_into(out, synth_sine_sweep(0.36, f, f * 0.985, amp=0.42, exp_decay=3.6), off)
        mix_into(out, synth_sine_sweep(0.30, f * 1.414, f * 1.40, amp=0.14, exp_decay=5.0), off)
    mix_into(out, synth_sine_sweep(0.95, 78.0, 48.0, amp=0.55, exp_decay=2.2), 0.05)
    _ = rng.random()
    out = add_reverb(out, wet=0.36, decay=0.48)
    return finalize(out, target_peak=0.86, fade_in_ms=5.0, fade_out_ms=28.0)


SFX_SPECS: dict[str, Callable[[], list[float]]] = {
    "sfx_start_bell.wav": gen_start_bell,
    "sfx_start_wind.wav": gen_start_wind,
    "sfx_start_heartbeat.wav": gen_start_heartbeat,
    "sfx_countdown_tick.wav": gen_countdown_tick,
    "sfx_sleep_lock_1.wav": gen_sleep_lock_1,
    "sfx_sleep_lock_2.wav": gen_sleep_lock_2,
    "sfx_build_1.wav": gen_build_1,
    "sfx_build_2.wav": gen_build_2,
    "sfx_upgrade_1.wav": gen_upgrade_1,
    "sfx_upgrade_2.wav": gen_upgrade_2,
    "sfx_upgrade_3.wav": gen_upgrade_3,
    "sfx_upgrade_max.wav": gen_upgrade_max,
    "sfx_attack_turret_1.wav": gen_turret_1,
    "sfx_attack_turret_2.wav": gen_turret_2,
    "sfx_attack_turret_3.wav": gen_turret_3,
    "sfx_attack_tech_1.wav": gen_tech_1,
    "sfx_attack_tech_2.wav": gen_tech_2,
    "sfx_attack_tech_3.wav": gen_tech_3,
    "sfx_door_scratch_1.wav": gen_door_scratch_1,
    "sfx_door_scratch_2.wav": gen_door_scratch_2,
    "sfx_door_scratch_3.wav": gen_door_scratch_3,
    "sfx_door_break_1.wav": gen_door_break_1,
    "sfx_door_break_2.wav": gen_door_break_2,
    "sfx_ghost_roar_1.wav": gen_ghost_roar_1,
    "sfx_ghost_roar_2.wav": gen_ghost_roar_2,
    "sfx_ghost_roar_3.wav": gen_ghost_roar_3,
    "sfx_ghost_skill_1.wav": gen_ghost_skill_1,
    "sfx_ghost_skill_2.wav": gen_ghost_skill_2,
    "sfx_alarm_1.wav": gen_alarm_1,
    "sfx_alarm_2.wav": gen_alarm_2,
    "sfx_eliminated_1.wav": gen_eliminated_1,
    "sfx_eliminated_2.wav": gen_eliminated_2,
    "sfx_repair.wav": gen_repair,
    "sfx_coin.wav": gen_coin,
    "sfx_victory.wav": gen_victory,
    "sfx_defeat.wav": gen_defeat,
}


def write_wav_mono16(path: Path, samples: list[float], sample_rate: int = SAMPLE_RATE) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    pcm = [max(-32767, min(32767, int(round(s * 32767.0)))) for s in samples]
    raw_bytes = struct.pack("<" + "h" * len(pcm), *pcm)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(raw_bytes)


def generate_all(output_dir: Path) -> list[Path]:
    written: list[Path] = []
    for filename, fn in SFX_SPECS.items():
        samples = fn()
        out_path = output_dir / filename
        write_wav_mono16(out_path, samples)
        written.append(out_path)
    return written


def main() -> None:
    default_out = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"
    parser = argparse.ArgumentParser(description="Generate procedural horror SFX WAVs.")
    parser.add_argument("--out", type=Path, default=default_out, help="Output directory for WAV files")
    args = parser.parse_args()
    paths = generate_all(args.out)
    total_bytes = sum(p.stat().st_size for p in paths)
    print(f"Generated {len(paths)} horror SFX files in {args.out} ({total_bytes} bytes total)")


if __name__ == "__main__":
    main()
