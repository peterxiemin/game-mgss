#!/usr/bin/env python3
"""Deterministic procedural 44.1 kHz horror SFX & adaptive BGM generator for Haunted Dorm.

Uses pure Python stdlib DSP + ffmpeg (libvorbis) to produce 66 OGG Vorbis assets in
app/src/main/res/raw/:
  - 63 mono 44.1 kHz SFX variants covering 33 distinct game events
  - 3 stereo 44.1 kHz seamlessly looping BGM / adaptive tension tracks
"""

from __future__ import annotations

import argparse
import math
import random
import shutil
import struct
import subprocess
import wave
from io import BytesIO
from pathlib import Path
from typing import Callable

SAMPLE_RATE = 44100
TWO_PI = 2.0 * math.pi


def clamp(x: float, lo: float = -1.0, hi: float = 1.0) -> float:
    return lo if x < lo else (hi if x > hi else x)


def soft_clip(samples: list[float], drive: float = 1.8) -> list[float]:
    if drive <= 0.0:
        return samples
    tanh = math.tanh
    norm = 1.0 / tanh(drive)
    return [tanh(x * drive) * norm for x in samples]


def make_noise(n: int, rng: random.Random) -> list[float]:
    uni = rng.uniform
    return [uni(-1.0, 1.0) for _ in range(n)]


def make_pink_noise(n: int, rng: random.Random) -> list[float]:
    """Voss-McCartney style smooth 1/f pink noise for organic wind, wood and rumble."""
    uni = rng.uniform
    b0 = b1 = b2 = b3 = b4 = b5 = b6 = 0.0
    out = [0.0] * n
    for i in range(n):
        w = uni(-1.0, 1.0)
        b0 = 0.99886 * b0 + w * 0.0555179
        b1 = 0.99332 * b1 + w * 0.0750759
        b2 = 0.96900 * b2 + w * 0.1538520
        b3 = 0.86650 * b3 + w * 0.3104856
        b4 = 0.55000 * b4 + w * 0.5329522
        b5 = -0.7616 * b5 - w * 0.0168980
        out[i] = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362) * 0.11
        b6 = w * 0.115926
    return out


def biquad_filter(
    samples: list[float],
    mode: str,
    cutoff_hz: float,
    q: float = 0.707,
) -> list[float]:
    """Direct Form II Transposed biquad filter (lowpass, highpass, bandpass, notch)."""
    freq = max(20.0, min(cutoff_hz, SAMPLE_RATE * 0.46))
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
    elif mode == "notch":
        b0 = 1.0
        b1 = -2.0 * cs
        b2 = 1.0
    else:
        raise ValueError(f"Unsupported biquad mode: {mode}")

    a0 = 1.0 + alpha
    inv_a0 = 1.0 / a0
    b0 *= inv_a0
    b1 *= inv_a0
    b2 *= inv_a0
    a1 = (-2.0 * cs) * inv_a0
    a2 = (1.0 - alpha) * inv_a0

    z1 = 0.0
    z2 = 0.0
    out = [0.0] * len(samples)
    for i, x in enumerate(samples):
        y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        out[i] = y
    return out


def svf_sweep(
    samples: list[float],
    mode: str,
    start_hz: float,
    end_hz: float,
    q: float = 1.4,
    curve: float = 1.0,
) -> list[float]:
    """Time-varying Chamberlin State Variable Filter for smooth dynamic frequency sweeps."""
    n = len(samples)
    if n == 0:
        return []
    low = 0.0
    band = 0.0
    damp = 1.0 / max(0.5, q)
    out = [0.0] * n
    sin_fn = math.sin
    pi_over_sr = math.pi / SAMPLE_RATE
    log_s = math.log(max(25.0, start_hz))
    log_e = math.log(max(25.0, end_hz))
    exp_fn = math.exp
    inv_n = 1.0 / max(1, n - 1)

    for i, x in enumerate(samples):
        u = (i * inv_n) ** curve
        freq = exp_fn(log_s + (log_e - log_s) * u)
        f = 2.0 * sin_fn(min(0.42 * SAMPLE_RATE, freq) * pi_over_sr)
        if f > 1.35:
            f = 1.35
        low += f * band
        high = x - low - damp * band
        band += f * high
        if mode == "lowpass":
            out[i] = low
        elif mode == "highpass":
            out[i] = high
        elif mode == "bandpass":
            out[i] = band
        else:
            out[i] = low + high
    return out


def add_hallway_reverb(
    samples: list[float],
    wet: float = 0.26,
    decay: float = 0.42,
    damp: float = 0.30,
) -> list[float]:
    """Multi-tap damped dark hallway reverb with prime tap delays."""
    tap_ms = (23.0, 37.0, 59.0, 97.0, 149.0)
    tap_delays = [max(1, int(SAMPLE_RATE * ms / 1000.0)) for ms in tap_ms]
    tap_gains = [decay * g for g in (0.60, 0.48, 0.36, 0.26, 0.18)]

    n = len(samples)
    wet_buf = [0.0] * n
    for delay, gain in zip(tap_delays, tap_gains):
        lp = 0.0
        for i in range(delay, n):
            inp = samples[i - delay] + wet_buf[i - delay] * 0.22
            lp += damp * (inp - lp)
            wet_buf[i] += lp * gain

    dry = 1.0 - min(0.45, wet * 0.38)
    return [dry * s + wet * w for s, w in zip(samples, wet_buf)]


def remove_dc_and_fade(
    samples: list[float],
    fade_in_ms: float = 3.0,
    fade_out_ms: float = 10.0,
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


def normalize_peak(samples: list[float], target_peak: float = 0.88) -> list[float]:
    peak = max((abs(s) for s in samples), default=0.0)
    if peak < 1e-9:
        return [0.0] * len(samples)
    scale = target_peak / peak
    return [clamp(s * scale, -1.0, 1.0) for s in samples]


def finalize(
    samples: list[float],
    target_peak: float = 0.88,
    fade_in_ms: float = 3.0,
    fade_out_ms: float = 12.0,
) -> list[float]:
    cleaned = remove_dc_and_fade(samples, fade_in_ms=fade_in_ms, fade_out_ms=fade_out_ms)
    return normalize_peak(cleaned, target_peak=target_peak)


def synth_pitch_sweep(
    duration: float,
    start_hz: float,
    end_hz: float,
    amp: float = 1.0,
    exp_decay: float = 0.0,
    curve: float = 1.0,
    harm2: float = 0.0,
    harm3: float = 0.0,
) -> list[float]:
    n = max(1, int(SAMPLE_RATE * duration))
    out = [0.0] * n
    phase = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    log_s = math.log(max(15.0, start_hz))
    log_e = math.log(max(15.0, end_hz))
    inv_n = 1.0 / n
    step = TWO_PI / SAMPLE_RATE
    for i in range(n):
        t = i * inv_n
        freq = exp_fn(log_s + (log_e - log_s) * (t ** curve))
        phase += step * freq
        env = exp_fn(-t * exp_decay) if exp_decay > 0.0 else 1.0
        val = sin_fn(phase)
        if harm2:
            val += harm2 * sin_fn(phase * 2.0)
        if harm3:
            val += harm3 * sin_fn(phase * 3.0)
        out[i] = val * env * amp
    return out


def modal_strike(
    duration: float,
    base_hz: float,
    ratios_amps_decays: list[tuple[float, float, float]],
    rng: random.Random,
    attack_ms: float = 2.0,
) -> list[float]:
    """Physical modal synthesis for realistic wood, iron, bell, crystal, and chain hits."""
    n = max(1, int(SAMPLE_RATE * duration))
    out = [0.0] * n
    sin_fn = math.sin
    exp_fn = math.exp
    step = TWO_PI / SAMPLE_RATE
    att_n = max(1, int(SAMPLE_RATE * attack_ms / 1000.0))

    for ratio, amp, decay in ratios_amps_decays:
        freq = base_hz * ratio
        if freq >= SAMPLE_RATE * 0.45:
            continue
        phase = rng.uniform(0.0, TWO_PI)
        d_phase = step * freq
        d_env = exp_fn(-decay / SAMPLE_RATE)
        env = amp
        for i in range(n):
            phase += d_phase
            out[i] += sin_fn(phase) * env
            env *= d_env

    for i in range(min(att_n, n)):
        out[i] *= i / att_n
    return out


def mix_into(dst: list[float], src: list[float], offset_sec: float = 0.0, gain: float = 1.0) -> None:
    start = int(offset_sec * SAMPLE_RATE)
    end_dst = len(dst)
    for i, s in enumerate(src):
        idx = start + i
        if 0 <= idx < end_dst:
            dst[idx] += s * gain


def mix_loop(dst: list[float], src: list[float], offset_sec: float = 0.0, gain: float = 1.0) -> None:
    """Wrap-around mixing for 100% seamless loop tracks."""
    n = len(dst)
    start = int(offset_sec * SAMPLE_RATE) % n
    for i, s in enumerate(src):
        dst[(start + i) % n] += s * gain


# ===========================================================================
# 1. 开局、倒计时、入睡、胜负 (9 SFX)
# ===========================================================================

def gen_start_bell() -> list[float]:
    rng = random.Random(101)
    dur = 1.15
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Midnight dorm blackout heavy bronze bell with eerie tritone partials
    bell = modal_strike(
        dur,
        146.83,  # D3
        [
            (0.50, 0.46, 1.4),   # dark sub hum
            (1.00, 0.58, 2.0),   # prime
            (1.414, 0.42, 2.6),  # eerie tritone
            (2.01, 0.34, 3.3),
            (2.76, 0.24, 4.2),
            (3.98, 0.16, 5.5),
            (5.43, 0.10, 7.2),
        ],
        rng,
        attack_ms=2.5,
    )
    mix_into(out, bell, 0.0, 0.95)
    # Iron clapper transient
    clapper = svf_sweep(make_noise(int(SAMPLE_RATE * 0.06), rng), "bandpass", 3600.0, 1100.0, q=2.4)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.011)) for i, s in enumerate(clapper)], 0.0, 0.55)
    # Cold air tail
    air = svf_sweep(make_pink_noise(n, rng), "bandpass", 320.0, 860.0, q=2.2)
    for i in range(n):
        t = i / n
        out[i] += air[i] * math.sin(math.pi * t) * 0.22
    out = add_hallway_reverb(out, wet=0.38, decay=0.50)
    return finalize(out, target_peak=0.88, fade_in_ms=2.0, fade_out_ms=30.0)


def gen_start_wind() -> list[float]:
    rng = random.Random(102)
    dur = 1.12
    n = int(SAMPLE_RATE * dur)
    pink = make_pink_noise(n, rng)
    wind_lo = svf_sweep(pink, "bandpass", 220.0, 780.0, q=3.0, curve=0.85)
    wind_hi = svf_sweep(make_noise(n, rng), "bandpass", 1800.0, 640.0, q=4.0, curve=1.2)
    out = [0.0] * n
    sin_fn = math.sin
    for i in range(n):
        t = i / n
        swell = sin_fn(math.pi * t) ** 0.72
        gust = 0.68 + 0.32 * sin_fn(TWO_PI * 2.1 * t)
        out[i] = (wind_lo[i] * 0.95 + wind_hi[i] * 0.32) * swell * gust
    # Creaky iron dorm hinge + eerie minor-2nd ghost strings
    p_creak = 0.0
    pa = pb = 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        if 0.14 <= t <= 0.74:
            ct = (t - 0.14) / 0.60
            cf = 210.0 + 95.0 * sin_fn(ct * 13.0) - 55.0 * ct
            p_creak += TWO_PI * cf / SAMPLE_RATE
            cenv = sin_fn(math.pi * ct) * (0.55 + 0.45 * sin_fn(TWO_PI * 34.0 * ct))
            out[i] += math.tanh((sin_fn(p_creak) + 0.45 * sin_fn(p_creak * 2.03)) * 2.2) * cenv * 0.24
        pa += TWO_PI * 146.83 / SAMPLE_RATE
        pb += TWO_PI * 155.56 / SAMPLE_RATE
        out[i] += (sin_fn(pa) + sin_fn(pb)) * sin_fn(math.pi * (t / dur)) * 0.16
    out = add_hallway_reverb(out, wet=0.36, decay=0.48)
    return finalize(out, target_peak=0.86, fade_in_ms=10.0, fade_out_ms=30.0)


def gen_start_heartbeat() -> list[float]:
    rng = random.Random(103)
    dur = 1.12
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Deep visceral lub-dub heartbeat
    mix_into(out, synth_pitch_sweep(0.20, 96.0, 36.0, amp=0.98, exp_decay=6.2, harm2=0.18), 0.03)
    mix_into(out, synth_pitch_sweep(0.18, 86.0, 33.0, amp=0.80, exp_decay=6.8, harm2=0.15), 0.27)
    # Haunting detuned music-box tritone motif
    for off, f in [(0.24, 587.33), (0.50, 830.61), (0.76, 554.37)]:
        box = modal_strike(
            0.34,
            f,
            [(1.0, 0.60, 6.2), (1.011, 0.45, 6.8), (2.005, 0.25, 9.0), (4.12, 0.12, 13.0)],
            rng,
            attack_ms=1.2,
        )
        mix_into(out, box, off, 0.45)
    air = biquad_filter(make_pink_noise(n, rng), "bandpass", 520.0, q=1.5)
    for i in range(n):
        out[i] += air[i] * 0.08
    out = add_hallway_reverb(out, wet=0.35, decay=0.46)
    return finalize(out, target_peak=0.88, fade_in_ms=3.0, fade_out_ms=28.0)


def gen_countdown_tick_1() -> list[float]:
    rng = random.Random(201)
    dur = 0.24
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Antique pendulum clock tick + chest-thump low pulse
    tick = modal_strike(0.08, 1240.0, [(1.0, 0.6, 48.0), (2.31, 0.45, 65.0), (3.8, 0.3, 85.0)], rng, attack_ms=0.5)
    mix_into(out, tick, 0.0, 0.72)
    snap = biquad_filter(make_noise(int(SAMPLE_RATE * 0.02), rng), "bandpass", 3400.0, q=3.0)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.003)) for i, s in enumerate(snap)], 0.0, 0.75)
    mix_into(out, synth_pitch_sweep(0.18, 92.0, 42.0, amp=0.68, exp_decay=8.5), 0.012)
    out = add_hallway_reverb(out, wet=0.20, decay=0.32)
    return finalize(out, target_peak=0.85, fade_in_ms=1.0, fade_out_ms=10.0)


def gen_countdown_tick_2() -> list[float]:
    rng = random.Random(202)
    dur = 0.24
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Slightly darker tock counterpart
    tock = modal_strike(0.08, 960.0, [(1.0, 0.65, 45.0), (2.18, 0.40, 62.0), (3.6, 0.25, 80.0)], rng, attack_ms=0.5)
    mix_into(out, tock, 0.0, 0.72)
    snap = biquad_filter(make_noise(int(SAMPLE_RATE * 0.02), rng), "bandpass", 2600.0, q=3.0)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.0035)) for i, s in enumerate(snap)], 0.0, 0.68)
    mix_into(out, synth_pitch_sweep(0.18, 84.0, 38.0, amp=0.72, exp_decay=8.0), 0.012)
    out = add_hallway_reverb(out, wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.85, fade_in_ms=1.0, fade_out_ms=10.0)


def gen_sleep_lock_1() -> list[float]:
    rng = random.Random(301)
    dur = 0.46
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Heavy iron deadbolt double-clank
    for off, f0 in [(0.01, 1520.0), (0.105, 1980.0)]:
        metal = modal_strike(0.09, f0, [(1.0, 0.55, 28.0), (1.62, 0.42, 34.0), (2.87, 0.28, 45.0)], rng, attack_ms=0.6)
        mix_into(out, metal, off, 0.65)
        click = biquad_filter(make_noise(int(SAMPLE_RATE * 0.03), rng), "bandpass", f0 * 1.4, q=3.2)
        mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.006)) for i, s in enumerate(click)], off, 0.65)
    # Old steel dorm bed spring settle
    p = 0.0
    s_start = int(0.18 * SAMPLE_RATE)
    s_len = n - s_start
    for i in range(s_len):
        t = i / s_len
        freq = 270.0 - 95.0 * t + 22.0 * math.sin(TWO_PI * 14.0 * t)
        p += TWO_PI * freq / SAMPLE_RATE
        env = math.sin(math.pi * t) * math.exp(-t * 1.8)
        out[s_start + i] += math.tanh((math.sin(p) + 0.4 * math.sin(p * 2.1)) * 1.8) * env * 0.28
    out = add_hallway_reverb(out, wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.86, fade_in_ms=2.0, fade_out_ms=14.0)


def gen_sleep_lock_2() -> list[float]:
    rng = random.Random(302)
    dur = 0.46
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Muffled wooden door shut + steel chain latch + blanket rustle
    slam_n = svf_sweep(make_pink_noise(int(SAMPLE_RATE * 0.14), rng), "lowpass", 720.0, 140.0, q=1.1)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.028)) for i, s in enumerate(slam_n)], 0.0, 0.95)
    mix_into(out, synth_pitch_sweep(0.15, 138.0, 44.0, amp=0.88, exp_decay=8.5, harm2=0.2), 0.0)
    bolt = modal_strike(0.08, 2240.0, [(1.0, 0.55, 36.0), (1.74, 0.40, 44.0)], rng, attack_ms=0.5)
    mix_into(out, bolt, 0.15, 0.65)
    rustle = svf_sweep(make_pink_noise(int(SAMPLE_RATE * 0.22), rng), "bandpass", 900.0, 2200.0, q=1.2)
    mix_into(out, [s * math.sin(math.pi * i / len(rustle)) for i, s in enumerate(rustle)], 0.21, 0.28)
    out = add_hallway_reverb(out, wet=0.24, decay=0.36)
    return finalize(out, target_peak=0.86, fade_in_ms=2.0, fade_out_ms=14.0)


def gen_victory() -> list[float]:
    rng = random.Random(981)
    dur = 1.25
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Dawn breaking over haunted dorm: receding sub-darkness -> warm radiant G major triumph bells + shimmer
    mix_into(out, synth_pitch_sweep(0.45, 110.0, 98.0, amp=0.55, exp_decay=3.5, harm2=0.25), 0.0)
    notes = [(0.04, 392.00), (0.16, 493.88), (0.28, 587.33), (0.42, 783.99), (0.52, 987.77)]
    for off, f in notes:
        bell = modal_strike(
            0.70,
            f,
            [(1.0, 0.55, 2.8), (2.0, 0.26, 4.2), (3.0, 0.14, 5.8), (4.01, 0.08, 7.5)],
            rng,
            attack_ms=3.0,
        )
        mix_into(out, bell, off, 0.48)
    shimmer = svf_sweep(make_noise(n, rng), "bandpass", 2400.0, 6200.0, q=2.5)
    for i in range(n):
        t = i / n
        out[i] += shimmer[i] * math.sin(math.pi * t) * 0.07
    out = add_hallway_reverb(out, wet=0.35, decay=0.46)
    return finalize(out, target_peak=0.88, fade_in_ms=4.0, fade_out_ms=30.0)


def gen_defeat() -> list[float]:
    rng = random.Random(991)
    dur = 1.25
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Grim funeral bells descending tritone + ominous abyssal drone tail
    notes = [(0.02, 466.16), (0.27, 392.00), (0.52, 329.63), (0.76, 233.08)]
    for off, f in notes:
        bell = modal_strike(
            0.48,
            f,
            [(1.0, 0.56, 3.2), (1.414, 0.28, 4.6), (2.02, 0.18, 5.8), (2.98, 0.10, 7.2)],
            rng,
            attack_ms=2.0,
        )
        mix_into(out, bell, off, 0.55)
    mix_into(out, synth_pitch_sweep(1.15, 82.0, 44.0, amp=0.62, exp_decay=1.9, harm2=0.35, harm3=0.18), 0.04)
    out = add_hallway_reverb(soft_clip(out, 1.35), wet=0.38, decay=0.50)
    return finalize(out, target_peak=0.88, fade_in_ms=4.0, fade_out_ms=32.0)


# ===========================================================================
# 2. 移动脚步 & UI 反馈 (7 SFX)
# ===========================================================================

def _gen_footstep(seed: int, base_hz: float, scuff_hz: float) -> list[float]:
    rng = random.Random(seed)
    dur = 0.13
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Sole heel thump on cold dorm corridor floor
    mix_into(out, synth_pitch_sweep(0.065, base_hz, base_hz * 0.42, amp=0.72, exp_decay=15.0), 0.0)
    # Crisp shoe-grit scuff
    scuff = svf_sweep(make_pink_noise(int(SAMPLE_RATE * 0.08), rng), "bandpass", scuff_hz, scuff_hz * 0.45, q=2.0)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.015)) for i, s in enumerate(scuff)], 0.004, 0.78)
    # Subtle hardwood/tile knock
    wood = modal_strike(0.055, base_hz * 2.7, [(1.0, 0.5, 42.0), (1.85, 0.3, 58.0)], rng, attack_ms=0.8)
    mix_into(out, wood, 0.002, 0.38)
    out = add_hallway_reverb(out, wet=0.14, decay=0.22)
    return finalize(out, target_peak=0.80, fade_in_ms=1.0, fade_out_ms=8.0)


def gen_footstep_1() -> list[float]:
    return _gen_footstep(311, 142.0, 2100.0)


def gen_footstep_2() -> list[float]:
    return _gen_footstep(312, 158.0, 2550.0)


def gen_footstep_3() -> list[float]:
    return _gen_footstep(313, 132.0, 1850.0)


def gen_footstep_4() -> list[float]:
    return _gen_footstep(314, 150.0, 2320.0)


def gen_ui_click_1() -> list[float]:
    rng = random.Random(321)
    dur = 0.12
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Crisp tactile wooden-stone switch click
    click = modal_strike(0.055, 1180.0, [(1.0, 0.62, 55.0), (2.28, 0.36, 75.0), (3.7, 0.18, 95.0)], rng, attack_ms=0.4)
    mix_into(out, click, 0.0, 0.85)
    mix_into(out, synth_pitch_sweep(0.04, 420.0, 190.0, amp=0.42, exp_decay=22.0), 0.0)
    return finalize(out, target_peak=0.80, fade_in_ms=0.8, fade_out_ms=8.0)


def gen_ui_click_2() -> list[float]:
    rng = random.Random(322)
    dur = 0.12
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    click = modal_strike(0.055, 1340.0, [(1.0, 0.60, 58.0), (2.15, 0.38, 78.0), (3.5, 0.20, 95.0)], rng, attack_ms=0.4)
    mix_into(out, click, 0.0, 0.85)
    mix_into(out, synth_pitch_sweep(0.04, 470.0, 210.0, amp=0.40, exp_decay=22.0), 0.0)
    return finalize(out, target_peak=0.80, fade_in_ms=0.8, fade_out_ms=8.0)


def gen_ui_deny() -> list[float]:
    rng = random.Random(325)
    dur = 0.22
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Muted double low wooden buzz for insufficient coins/energy
    for off, f0 in [(0.0, 225.0), (0.085, 175.0)]:
        seg = synth_pitch_sweep(0.09, f0, f0 * 0.88, amp=0.65, exp_decay=12.0, harm2=0.42, harm3=0.18)
        mix_into(out, soft_clip(seg, 1.5), off)
    _ = rng.random()
    out = biquad_filter(out, "lowpass", 1400.0)
    return finalize(out, target_peak=0.82, fade_in_ms=1.5, fade_out_ms=10.0)


# ===========================================================================
# 3. 建造、升级、金币、维修、圣水、能量罩 (12 SFX)
# ===========================================================================

def gen_build_1() -> list[float]:
    rng = random.Random(401)
    dur = 0.30
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    mix_into(out, synth_pitch_sweep(0.15, 185.0, 48.0, amp=0.92, exp_decay=9.5, harm2=0.22), 0.0)
    wood = svf_sweep(make_pink_noise(int(SAMPLE_RATE * 0.11), rng), "bandpass", 920.0, 280.0, q=1.8)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.020)) for i, s in enumerate(wood)], 0.0, 0.72)
    latch = modal_strike(0.10, 1420.0, [(1.0, 0.55, 30.0), (1.84, 0.35, 42.0)], rng, attack_ms=0.5)
    mix_into(out, latch, 0.085, 0.50)
    out = add_hallway_reverb(out, wet=0.18, decay=0.28)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=10.0)


def gen_build_2() -> list[float]:
    rng = random.Random(402)
    dur = 0.30
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    for off, f in [(0.0, 1680.0), (0.048, 2040.0), (0.096, 2420.0)]:
        ratchet = modal_strike(0.035, f, [(1.0, 0.6, 52.0), (1.9, 0.3, 70.0)], rng, attack_ms=0.4)
        mix_into(out, ratchet, off, 0.55)
    mix_into(out, synth_pitch_sweep(0.15, 230.0, 70.0, amp=0.82, exp_decay=9.0, harm2=0.18), 0.12)
    chime = modal_strike(0.13, 660.0, [(1.0, 0.5, 14.0), (2.0, 0.2, 22.0)], rng, attack_ms=1.0)
    mix_into(out, chime, 0.13, 0.36)
    out = add_hallway_reverb(out, wet=0.18, decay=0.28)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=10.0)


def gen_upgrade_1() -> list[float]:
    rng = random.Random(501)
    dur = 0.46
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    mix_into(out, synth_pitch_sweep(0.14, 155.0, 56.0, amp=0.72, exp_decay=8.5), 0.0)
    for off, f in [(0.02, 329.63), (0.10, 392.00), (0.18, 493.88), (0.26, 659.25)]:
        tone = modal_strike(0.22, f, [(1.0, 0.58, 7.0), (2.005, 0.24, 10.0), (3.01, 0.10, 14.0)], rng, attack_ms=1.5)
        mix_into(out, tone, off, 0.55)
    air = svf_sweep(make_noise(n, rng), "bandpass", 1200.0, 4200.0, q=2.5)
    for i in range(n):
        out[i] += air[i] * math.sin(math.pi * (i / n)) * 0.11
    out = add_hallway_reverb(out, wet=0.28, decay=0.38)
    return finalize(out, target_peak=0.86, fade_in_ms=2.0, fade_out_ms=14.0)


def gen_upgrade_2() -> list[float]:
    rng = random.Random(502)
    dur = 0.46
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Iron forge clang + upward harmonic surge + crystalline lock
    clang = modal_strike(0.12, 1480.0, [(1.0, 0.55, 22.0), (1.58, 0.42, 28.0), (2.63, 0.25, 38.0)], rng, attack_ms=0.6)
    mix_into(out, clang, 0.0, 0.65)
    mix_into(out, synth_pitch_sweep(0.26, 220.0, 880.0, amp=0.44, exp_decay=3.2, curve=0.8, harm2=0.22), 0.03)
    chime = modal_strike(0.24, 880.0, [(1.0, 0.58, 6.5), (1.5, 0.36, 7.5), (2.0, 0.22, 10.0)], rng, attack_ms=1.2)
    mix_into(out, chime, 0.21, 0.58)
    out = add_hallway_reverb(out, wet=0.26, decay=0.38)
    return finalize(out, target_peak=0.86, fade_in_ms=2.0, fade_out_ms=14.0)


def gen_upgrade_3() -> list[float]:
    rng = random.Random(503)
    dur = 0.46
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    mix_into(out, synth_pitch_sweep(0.20, 118.0, 54.0, amp=0.68, exp_decay=6.8), 0.0)
    for off, f in [(0.02, 293.66), (0.12, 440.00), (0.22, 587.33)]:
        bell = modal_strike(0.25, f, [(1.0, 0.56, 6.0), (2.41, 0.22, 9.5), (3.85, 0.10, 13.0)], rng, attack_ms=1.5)
        mix_into(out, bell, off, 0.56)
    whoosh = svf_sweep(make_pink_noise(n, rng), "bandpass", 600.0, 3200.0, q=2.0)
    for i in range(n):
        t = i / n
        out[i] += whoosh[i] * (4.0 * t * (1.0 - t)) * 0.22
    out = add_hallway_reverb(out, wet=0.28, decay=0.40)
    return finalize(out, target_peak=0.86, fade_in_ms=2.0, fade_out_ms=14.0)


def gen_upgrade_max() -> list[float]:
    rng = random.Random(510)
    dur = 0.72
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    mix_into(out, synth_pitch_sweep(0.36, 135.0, 44.0, amp=0.88, exp_decay=4.5, harm2=0.28), 0.0)
    for idx, f in enumerate([293.66, 440.00, 554.37, 659.25, 880.00]):
        bell = modal_strike(0.50, f, [(1.0, 0.54, 3.8), (2.0, 0.25, 5.5), (3.0, 0.12, 7.5)], rng, attack_ms=2.0)
        mix_into(out, bell, idx * 0.042, 0.44)
    spark = svf_sweep(make_noise(n, rng), "bandpass", 2800.0, 7600.0, q=2.2)
    for i in range(n):
        out[i] += spark[i] * math.exp(-(i / n) * 4.2) * 0.14
    out = add_hallway_reverb(out, wet=0.35, decay=0.46)
    return finalize(out, target_peak=0.88, fade_in_ms=3.0, fade_out_ms=22.0)


def gen_coin_1() -> list[float]:
    rng = random.Random(971)
    dur = 0.24
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    c1 = modal_strike(0.13, 1318.5, [(1.0, 0.55, 11.0), (2.42, 0.30, 16.0), (4.15, 0.15, 24.0)], rng, attack_ms=0.6)
    c2 = modal_strike(0.18, 1975.5, [(1.0, 0.58, 8.5), (2.38, 0.28, 14.0), (4.05, 0.14, 22.0)], rng, attack_ms=0.6)
    mix_into(out, c1, 0.0, 0.72)
    mix_into(out, c2, 0.048, 0.75)
    out = add_hallway_reverb(out, wet=0.16, decay=0.25)
    return finalize(out, target_peak=0.84, fade_in_ms=1.0, fade_out_ms=10.0)


def gen_coin_2() -> list[float]:
    rng = random.Random(972)
    dur = 0.24
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    c1 = modal_strike(0.12, 1480.0, [(1.0, 0.54, 12.0), (2.51, 0.28, 17.0)], rng, attack_ms=0.6)
    c2 = modal_strike(0.18, 2217.5, [(1.0, 0.58, 9.0), (2.44, 0.26, 15.0)], rng, attack_ms=0.6)
    mix_into(out, c1, 0.0, 0.70)
    mix_into(out, c2, 0.042, 0.74)
    out = add_hallway_reverb(out, wet=0.16, decay=0.25)
    return finalize(out, target_peak=0.84, fade_in_ms=1.0, fade_out_ms=10.0)


def gen_repair_1() -> list[float]:
    rng = random.Random(961)
    dur = 0.40
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Metallic wrench clink + protective repair swell
    clink = modal_strike(0.11, 2150.0, [(1.0, 0.58, 22.0), (1.68, 0.40, 28.0), (2.82, 0.22, 38.0)], rng, attack_ms=0.5)
    mix_into(out, clink, 0.0, 0.65)
    mix_into(out, synth_pitch_sweep(0.28, 392.0, 587.33, amp=0.45, exp_decay=3.8, harm2=0.18), 0.06)
    mix_into(out, synth_pitch_sweep(0.25, 587.33, 783.99, amp=0.28, exp_decay=4.2), 0.10)
    out = add_hallway_reverb(out, wet=0.24, decay=0.34)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=14.0)


def gen_repair_2() -> list[float]:
    rng = random.Random(962)
    dur = 0.40
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Double hammer/weld reinforcement + warm green pulse
    for off, f0 in [(0.0, 1780.0), (0.09, 2340.0)]:
        hit = modal_strike(0.08, f0, [(1.0, 0.55, 26.0), (1.72, 0.35, 34.0)], rng, attack_ms=0.5)
        mix_into(out, hit, off, 0.58)
    mix_into(out, synth_pitch_sweep(0.24, 329.63, 659.25, amp=0.44, exp_decay=4.0, harm2=0.16), 0.10)
    out = add_hallway_reverb(out, wet=0.24, decay=0.34)
    return finalize(out, target_peak=0.85, fade_in_ms=2.0, fade_out_ms=14.0)


def gen_holy_heal() -> list[float]:
    rng = random.Random(965)
    dur = 0.56
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Crystalline holy water splash + ethereal ascending glass choir chord
    splash = svf_sweep(make_noise(int(SAMPLE_RATE * 0.24), rng), "bandpass", 1400.0, 5800.0, q=2.6)
    mix_into(out, [s * math.sin(math.pi * i / len(splash)) for i, s in enumerate(splash)], 0.0, 0.42)
    for off, f in [(0.02, 523.25), (0.08, 659.25), (0.14, 783.99), (0.20, 1046.50)]:
        glass = modal_strike(0.36, f, [(1.0, 0.58, 4.8), (2.0, 0.28, 6.5), (3.0, 0.12, 9.0)], rng, attack_ms=5.0)
        mix_into(out, glass, off, 0.44)
    out = add_hallway_reverb(out, wet=0.36, decay=0.46)
    return finalize(out, target_peak=0.86, fade_in_ms=3.0, fade_out_ms=18.0)


def gen_shield_activate() -> list[float]:
    rng = random.Random(968)
    dur = 0.56
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Sci-fi magnetic forcefield dome expansion: rising sub-hum + resonant glass-energy shell
    mix_into(out, synth_pitch_sweep(0.34, 90.0, 310.0, amp=0.68, exp_decay=2.8, curve=0.65, harm2=0.35), 0.0)
    shell = svf_sweep(make_noise(n, rng), "bandpass", 420.0, 3600.0, q=4.2, curve=0.75)
    for i in range(n):
        t = i / n
        env = min(1.0, t / 0.14) * math.exp(-max(0.0, t - 0.18) * 3.8)
        out[i] += shell[i] * env * 0.52
    # Resonant harmonic dome lock
    p1 = p2 = 0.0
    for i in range(int(0.12 * SAMPLE_RATE), n):
        t = (i - int(0.12 * SAMPLE_RATE)) / (n - int(0.12 * SAMPLE_RATE))
        p1 += TWO_PI * 440.0 / SAMPLE_RATE
        p2 += TWO_PI * 660.0 / SAMPLE_RATE
        lfo = 0.72 + 0.28 * math.sin(TWO_PI * 24.0 * t)
        out[i] += (math.sin(p1) * 0.5 + math.sin(p2) * 0.35) * math.exp(-t * 3.5) * lfo * 0.34
    out = add_hallway_reverb(soft_clip(out, 1.3), wet=0.28, decay=0.38)
    return finalize(out, target_peak=0.86, fade_in_ms=3.0, fade_out_ms=18.0)


# ===========================================================================
# 4. 火力与黑科技（完全拆分：普通炮 / 重炮 / 寒冰炮 / 电磁 / 断头台 / 地雷 / 符咒 / 诱捕）(13 SFX)
# ===========================================================================

def gen_turret_1() -> list[float]:
    rng = random.Random(601)
    dur = 0.16
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Punchy mechanical-plasma bolt
    mix_into(out, synth_pitch_sweep(0.13, 560.0, 128.0, amp=0.80, exp_decay=10.5, curve=0.7, harm2=0.22), 0.0)
    crack = svf_sweep(make_noise(n, rng), "bandpass", 3600.0, 950.0, q=2.0)
    for i in range(n):
        out[i] += crack[i] * math.exp(-(i / n) * 12.0) * 0.62
    out = soft_clip(out, drive=1.55)
    return finalize(out, target_peak=0.84, fade_in_ms=1.0, fade_out_ms=8.0)


def gen_turret_2() -> list[float]:
    rng = random.Random(602)
    dur = 0.16
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Tight FM energy pulse + crisp breech snap
    p_car = p_mod = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    for i in range(n):
        t = i / n
        f_car = 780.0 - 600.0 * (t ** 0.65)
        f_mod = 230.0 - 110.0 * t
        p_mod += TWO_PI * f_mod / SAMPLE_RATE
        p_car += TWO_PI * (f_car + 190.0 * sin_fn(p_mod)) / SAMPLE_RATE
        out[i] = sin_fn(p_car) * exp_fn(-t * 9.0) * 0.78
    snap = biquad_filter(make_noise(int(SAMPLE_RATE * 0.035), rng), "bandpass", 3100.0, q=2.2)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.006)) for i, s in enumerate(snap)], 0.0, 0.58)
    return finalize(out, target_peak=0.84, fade_in_ms=1.0, fade_out_ms=8.0)


def gen_turret_3() -> list[float]:
    rng = random.Random(603)
    dur = 0.16
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    mix_into(out, synth_pitch_sweep(0.14, 430.0, 98.0, amp=0.86, exp_decay=9.5, curve=0.75, harm2=0.2), 0.0)
    ring = modal_strike(0.08, 1280.0, [(1.0, 0.45, 34.0), (1.9, 0.25, 48.0)], rng, attack_ms=0.5)
    mix_into(out, ring, 0.0, 0.38)
    puff = svf_sweep(make_noise(n, rng), "bandpass", 2400.0, 700.0, q=1.8)
    for i in range(n):
        out[i] += puff[i] * math.exp(-(i / n) * 11.0) * 0.50
    return finalize(out, target_peak=0.84, fade_in_ms=1.0, fade_out_ms=8.0)


def gen_turret_heavy_1() -> list[float]:
    rng = random.Random(605)
    dur = 0.24
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # High-tier (Lv.5+) heavy rail/cannon blast with deep sub punch + metallic recoil
    mix_into(out, synth_pitch_sweep(0.21, 290.0, 48.0, amp=0.98, exp_decay=7.5, curve=0.6, harm2=0.35, harm3=0.18), 0.0)
    blast = svf_sweep(make_pink_noise(n, rng), "lowpass", 4200.0, 480.0, q=1.3)
    for i in range(n):
        out[i] += blast[i] * math.exp(-(i / n) * 9.0) * 0.72
    recoil = modal_strike(0.12, 920.0, [(1.0, 0.45, 22.0), (1.71, 0.30, 30.0)], rng, attack_ms=0.8)
    mix_into(out, recoil, 0.015, 0.38)
    out = add_hallway_reverb(soft_clip(out, 1.75), wet=0.18, decay=0.28)
    return finalize(out, target_peak=0.87, fade_in_ms=1.2, fade_out_ms=10.0)


def gen_turret_heavy_2() -> list[float]:
    rng = random.Random(606)
    dur = 0.24
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    mix_into(out, synth_pitch_sweep(0.21, 340.0, 52.0, amp=0.95, exp_decay=7.2, curve=0.65, harm2=0.30, harm3=0.15), 0.0)
    blast = svf_sweep(make_noise(n, rng), "bandpass", 3200.0, 520.0, q=1.5)
    for i in range(n):
        out[i] += blast[i] * math.exp(-(i / n) * 8.5) * 0.65
    bolt = modal_strike(0.10, 1480.0, [(1.0, 0.42, 26.0), (2.15, 0.24, 36.0)], rng, attack_ms=0.6)
    mix_into(out, bolt, 0.03, 0.34)
    out = add_hallway_reverb(soft_clip(out, 1.7), wet=0.18, decay=0.28)
    return finalize(out, target_peak=0.87, fade_in_ms=1.2, fade_out_ms=10.0)


def gen_frost_1() -> list[float]:
    rng = random.Random(608)
    dur = 0.26
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Chilling frost shard launch: icy high-frequency swoosh + sparkling crystal chime
    wind = svf_sweep(make_noise(n, rng), "bandpass", 5800.0, 1600.0, q=2.6, curve=0.8)
    for i in range(n):
        t = i / n
        out[i] += wind[i] * math.exp(-t * 6.5) * 0.68
    crys = modal_strike(
        0.22,
        2480.0,
        [(1.0, 0.55, 13.0), (1.33, 0.42, 16.0), (1.89, 0.30, 20.0), (2.67, 0.18, 26.0)],
        rng,
        attack_ms=0.8,
    )
    mix_into(out, crys, 0.008, 0.62)
    out = add_hallway_reverb(out, wet=0.24, decay=0.34)
    return finalize(out, target_peak=0.84, fade_in_ms=1.5, fade_out_ms=12.0)


def gen_frost_2() -> list[float]:
    rng = random.Random(609)
    dur = 0.26
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    wind = svf_sweep(make_noise(n, rng), "bandpass", 4600.0, 2200.0, q=3.0, curve=1.1)
    for i in range(n):
        t = i / n
        out[i] += wind[i] * math.exp(-t * 6.0) * 0.65
    crys = modal_strike(
        0.22,
        2960.0,
        [(1.0, 0.52, 14.0), (1.41, 0.38, 18.0), (2.11, 0.26, 22.0)],
        rng,
        attack_ms=0.8,
    )
    mix_into(out, crys, 0.005, 0.60)
    out = add_hallway_reverb(out, wet=0.24, decay=0.34)
    return finalize(out, target_peak=0.84, fade_in_ms=1.5, fade_out_ms=12.0)


def gen_tesla_1() -> list[float]:
    rng = random.Random(611)
    dur = 0.34
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # High-voltage crackling Tesla arc with crisp 44.1kHz electrical zaps
    zap_hi = svf_sweep(make_noise(n, rng), "bandpass", 6200.0, 2400.0, q=2.2)
    p = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    for i in range(n):
        t = i / n
        f = 165.0 + 95.0 * sin_fn(TWO_PI * 26.0 * t)
        p += TWO_PI * f / SAMPLE_RATE
        buzz = math.tanh((sin_fn(p) + 0.6 * sin_fn(p * 3.0)) * 3.6)
        gate = 1.0 if ((i // 420 + rng.randint(0, 2)) % 3 != 0) else 0.18
        env = exp_fn(-t * 4.8)
        out[i] = (buzz * 0.42 + zap_hi[i] * 0.85 * gate) * env
    out = add_hallway_reverb(soft_clip(out, 1.7), wet=0.22, decay=0.32)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=12.0)


def gen_tesla_2() -> list[float]:
    rng = random.Random(614)
    dur = 0.34
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    zap_hi = svf_sweep(make_noise(n, rng), "bandpass", 4800.0, 7400.0, q=2.8)
    p = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    for i in range(n):
        t = i / n
        f = 210.0 - 70.0 * t + 60.0 * sin_fn(TWO_PI * 33.0 * t)
        p += TWO_PI * f / SAMPLE_RATE
        buzz = math.tanh((sin_fn(p) + 0.55 * sin_fn(p * 2.5)) * 3.8)
        gate = 1.0 if ((i // 310 + rng.randint(0, 3)) % 4 != 0) else 0.15
        env = exp_fn(-t * 5.0)
        out[i] = (buzz * 0.40 + zap_hi[i] * 0.88 * gate) * env
    out = add_hallway_reverb(soft_clip(out, 1.75), wet=0.22, decay=0.32)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=12.0)


def gen_guillotine() -> list[float]:
    rng = random.Random(612)
    dur = 0.48
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Razor steel blade falling metallic gleam + vicious cleave impact
    whoosh = svf_sweep(make_noise(int(SAMPLE_RATE * 0.20), rng), "bandpass", 5400.0, 1400.0, q=3.2)
    mix_into(out, [s * math.sin(math.pi * i / len(whoosh)) for i, s in enumerate(whoosh)], 0.0, 0.72)
    blade = modal_strike(0.28, 2380.0, [(1.0, 0.52, 8.0), (1.47, 0.36, 11.0), (2.21, 0.22, 15.0)], rng, attack_ms=2.0)
    mix_into(out, blade, 0.02, 0.52)
    # Heavy chopping block thud
    mix_into(out, synth_pitch_sweep(0.24, 175.0, 38.0, amp=0.98, exp_decay=6.5, harm2=0.30), 0.15)
    crunch = svf_sweep(make_pink_noise(int(SAMPLE_RATE * 0.18), rng), "bandpass", 1900.0, 420.0, q=1.6)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.032)) for i, s in enumerate(crunch)], 0.15, 0.78)
    out = add_hallway_reverb(soft_clip(out, 1.6), wet=0.26, decay=0.38)
    return finalize(out, target_peak=0.88, fade_in_ms=1.5, fade_out_ms=16.0)


def gen_mine_blast() -> list[float]:
    rng = random.Random(613)
    dur = 0.58
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Concussive mine explosion: sub shockwave + roaring lowpass blast + flying debris cracks
    mix_into(out, synth_pitch_sweep(0.38, 220.0, 34.0, amp=1.0, exp_decay=5.0, curve=0.55, harm2=0.35), 0.0)
    roar = svf_sweep(make_pink_noise(n, rng), "lowpass", 4200.0, 260.0, q=1.1, curve=0.65)
    for i in range(n):
        out[i] += roar[i] * math.exp(-(i / n) * 4.5) * 0.95
    for off in (0.04, 0.11, 0.19, 0.29):
        deb = biquad_filter(make_noise(int(SAMPLE_RATE * 0.05), rng), "bandpass", 3200.0, q=2.4)
        mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.011)) for i, s in enumerate(deb)], off, 0.55)
    out = add_hallway_reverb(soft_clip(out, 2.0), wet=0.30, decay=0.42)
    return finalize(out, target_peak=0.88, fade_in_ms=1.5, fade_out_ms=18.0)


def gen_talisman() -> list[float]:
    rng = random.Random(616)
    dur = 0.46
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Taoist talisman paper snap + sacred bronze bell exorcism seal
    snap = svf_sweep(make_noise(int(SAMPLE_RATE * 0.10), rng), "bandpass", 4200.0, 1800.0, q=2.2)
    mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.018)) for i, s in enumerate(snap)], 0.0, 0.72)
    seal_bell = modal_strike(
        0.42,
        1174.66,  # D6
        [(1.0, 0.62, 5.2), (1.5, 0.35, 6.8), (2.37, 0.24, 9.5), (3.58, 0.14, 13.0)],
        rng,
        attack_ms=0.8,
    )
    mix_into(out, seal_bell, 0.03, 0.76)
    mix_into(out, synth_pitch_sweep(0.22, 660.0, 330.0, amp=0.36, exp_decay=6.5), 0.04)
    out = add_hallway_reverb(out, wet=0.32, decay=0.44)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=16.0)


def gen_trap_net() -> list[float]:
    rng = random.Random(618)
    dur = 0.42
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Mechanical spring launch + rattling iron chains cinching shut
    mix_into(out, synth_pitch_sweep(0.14, 160.0, 420.0, amp=0.58, exp_decay=9.0, harm2=0.25), 0.0)
    for idx, off in enumerate([0.02, 0.07, 0.125, 0.185, 0.25]):
        f = 1850.0 + (idx % 3) * 420.0
        link = modal_strike(0.08, f, [(1.0, 0.55, 28.0), (1.77, 0.42, 34.0), (2.91, 0.28, 44.0)], rng, attack_ms=0.4)
        mix_into(out, link, off, 0.62 * (1.0 - idx * 0.10))
    whoosh = svf_sweep(make_noise(int(SAMPLE_RATE * 0.16), rng), "bandpass", 1800.0, 3800.0, q=1.8)
    mix_into(out, [s * math.sin(math.pi * i / len(whoosh)) for i, s in enumerate(whoosh)], 0.0, 0.45)
    out = add_hallway_reverb(out, wet=0.22, decay=0.32)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=14.0)


# ===========================================================================
# 5. 猛鬼挠门、破门、挥爪、咆哮、狂暴、震撼、撤退、警报、淘汰 (22 SFX)
# ===========================================================================

def gen_door_scratch_1() -> list[float]:
    rng = random.Random(701)
    dur = 0.34
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Sharp claws raking wood/metal door + hollow door impact
    raw_n = make_noise(n, rng)
    scrape1 = svf_sweep(raw_n, "bandpass", 2900.0, 1450.0, q=4.0)
    scrape2 = svf_sweep(raw_n, "bandpass", 5200.0, 2600.0, q=4.8)
    sin_fn = math.sin
    exp_fn = math.exp
    for i in range(n):
        t = i / n
        env = sin_fn(math.pi * min(1.0, t / 0.85)) * exp_fn(-t * 2.4) if t < 0.85 else 0.0
        rasp = 0.62 + 0.38 * sin_fn(TWO_PI * 52.0 * t)
        out[i] = (scrape1[i] * 0.72 + scrape2[i] * 0.50) * env * rasp
    mix_into(out, synth_pitch_sweep(0.15, 148.0, 48.0, amp=0.78, exp_decay=8.5, harm2=0.2), 0.0)
    out = add_hallway_reverb(soft_clip(out, 1.65), wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=12.0)


def gen_door_scratch_2() -> list[float]:
    rng = random.Random(702)
    dur = 0.34
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Heavy double fist pounding + vibrating iron door frame rattle
    for off, gain in [(0.0, 0.94), (0.145, 0.80)]:
        mix_into(out, synth_pitch_sweep(0.15, 138.0, 42.0, amp=gain, exp_decay=8.2, harm2=0.25), off)
        rattle = modal_strike(0.12, 340.0, [(1.0, 0.55, 18.0), (1.68, 0.42, 24.0), (2.72, 0.25, 32.0)], rng, attack_ms=0.8)
        mix_into(out, rattle, off, gain * 0.52)
        slap = biquad_filter(make_pink_noise(int(SAMPLE_RATE * 0.08), rng), "bandpass", 680.0, q=1.8)
        mix_into(out, [s * math.exp(-i / (SAMPLE_RATE * 0.018)) for i, s in enumerate(slap)], off, gain * 0.65)
    out = add_hallway_reverb(soft_clip(out, 1.75), wet=0.24, decay=0.35)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=12.0)


def gen_door_scratch_3() -> list[float]:
    rng = random.Random(703)
    dur = 0.34
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Double savage claw rake + guttural door-side snarl
    for off in (0.0, 0.12):
        seg_n = int(SAMPLE_RATE * 0.11)
        s = svf_sweep(make_noise(seg_n, rng), "bandpass", 4400.0, 1900.0, q=4.2)
        mix_into(out, [x * math.sin(math.pi * i / seg_n) for i, x in enumerate(s)], off, 0.78)
    snarl = soft_clip(synth_pitch_sweep(0.24, 122.0, 72.0, amp=0.58, exp_decay=4.0, harm2=0.55, harm3=0.35), 2.7)
    mix_into(out, snarl, 0.03)
    out = add_hallway_reverb(out, wet=0.22, decay=0.34)
    return finalize(out, target_peak=0.86, fade_in_ms=1.5, fade_out_ms=12.0)


def _gen_ghost_attack(seed: int, duration: float, pitch: float, tear_start: float) -> list[float]:
    rng = random.Random(seed)
    n = int(SAMPLE_RATE * duration)
    voice = [0.0] * n
    phase = 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        pitch_hz = pitch * (1.17 - 0.52 * t / duration) + 9.0 * math.sin(TWO_PI * 23.0 * t)
        phase += TWO_PI * pitch_hz / SAMPLE_RATE
        growl = math.tanh(2.1 * (
            math.sin(phase) + 0.48 * math.sin(phase * 2.0) + 0.36 * math.sin(phase * 0.5)
        ))
        envelope = min(1.0, t / 0.035) * math.exp(-max(0.0, t - 0.055) * 11.0)
        voice[i] = envelope * (growl + rng.uniform(-0.28, 0.28))

    throat = svf_sweep(voice, "bandpass", 560.0, 310.0, q=2.1)
    mouth = svf_sweep(voice, "bandpass", 1250.0, 710.0, q=2.8)
    rasp = biquad_filter(voice, "bandpass", 2430.0, q=2.4)
    out = [0.23 * v + 0.75 * a + 0.50 * b + 0.28 * c for v, a, b, c in zip(voice, throat, mouth, rasp)]

    # A short rise into the cut, with a second, narrower burst from the trailing claws.
    air = make_noise(int(SAMPLE_RATE * 0.16), rng)
    tear = svf_sweep(air, "bandpass", 5300.0, 1200.0, q=1.2)
    for i in range(len(tear)):
        t = i / SAMPLE_RATE
        cut = min(1.0, t / 0.008) * math.exp(-max(0.0, t - 0.008) * 38.0)
        trailing = 0.36 * math.exp(-((t - 0.033) / 0.007) ** 2)
        tear[i] *= cut + trailing
    mix_into(out, tear, offset_sec=tear_start, gain=1.6)
    out = add_hallway_reverb(soft_clip(out, 1.5), wet=0.22, decay=0.38)
    return finalize(out, target_peak=0.88, fade_out_ms=22.0)


def gen_ghost_attack_1() -> list[float]:
    return _gen_ghost_attack(811, 0.34, 105.0, 0.075)


def gen_ghost_attack_2() -> list[float]:
    return _gen_ghost_attack(812, 0.36, 86.0, 0.095)


def gen_ghost_attack_3() -> list[float]:
    return _gen_ghost_attack(813, 0.33, 124.0, 0.062)


def _gen_ghost_kill_voice(seed: int, duration: float, pitch: float, cackle: bool) -> list[float]:
    rng = random.Random(seed)
    voice_duration = duration - 0.22
    voice = [0.0] * int(SAMPLE_RATE * voice_duration)
    phase = 0.0
    for i in range(len(voice)):
        t = i / SAMPLE_RATE
        progress = t / voice_duration
        if cackle:
            pulse = 0.5 + 0.5 * math.sin(TWO_PI * (8.0 * t - 3.0 * t * t))
            pitch_hz = pitch - 55.0 * progress + 50.0 * pulse
            articulation = 0.12 + 0.88 * pulse ** 2
        else:
            pitch_hz = pitch + 215.0 * math.sin(math.pi * progress) - 130.0 * progress
            articulation = 0.78 + 0.22 * math.sin(TWO_PI * 17.0 * t)
        pitch_hz += 14.0 * math.sin(TWO_PI * 20.0 * t)
        phase += TWO_PI * pitch_hz / SAMPLE_RATE
        source = (
            math.sin(phase) + 0.50 * math.sin(phase * 2.0) + 0.29 * math.sin(phase * 3.0)
            + 0.37 * math.sin(phase * 0.51) + 0.25 * math.sin(phase * 1.062)
        )
        envelope = min(1.0, t / 0.032, (voice_duration - t) / 0.12)
        voice[i] = envelope * articulation * (math.tanh(source * 1.65) + rng.uniform(-0.32, 0.32))

    throat = svf_sweep(voice, "bandpass", 610.0, 340.0, q=2.4)
    vowel = svf_sweep(voice, "bandpass", 940.0 if cackle else 1980.0, 720.0, q=2.8)
    hiss = svf_sweep(voice, "bandpass", 3150.0, 1630.0, q=1.8)
    out = [0.24 * v + 0.72 * a + 0.64 * b + 0.38 * c for v, a, b, c in zip(voice, throat, vowel, hiss)]
    out.extend([0.0] * (int(SAMPLE_RATE * duration) - len(out)))
    out = add_hallway_reverb(soft_clip(out, 1.8), wet=0.68, decay=0.76, damp=0.17)
    return finalize(out, target_peak=0.90, fade_in_ms=5.0, fade_out_ms=42.0)


def gen_ghost_kill_voice_1() -> list[float]:
    return _gen_ghost_kill_voice(821, 0.76, 167.0, cackle=True)


def gen_ghost_kill_voice_2() -> list[float]:
    return _gen_ghost_kill_voice(822, 0.70, 328.0, cackle=False)


def gen_door_break_1() -> list[float]:
    rng = random.Random(711)
    dur = 0.78
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Violent wooden door shatter + flying splinters + banshee shriek
    mix_into(out, synth_pitch_sweep(0.32, 175.0, 34.0, amp=0.98, exp_decay=4.8, harm2=0.32), 0.0)
    crash = svf_sweep(make_pink_noise(n, rng), "lowpass", 4800.0, 420.0, q=1.1)
    for i in range(n):
        out[i] += crash[i] * math.exp(-(i / n) * 4.5) * 0.85
    for off, f0 in [(0.03, 3400.0), (0.09, 2600.0), (0.17, 3900.0), (0.26, 2200.0)]:
        spl = biquad_filter(make_noise(int(SAMPLE_RATE * 0.065), rng), "bandpass", f0, q=2.6)
        mix_into(out, [x * math.exp(-i / (SAMPLE_RATE * 0.015)) for i, x in enumerate(spl)], off, 0.68)
    screech = soft_clip(synth_pitch_sweep(0.46, 980.0, 390.0, amp=0.34, exp_decay=3.4, harm2=0.4), 2.1)
    mix_into(out, screech, 0.08)
    out = add_hallway_reverb(out, wet=0.34, decay=0.46)
    return finalize(out, target_peak=0.88, fade_in_ms=2.0, fade_out_ms=20.0)


def gen_door_break_2() -> list[float]:
    rng = random.Random(712)
    dur = 0.78
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Iron door hinges ripping off + colossal slam + abyssal growl
    wrench = soft_clip(synth_pitch_sweep(0.18, 620.0, 1140.0, amp=0.45, exp_decay=3.6, harm2=0.5), 2.3)
    mix_into(out, wrench, 0.0)
    mix_into(out, synth_pitch_sweep(0.36, 152.0, 32.0, amp=0.98, exp_decay=4.2, harm2=0.35), 0.10)
    clang = modal_strike(0.42, 460.0, [(1.0, 0.55, 6.0), (1.73, 0.45, 7.5), (2.89, 0.32, 10.0), (4.12, 0.20, 14.0)], rng, attack_ms=1.0)
    mix_into(out, clang, 0.10, 0.62)
    growl = soft_clip(synth_pitch_sweep(0.46, 112.0, 58.0, amp=0.58, exp_decay=2.8, harm2=0.6, harm3=0.4), 2.9)
    mix_into(out, growl, 0.18)
    out = add_hallway_reverb(out, wet=0.34, decay=0.46)
    return finalize(out, target_peak=0.88, fade_in_ms=2.0, fade_out_ms=20.0)


def gen_ghost_roar_1() -> list[float]:
    rng = random.Random(801)
    dur = 0.92
    n = int(SAMPLE_RATE * dur)
    # Abyssal Dream-Hunter multi-formant roar (3 vocal formants + breathy rasp)
    raw = [0.0] * n
    p1 = p2 = p_sub = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    uni = rng.uniform
    for i in range(n):
        t = i / n
        f0 = 112.0 - 46.0 * (t ** 0.8) + 9.0 * sin_fn(TWO_PI * 18.0 * t)
        p1 += TWO_PI * f0 / SAMPLE_RATE
        p2 += TWO_PI * (f0 * 1.498) / SAMPLE_RATE
        p_sub += TWO_PI * (f0 * 0.5) / SAMPLE_RATE
        voice = (
            sin_fn(p1)
            + 0.60 * sin_fn(p1 * 2.0)
            + 0.42 * sin_fn(p1 * 3.0)
            + 0.28 * sin_fn(p1 * 4.0)
            + 0.45 * sin_fn(p2)
            + 0.55 * sin_fn(p_sub)
        )
        env = min(1.0, t / 0.09) * exp_fn(-max(0.0, t - 0.12) * 2.5)
        raw[i] = (voice + uni(-0.30, 0.30)) * env
    f1 = svf_sweep(raw, "bandpass", 420.0, 290.0, q=2.4)
    f2 = svf_sweep(raw, "bandpass", 1050.0, 720.0, q=2.8)
    f3 = biquad_filter(raw, "bandpass", 2450.0, q=3.2)
    out = [0.72 * a + 0.58 * b + 0.28 * c + 0.24 * r for a, b, c, r in zip(f1, f2, f3, raw)]
    out = add_hallway_reverb(soft_clip(out, 2.5), wet=0.36, decay=0.48)
    return finalize(out, target_peak=0.88, fade_in_ms=4.0, fade_out_ms=24.0)


def gen_ghost_roar_2() -> list[float]:
    rng = random.Random(802)
    dur = 0.92
    n = int(SAMPLE_RATE * dur)
    # Spectral banshee wail descent with eerie minor-2nd clash + sub rumble
    raw = [0.0] * n
    p1 = p2 = p_sub = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    uni = rng.uniform
    for i in range(n):
        t = i / n
        f = 580.0 - 360.0 * (t ** 0.72) + 18.0 * sin_fn(TWO_PI * 14.0 * t)
        p1 += TWO_PI * f / SAMPLE_RATE
        p2 += TWO_PI * (f * 1.059) / SAMPLE_RATE
        p_sub += TWO_PI * 62.0 / SAMPLE_RATE
        env = min(1.0, t / 0.08) * exp_fn(-max(0.0, t - 0.11) * 2.6)
        raw[i] = (
            sin_fn(p1) + 0.85 * sin_fn(p2) + 0.35 * sin_fn(p1 * 2.0) + 0.48 * sin_fn(p_sub) + uni(-0.26, 0.26)
        ) * env
    shriek = svf_sweep(raw, "bandpass", 1550.0, 740.0, q=2.0)
    out = [0.68 * s + 0.42 * r for s, r in zip(shriek, raw)]
    out = add_hallway_reverb(soft_clip(out, 2.2), wet=0.38, decay=0.50)
    return finalize(out, target_peak=0.88, fade_in_ms=4.0, fade_out_ms=24.0)


def gen_ghost_roar_3() -> list[float]:
    rng = random.Random(803)
    dur = 0.92
    n = int(SAMPLE_RATE * dur)
    # Guttural AM-fluttering monster snarl + chilling rising overtone
    raw = [0.0] * n
    p1 = p_over = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    uni = rng.uniform
    for i in range(n):
        t = i / n
        f0 = 84.0 + 28.0 * sin_fn(math.pi * t)
        p1 += TWO_PI * f0 / SAMPLE_RATE
        p_over += TWO_PI * (340.0 + 220.0 * t) / SAMPLE_RATE
        flutter = 0.52 + 0.48 * sin_fn(TWO_PI * 36.0 * t)
        env = min(1.0, t / 0.08) * exp_fn(-max(0.0, t - 0.15) * 2.4)
        gravel = math.tanh((sin_fn(p1) + 0.65 * sin_fn(p1 * 2.0) + 0.35 * sin_fn(p1 * 3.0) + uni(-0.28, 0.28)) * 2.5)
        raw[i] = (gravel * flutter + 0.28 * sin_fn(p_over)) * env
    out = biquad_filter(raw, "lowpass", 2600.0)
    out = add_hallway_reverb(out, wet=0.34, decay=0.46)
    return finalize(out, target_peak=0.88, fade_in_ms=4.0, fade_out_ms=24.0)


def gen_ghost_rage_1() -> list[float]:
    rng = random.Random(812)
    dur = 0.72
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Escalating blood-moon fury howl + rapid pounding pulse
    p = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    uni = rng.uniform
    for i in range(n):
        t = i / n
        f = 180.0 + 320.0 * (t ** 0.62) * exp_fn(-max(0.0, t - 0.55) * 3.0)
        p += TWO_PI * f / SAMPLE_RATE
        pulse = 0.58 + 0.42 * sin_fn(TWO_PI * 19.0 * t)
        env = min(1.0, t / 0.07) * exp_fn(-max(0.0, t - 0.24) * 2.4)
        raw = math.tanh((sin_fn(p) + 0.55 * sin_fn(p * 1.5) + uni(-0.18, 0.18)) * 2.4)
        out[i] = raw * pulse * env
    mix_into(out, synth_pitch_sweep(0.32, 120.0, 44.0, amp=0.72, exp_decay=3.8, harm2=0.3), 0.04)
    out = add_hallway_reverb(out, wet=0.34, decay=0.45)
    return finalize(out, target_peak=0.88, fade_in_ms=3.0, fade_out_ms=18.0)


def gen_ghost_rage_2() -> list[float]:
    rng = random.Random(813)
    dur = 0.72
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Double-octave demonic fury screech + burning distortion sweep
    p1 = p2 = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    uni = rng.uniform
    for i in range(n):
        t = i / n
        f = 140.0 + 260.0 * sin_fn(math.pi * min(1.0, t * 1.25))
        p1 += TWO_PI * f / SAMPLE_RATE
        p2 += TWO_PI * (f * 2.02) / SAMPLE_RATE
        env = min(1.0, t / 0.08) * exp_fn(-max(0.0, t - 0.22) * 2.5)
        out[i] = math.tanh((sin_fn(p1) + 0.65 * sin_fn(p2) + uni(-0.22, 0.22)) * 2.5) * env
    flare = svf_sweep(make_noise(n, rng), "bandpass", 900.0, 4200.0, q=2.2)
    for i in range(n):
        out[i] += flare[i] * math.sin(math.pi * (i / n)) * 0.35
    out = add_hallway_reverb(out, wet=0.34, decay=0.45)
    return finalize(out, target_peak=0.88, fade_in_ms=3.0, fade_out_ms=18.0)


def gen_ghost_shock_1() -> list[float]:
    rng = random.Random(811)
    dur = 0.74
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Reverse vacuum swell -> heavy EMP shockwave bass drop + paralyzing ring-mod static
    swell_n = int(SAMPLE_RATE * 0.22)
    swell = svf_sweep(make_noise(swell_n, rng), "bandpass", 650.0, 3800.0, q=2.2)
    for i in range(swell_n):
        t = i / swell_n
        out[i] += swell[i] * (t ** 2.2) * 0.72
    mix_into(out, synth_pitch_sweep(0.50, 260.0, 32.0, amp=1.0, exp_decay=3.8, curve=0.55, harm2=0.35), 0.20)
    pa = pb = 0.0
    start_i = int(0.20 * SAMPLE_RATE)
    rem = n - start_i
    for i in range(rem):
        t = i / rem
        pa += TWO_PI * (480.0 - 290.0 * t) / SAMPLE_RATE
        pb += TWO_PI * 137.0 / SAMPLE_RATE
        out[start_i + i] += math.sin(pa) * math.sin(pb) * math.exp(-t * 4.2) * 0.45
    out = add_hallway_reverb(soft_clip(out, 1.9), wet=0.32, decay=0.44)
    return finalize(out, target_peak=0.88, fade_in_ms=3.0, fade_out_ms=20.0)


def gen_ghost_shock_2() -> list[float]:
    rng = random.Random(814)
    dur = 0.74
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Ground slam + cascading electrical shutdown power-down sweep
    mix_into(out, synth_pitch_sweep(0.42, 220.0, 34.0, amp=0.98, exp_decay=4.0, curve=0.55, harm2=0.35), 0.04)
    mix_into(out, synth_pitch_sweep(0.58, 1650.0, 160.0, amp=0.42, exp_decay=2.8, curve=0.85, harm2=0.3), 0.06)
    arc = svf_sweep(make_noise(n, rng), "bandpass", 5200.0, 720.0, q=2.5)
    for i in range(n):
        t = i / n
        out[i] += arc[i] * math.exp(-t * 3.8) * 0.55
    out = add_hallway_reverb(soft_clip(out, 1.85), wet=0.32, decay=0.44)
    return finalize(out, target_peak=0.88, fade_in_ms=3.0, fade_out_ms=20.0)


def gen_ghost_retreat() -> list[float]:
    rng = random.Random(819)
    dur = 0.68
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Wounded ghost receding spectral groan fading into corridor mist
    raw = [0.0] * n
    p1 = p2 = 0.0
    sin_fn = math.sin
    for i in range(n):
        t = i / n
        f = 340.0 - 210.0 * (t ** 0.7) + 12.0 * sin_fn(TWO_PI * 10.0 * t)
        p1 += TWO_PI * f / SAMPLE_RATE
        p2 += TWO_PI * (f * 0.5) / SAMPLE_RATE
        env = min(1.0, t / 0.10) * math.exp(-t * 3.0)
        raw[i] = (sin_fn(p1) * 0.6 + sin_fn(p2) * 0.55 + rng.uniform(-0.18, 0.18)) * env
    whoosh = svf_sweep(raw, "lowpass", 1800.0, 320.0, q=1.5)
    wind = svf_sweep(make_pink_noise(n, rng), "bandpass", 1400.0, 380.0, q=2.4)
    for i in range(n):
        t = i / n
        out[i] = whoosh[i] * 0.85 + wind[i] * math.sin(math.pi * t) * 0.35
    out = add_hallway_reverb(out, wet=0.42, decay=0.52)
    return finalize(out, target_peak=0.84, fade_in_ms=4.0, fade_out_ms=26.0)


def gen_alarm_1() -> list[float]:
    rng = random.Random(901)
    dur = 0.62
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Haunted dorm urgent dissonant klaxon (F5 vs F#5 alternating)
    p1 = p2 = 0.0
    sin_fn = math.sin
    exp_fn = math.exp
    for i in range(n):
        t = i / SAMPLE_RATE
        phase_idx = int(t / 0.15) % 2
        f = 698.46 if phase_idx == 0 else 739.99
        p1 += TWO_PI * f / SAMPLE_RATE
        p2 += TWO_PI * (f * 0.5) / SAMPLE_RATE
        lt = (t % 0.15) / 0.15
        env = min(1.0, lt / 0.07) * exp_fn(-lt * 2.1) * exp_fn(-t * 0.7)
        out[i] = (math.tanh((sin_fn(p1) + 0.35 * sin_fn(p1 * 3.0)) * 1.6) * 0.6 + sin_fn(p2) * 0.32) * env
    hiss = biquad_filter(make_noise(n, rng), "bandpass", 2200.0, q=2.2)
    for i in range(n):
        out[i] += hiss[i] * 0.05
    out = add_hallway_reverb(out, wet=0.28, decay=0.40)
    return finalize(out, target_peak=0.86, fade_in_ms=2.0, fade_out_ms=16.0)


def gen_alarm_2() -> list[float]:
    rng = random.Random(902)
    dur = 0.62
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Panic double heartbeat + chilling iron school-bell strikes
    mix_into(out, synth_pitch_sweep(0.17, 108.0, 40.0, amp=0.86, exp_decay=7.2), 0.0)
    mix_into(out, synth_pitch_sweep(0.17, 98.0, 38.0, amp=0.76, exp_decay=7.2), 0.25)
    for off in (0.02, 0.16, 0.30, 0.44):
        b = modal_strike(0.16, 1046.5, [(1.0, 0.52, 11.0), (1.06, 0.42, 12.0), (2.41, 0.24, 16.0)], rng, attack_ms=0.6)
        mix_into(out, b, off, 0.58)
    out = add_hallway_reverb(out, wet=0.28, decay=0.42)
    return finalize(out, target_peak=0.86, fade_in_ms=2.0, fade_out_ms=16.0)


def gen_eliminated_1() -> list[float]:
    rng = random.Random(951)
    dur = 0.78
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Classic horror orchestral sting: dissonant cluster + heavy sub boom
    mix_into(out, synth_pitch_sweep(0.40, 126.0, 32.0, amp=0.98, exp_decay=3.6, harm2=0.30), 0.0)
    for f in [440.0, 466.16, 622.25, 880.0, 932.33]:
        tone = synth_pitch_sweep(0.58, f, f * 0.95, amp=0.26, exp_decay=4.0, harm2=0.25)
        mix_into(out, tone, 0.01)
    burst = svf_sweep(make_noise(int(SAMPLE_RATE * 0.26), rng), "bandpass", 3200.0, 1100.0, q=1.8)
    mix_into(out, [x * math.exp(-i / (SAMPLE_RATE * 0.05)) for i, x in enumerate(burst)], 0.0, 0.55)
    out = add_hallway_reverb(soft_clip(out, 1.8), wet=0.36, decay=0.48)
    return finalize(out, target_peak=0.88, fade_in_ms=2.5, fade_out_ms=22.0)


def gen_eliminated_2() -> list[float]:
    rng = random.Random(952)
    dur = 0.78
    n = int(SAMPLE_RATE * dur)
    out = [0.0] * n
    # Chilling descending spectral wail + hollow dorm door slam
    mix_into(out, synth_pitch_sweep(0.28, 152.0, 38.0, amp=0.88, exp_decay=5.2, harm2=0.25), 0.0)
    mix_into(out, synth_pitch_sweep(0.62, 780.0, 210.0, amp=0.46, exp_decay=3.0, harm2=0.28), 0.03)
    breath = svf_sweep(make_pink_noise(n, rng), "bandpass", 1800.0, 620.0, q=2.6)
    for i in range(n):
        t = i / n
        out[i] += breath[i] * math.sin(math.pi * t) * math.exp(-t * 2.2) * 0.55
    out = add_hallway_reverb(out, wet=0.38, decay=0.50)
    return finalize(out, target_peak=0.88, fade_in_ms=2.5, fade_out_ms=22.0)


# ===========================================================================
# 6. 无缝循环立体声 BGM & 动态危机心跳层 (3 Stereo Tracks)
# ===========================================================================

def _normalize_stereo(left: list[float], right: list[float], target_peak: float = 0.80) -> tuple[list[float], list[float]]:
    n = len(left)
    ml = sum(left) / n
    mr = sum(right) / n
    left = [x - ml for x in left]
    right = [x - mr for x in right]
    peak = max(max(abs(x) for x in left), max(abs(x) for x in right), 1e-9)
    scale = target_peak / peak
    return (
        [clamp(x * scale, -1.0, 1.0) for x in left],
        [clamp(x * scale, -1.0, 1.0) for x in right],
    )


def _make_seamless_pink_loop(n: int, rng: random.Random, cutoff_lo: float, cutoff_hi: float) -> list[float]:
    """Generate band-limited pink noise seamlessly crossfaded across loop boundary."""
    extra = int(SAMPLE_RATE * 1.5)
    raw = make_pink_noise(n + extra, rng)
    filt = biquad_filter(biquad_filter(raw, "highpass", cutoff_lo, q=0.7), "lowpass", cutoff_hi, q=0.8)
    out = filt[:n]
    # Equal-power crossfade overlap at loop seam
    for i in range(extra):
        t = i / extra
        w_old = math.cos(t * math.pi * 0.5)
        w_new = math.sin(t * math.pi * 0.5)
        out[i] = out[i] * w_new + filt[n + i] * w_old
    return out


def gen_bgm_lobby() -> tuple[list[float], list[float]]:
    """16s seamless stereo haunted dorm lobby ambience: cold wind, D-minor cello drone, eerie music-box drops."""
    rng = random.Random(2001)
    dur = 16.0
    n = int(SAMPLE_RATE * dur)
    left = [0.0] * n
    right = [0.0] * n

    # 1. Slow breathing stereo dark cello/sub drone (integer cycles over 16s for 100% seamless loop)
    # D2=73.42 -> 1175/16=73.4375, A2=110.0, F3=174.625, Eb3=155.5625 (Phrygian tension)
    sin_fn = math.sin
    step = TWO_PI / n
    for i in range(n):
        u = i * step  # 0 .. 2*pi over 16s
        sw1 = 0.65 + 0.35 * sin_fn(u * 2.0)
        sw2 = 0.55 + 0.45 * sin_fn(u * 1.0 + 1.2)
        pan_l = 0.72 + 0.28 * sin_fn(u * 1.0)
        pan_r = 0.72 - 0.28 * sin_fn(u * 1.0)

        d2 = sin_fn(u * 1175.0) + 0.38 * sin_fn(u * 2350.0) + 0.16 * sin_fn(u * 3525.0)
        a2 = sin_fn(u * 1760.0) * 0.42
        f3 = sin_fn(u * 2794.0) * (0.20 * (0.5 + 0.5 * sin_fn(u * 2.0 - 0.8)))
        eb3 = sin_fn(u * 2489.0) * (0.14 * max(0.0, sin_fn(u * 1.0 + 2.2)))

        base = (d2 * 0.40 * sw1 + a2 * 0.28 * sw2 + f3 + eb3)
        left[i] += base * pan_l * 0.55
        right[i] += base * pan_r * 0.55

    # 2. Cold corridor wind drifting gently across stereo field
    wind_l = _make_seamless_pink_loop(n, rng, 140.0, 680.0)
    wind_r = _make_seamless_pink_loop(n, rng, 170.0, 740.0)
    for i in range(n):
        u = i * step
        g_l = 0.55 + 0.45 * sin_fn(u * 2.0)
        g_r = 0.55 + 0.45 * sin_fn(u * 2.0 + 1.7)
        left[i] += wind_l[i] * g_l * 0.34
        right[i] += wind_r[i] * g_r * 0.34

    # 3. Sparse eerie haunted music-box notes (D Phrygian: D5, F5, Eb5, A4, Bb4, E5)
    motif = [
        (0.5, 587.33, 0.32, 0.68),
        (2.5, 698.46, 0.68, 0.32),
        (4.5, 622.25, 0.42, 0.58),
        (7.0, 440.00, 0.62, 0.38),
        (9.5, 587.33, 0.35, 0.65),
        (11.5, 466.16, 0.70, 0.30),
        (13.5, 659.25, 0.50, 0.50),
    ]
    for off, freq, gl, gr in motif:
        note = modal_strike(
            2.1,
            freq,
            [(1.0, 0.55, 1.8), (1.004, 0.35, 2.2), (2.0, 0.18, 3.4)],
            rng,
            attack_ms=8.0,
        )
        note = add_hallway_reverb(note, wet=0.45, decay=0.52)
        mix_loop(left, note, off, 0.24 * gl)
        mix_loop(right, note, off, 0.24 * gr)

    # 4. Distant grandfather clock soft tick every 2 seconds
    for sec in range(0, 16, 2):
        f_clk = 1150.0 if (sec % 4 == 0) else 920.0
        clk = modal_strike(0.06, f_clk, [(1.0, 0.5, 48.0), (2.2, 0.25, 70.0)], rng, attack_ms=0.5)
        pan_l = 0.65 if (sec % 4 == 0) else 0.35
        mix_loop(left, clk, float(sec), 0.11 * pan_l)
        mix_loop(right, clk, float(sec), 0.11 * (1.0 - pan_l))

    return _normalize_stereo(left, right, target_peak=0.76)


def gen_bgm_battle() -> tuple[list[float], list[float]]:
    """16s seamless stereo midnight survival BGM: dark brooding synth bass pulse + tense strings + corridor air."""
    rng = random.Random(2002)
    dur = 16.0
    n = int(SAMPLE_RATE * dur)
    left = [0.0] * n
    right = [0.0] * n

    sin_fn = math.sin
    step = TWO_PI / n

    # 1. Dark atmospheric Phrygian string bed (D2 / A2 / Eb3 / F3)
    for i in range(n):
        u = i * step
        sw = 0.65 + 0.35 * sin_fn(u * 4.0)
        # Subtle bass progression across 4 bars (4s each): D -> Bb -> C -> A (expressed via crossfaded harmonics)
        bar_t = (i / SAMPLE_RATE) % 16.0
        if bar_t < 4.0:
            root_mul = 1175.0  # D2
        elif bar_t < 8.0:
            root_mul = 932.0   # Bb1
        elif bar_t < 12.0:
            root_mul = 1046.0  # C2
        else:
            root_mul = 880.0   # A1
        # Smooth bar edges
        local_bar = bar_t % 4.0
        bar_env = min(1.0, local_bar / 0.12) * min(1.0, (4.0 - local_bar) / 0.12)

        bass = (sin_fn(u * root_mul) + 0.42 * sin_fn(u * root_mul * 2.0) + 0.18 * sin_fn(u * root_mul * 3.0)) * bar_env
        pad_hi = (sin_fn(u * 2350.0) * 0.22 + sin_fn(u * 2489.0) * 0.18 * (0.5 + 0.5 * sin_fn(u * 2.0)))
        pan = 0.22 * sin_fn(u * 2.0)
        left[i] += (bass * 0.42 + pad_hi * sw) * (0.78 + pan)
        right[i] += (bass * 0.42 + pad_hi * sw) * (0.78 - pan)

    # 2. Tense stalking percussion pulse (120 BPM = 0.5s beat, 32 beats in 16s)
    for beat in range(32):
        t_off = beat * 0.5
        strong = (beat % 4 == 0)
        syncopated = (beat % 4 == 2)
        if strong:
            kick = synth_pitch_sweep(0.20, 92.0, 38.0, amp=0.58, exp_decay=8.5, harm2=0.18)
            mix_loop(left, kick, t_off, 0.72)
            mix_loop(right, kick, t_off, 0.72)
        elif syncopated:
            thump = synth_pitch_sweep(0.16, 76.0, 36.0, amp=0.38, exp_decay=9.5)
            mix_loop(left, thump, t_off, 0.60)
            mix_loop(right, thump, t_off, 0.60)
        # Subtle ghostly metallic hi-hat / clock tick on off-beats
        if beat % 2 == 1:
            shk = biquad_filter(make_noise(int(SAMPLE_RATE * 0.04), rng), "bandpass", 3600.0, q=3.2)
            shk = [s * math.exp(-k / (SAMPLE_RATE * 0.008)) for k, s in enumerate(shk)]
            pl = 0.62 if (beat % 4 == 1) else 0.38
            mix_loop(left, shk, t_off, 0.14 * pl)
            mix_loop(right, shk, t_off, 0.14 * (1.0 - pl))

    # 3. Eerie synth arpeggio whisper in background (every 2s)
    arp_notes = [293.66, 349.23, 311.13, 440.0, 293.66, 311.13, 261.63, 220.0]
    for idx, f in enumerate(arp_notes):
        off = idx * 2.0 + 0.25
        tone = modal_strike(0.95, f, [(1.0, 0.52, 3.2), (2.0, 0.20, 5.2)], rng, attack_ms=10.0)
        pl = 0.32 if (idx % 2 == 0) else 0.68
        mix_loop(left, tone, off, 0.22 * pl)
        mix_loop(right, tone, off, 0.22 * (1.0 - pl))

    # 4. Subtle dark corridor wind bed
    wind_l = _make_seamless_pink_loop(n, rng, 180.0, 820.0)
    wind_r = _make_seamless_pink_loop(n, rng, 210.0, 880.0)
    for i in range(n):
        left[i] += wind_l[i] * 0.16
        right[i] += wind_r[i] * 0.16

    return _normalize_stereo(left, right, target_peak=0.78)


def gen_bgm_danger_heartbeat() -> tuple[list[float], list[float]]:
    """8s seamless stereo adaptive high-tension layer: visceral urgent heartbeat + horror string tremolo."""
    rng = random.Random(2003)
    dur = 8.0
    n = int(SAMPLE_RATE * dur)
    left = [0.0] * n
    right = [0.0] * n

    # 1. Urgent 120 BPM double-thump heartbeat (16 beats in 8s, 0.5s apart? 105~120BPM -> 12 cycles in 8s = 90 BPM lub-dub, intense & natural)
    cycles = 12
    period = dur / cycles
    for c in range(cycles):
        t0 = c * period
        # LUB (strong chest impact)
        lub = synth_pitch_sweep(0.18, 96.0, 34.0, amp=0.95, exp_decay=7.0, harm2=0.20)
        # DUB (tighter secondary valve snap ~0.18s later)
        dub = synth_pitch_sweep(0.15, 84.0, 32.0, amp=0.74, exp_decay=8.2, harm2=0.16)
        mix_loop(left, lub, t0, 0.90)
        mix_loop(right, lub, t0, 0.90)
        mix_loop(left, dub, t0 + 0.18, 0.85)
        mix_loop(right, dub, t0 + 0.18, 0.85)

    # 2. Chilling horror dissonant tremolo strings (minor 2nd high tension bed)
    sin_fn = math.sin
    step = TWO_PI / n
    for i in range(n):
        u = i * step
        trem = 0.62 + 0.38 * sin_fn(u * 48.0)  # 6 Hz bow tremolo
        swell = 0.55 + 0.45 * sin_fn(u * 2.0)
        # F#4 (370 Hz -> 2960/8) + G4 (392 Hz -> 3136/8) + high eerie C#5 (554 Hz -> 4432/8)
        s1 = sin_fn(u * 2960.0) * 0.24
        s2 = sin_fn(u * 3136.0) * 0.22
        s3 = sin_fn(u * 4432.0) * 0.11
        str_val = (s1 + s2 + s3) * trem * swell
        left[i] += str_val * (0.72 + 0.28 * sin_fn(u * 1.0))
        right[i] += str_val * (0.72 - 0.28 * sin_fn(u * 1.0))

    # 3. High-pressure cold hiss
    hiss_l = _make_seamless_pink_loop(n, rng, 900.0, 3400.0)
    hiss_r = _make_seamless_pink_loop(n, rng, 1000.0, 3600.0)
    for i in range(n):
        u = i * step
        env = 0.45 + 0.55 * (0.5 + 0.5 * sin_fn(u * 12.0))
        left[i] += hiss_l[i] * env * 0.14
        right[i] += hiss_r[i] * env * 0.14

    return _normalize_stereo(left, right, target_peak=0.82)


# ===========================================================================
# Asset Registry (63 SFX + 3 BGM = 66 OGG files)
# ===========================================================================

SFX_SPECS: dict[str, Callable[[], list[float]]] = {
    "sfx_start_bell.ogg": gen_start_bell,
    "sfx_start_wind.ogg": gen_start_wind,
    "sfx_start_heartbeat.ogg": gen_start_heartbeat,
    "sfx_countdown_tick_1.ogg": gen_countdown_tick_1,
    "sfx_countdown_tick_2.ogg": gen_countdown_tick_2,
    "sfx_sleep_lock_1.ogg": gen_sleep_lock_1,
    "sfx_sleep_lock_2.ogg": gen_sleep_lock_2,
    "sfx_footstep_1.ogg": gen_footstep_1,
    "sfx_footstep_2.ogg": gen_footstep_2,
    "sfx_footstep_3.ogg": gen_footstep_3,
    "sfx_footstep_4.ogg": gen_footstep_4,
    "sfx_ui_click_1.ogg": gen_ui_click_1,
    "sfx_ui_click_2.ogg": gen_ui_click_2,
    "sfx_ui_deny.ogg": gen_ui_deny,
    "sfx_build_1.ogg": gen_build_1,
    "sfx_build_2.ogg": gen_build_2,
    "sfx_upgrade_1.ogg": gen_upgrade_1,
    "sfx_upgrade_2.ogg": gen_upgrade_2,
    "sfx_upgrade_3.ogg": gen_upgrade_3,
    "sfx_upgrade_max.ogg": gen_upgrade_max,
    "sfx_coin_1.ogg": gen_coin_1,
    "sfx_coin_2.ogg": gen_coin_2,
    "sfx_repair_1.ogg": gen_repair_1,
    "sfx_repair_2.ogg": gen_repair_2,
    "sfx_holy_heal.ogg": gen_holy_heal,
    "sfx_shield_activate.ogg": gen_shield_activate,
    "sfx_attack_turret_1.ogg": gen_turret_1,
    "sfx_attack_turret_2.ogg": gen_turret_2,
    "sfx_attack_turret_3.ogg": gen_turret_3,
    "sfx_attack_turret_heavy_1.ogg": gen_turret_heavy_1,
    "sfx_attack_turret_heavy_2.ogg": gen_turret_heavy_2,
    "sfx_attack_frost_1.ogg": gen_frost_1,
    "sfx_attack_frost_2.ogg": gen_frost_2,
    "sfx_attack_tesla_1.ogg": gen_tesla_1,
    "sfx_attack_tesla_2.ogg": gen_tesla_2,
    "sfx_attack_guillotine.ogg": gen_guillotine,
    "sfx_attack_mine.ogg": gen_mine_blast,
    "sfx_attack_talisman.ogg": gen_talisman,
    "sfx_attack_trap_net.ogg": gen_trap_net,
    "sfx_door_scratch_1.ogg": gen_door_scratch_1,
    "sfx_door_scratch_2.ogg": gen_door_scratch_2,
    "sfx_door_scratch_3.ogg": gen_door_scratch_3,
    "sfx_ghost_attack_1.ogg": gen_ghost_attack_1,
    "sfx_ghost_attack_2.ogg": gen_ghost_attack_2,
    "sfx_ghost_attack_3.ogg": gen_ghost_attack_3,
    "sfx_door_break_1.ogg": gen_door_break_1,
    "sfx_door_break_2.ogg": gen_door_break_2,
    "sfx_ghost_roar_1.ogg": gen_ghost_roar_1,
    "sfx_ghost_roar_2.ogg": gen_ghost_roar_2,
    "sfx_ghost_roar_3.ogg": gen_ghost_roar_3,
    "sfx_ghost_rage_1.ogg": gen_ghost_rage_1,
    "sfx_ghost_rage_2.ogg": gen_ghost_rage_2,
    "sfx_ghost_shock_1.ogg": gen_ghost_shock_1,
    "sfx_ghost_shock_2.ogg": gen_ghost_shock_2,
    "sfx_ghost_retreat.ogg": gen_ghost_retreat,
    "sfx_alarm_1.ogg": gen_alarm_1,
    "sfx_alarm_2.ogg": gen_alarm_2,
    "sfx_eliminated_1.ogg": gen_eliminated_1,
    "sfx_eliminated_2.ogg": gen_eliminated_2,
    "sfx_ghost_kill_voice_1.ogg": gen_ghost_kill_voice_1,
    "sfx_ghost_kill_voice_2.ogg": gen_ghost_kill_voice_2,
    "sfx_victory.ogg": gen_victory,
    "sfx_defeat.ogg": gen_defeat,
}

BGM_SPECS: dict[str, Callable[[], tuple[list[float], list[float]]]] = {
    "bgm_lobby.ogg": gen_bgm_lobby,
    "bgm_battle.ogg": gen_bgm_battle,
    "bgm_danger_heartbeat.ogg": gen_bgm_danger_heartbeat,
}


def _pack_wav_bytes_mono(samples: list[float], sample_rate: int = SAMPLE_RATE) -> bytes:
    pcm = [max(-32767, min(32767, int(round(s * 32767.0)))) for s in samples]
    raw_bytes = struct.pack("<" + "h" * len(pcm), *pcm)
    buf = BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(raw_bytes)
    return buf.getvalue()


def _pack_wav_bytes_stereo(left: list[float], right: list[float], sample_rate: int = SAMPLE_RATE) -> bytes:
    interleaved: list[int] = []
    for l_val, r_val in zip(left, right):
        interleaved.append(max(-32767, min(32767, int(round(l_val * 32767.0)))))
        interleaved.append(max(-32767, min(32767, int(round(r_val * 32767.0)))))
    raw_bytes = struct.pack("<" + "h" * len(interleaved), *interleaved)
    buf = BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(2)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(raw_bytes)
    return buf.getvalue()


def encode_wav_to_ogg(wav_bytes: bytes, out_path: Path, quality: float = 4.0) -> None:
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise RuntimeError("ffmpeg is required to encode OGG Vorbis assets")
    out_path.parent.mkdir(parents=True, exist_ok=True)
    proc = subprocess.run(
        [
            ffmpeg,
            "-y",
            "-hide_banner",
            "-loglevel",
            "error",
            "-f",
            "wav",
            "-i",
            "pipe:0",
            "-c:a",
            "libvorbis",
            "-q:a",
            str(quality),
            "-fflags",
            "+bitexact",
            str(out_path),
        ],
        input=wav_bytes,
        capture_output=True,
        check=False,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"ffmpeg failed for {out_path.name}: {proc.stderr.decode('utf-8', errors='replace')}")


def generate_all(output_dir: Path, clean_legacy_wavs: bool = False) -> list[Path]:
    output_dir.mkdir(parents=True, exist_ok=True)
    if clean_legacy_wavs:
        for legacy in output_dir.glob("sfx_*.wav"):
            legacy.unlink()

    written: list[Path] = []
    for filename, fn in SFX_SPECS.items():
        samples = fn()
        wav_bytes = _pack_wav_bytes_mono(samples)
        out_path = output_dir / filename
        encode_wav_to_ogg(wav_bytes, out_path, quality=4.0)
        written.append(out_path)

    for filename, fn in BGM_SPECS.items():
        left, right = fn()
        wav_bytes = _pack_wav_bytes_stereo(left, right)
        out_path = output_dir / filename
        encode_wav_to_ogg(wav_bytes, out_path, quality=3.5)
        written.append(out_path)

    return written


def main() -> None:
    default_out = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"
    parser = argparse.ArgumentParser(description="Generate 44.1 kHz OGG Vorbis horror SFX & BGM assets.")
    parser.add_argument("--out", type=Path, default=default_out, help="Output directory for OGG files")
    parser.add_argument(
        "--clean-legacy",
        action="store_true",
        help="Remove legacy sfx_*.wav files in the output directory",
    )
    args = parser.parse_args()
    paths = generate_all(args.out, clean_legacy_wavs=args.clean_legacy)
    total_bytes = sum(p.stat().st_size for p in paths)
    print(f"Generated {len(paths)} horror audio assets in {args.out} ({total_bytes} bytes total)")


if __name__ == "__main__":
    main()
