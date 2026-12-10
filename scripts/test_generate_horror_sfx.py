import importlib.util
import math
import struct
import unittest
import wave
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
RAW_DIR = REPO_ROOT / "app" / "src" / "main" / "res" / "raw"
GEN_PATH = Path(__file__).resolve().parent / "generate-horror-sfx.py"

EXPECTED_FILES = [
    "sfx_start_bell.wav",
    "sfx_start_wind.wav",
    "sfx_start_heartbeat.wav",
    "sfx_countdown_tick.wav",
    "sfx_sleep_lock_1.wav",
    "sfx_sleep_lock_2.wav",
    "sfx_build_1.wav",
    "sfx_build_2.wav",
    "sfx_upgrade_1.wav",
    "sfx_upgrade_2.wav",
    "sfx_upgrade_3.wav",
    "sfx_upgrade_max.wav",
    "sfx_attack_turret_1.wav",
    "sfx_attack_turret_2.wav",
    "sfx_attack_turret_3.wav",
    "sfx_attack_tech_1.wav",
    "sfx_attack_tech_2.wav",
    "sfx_attack_tech_3.wav",
    "sfx_door_scratch_1.wav",
    "sfx_door_scratch_2.wav",
    "sfx_door_scratch_3.wav",
    "sfx_door_break_1.wav",
    "sfx_door_break_2.wav",
    "sfx_ghost_roar_1.wav",
    "sfx_ghost_roar_2.wav",
    "sfx_ghost_roar_3.wav",
    "sfx_ghost_skill_1.wav",
    "sfx_ghost_skill_2.wav",
    "sfx_alarm_1.wav",
    "sfx_alarm_2.wav",
    "sfx_eliminated_1.wav",
    "sfx_eliminated_2.wav",
    "sfx_repair.wav",
    "sfx_coin.wav",
    "sfx_victory.wav",
    "sfx_defeat.wav",
]

VARIANT_GROUPS = [
    ["sfx_start_bell.wav", "sfx_start_wind.wav", "sfx_start_heartbeat.wav"],
    ["sfx_sleep_lock_1.wav", "sfx_sleep_lock_2.wav"],
    ["sfx_build_1.wav", "sfx_build_2.wav"],
    ["sfx_upgrade_1.wav", "sfx_upgrade_2.wav", "sfx_upgrade_3.wav"],
    ["sfx_attack_turret_1.wav", "sfx_attack_turret_2.wav", "sfx_attack_turret_3.wav"],
    ["sfx_attack_tech_1.wav", "sfx_attack_tech_2.wav", "sfx_attack_tech_3.wav"],
    ["sfx_door_scratch_1.wav", "sfx_door_scratch_2.wav", "sfx_door_scratch_3.wav"],
    ["sfx_door_break_1.wav", "sfx_door_break_2.wav"],
    ["sfx_ghost_roar_1.wav", "sfx_ghost_roar_2.wav", "sfx_ghost_roar_3.wav"],
    ["sfx_ghost_skill_1.wav", "sfx_ghost_skill_2.wav"],
    ["sfx_alarm_1.wav", "sfx_alarm_2.wav"],
    ["sfx_eliminated_1.wav", "sfx_eliminated_2.wav"],
]


def load_pcm_samples(path: Path) -> tuple[int, list[int]]:
    with wave.open(str(path), "rb") as wf:
        assert wf.getnchannels() == 1, f"{path.name}: expected mono"
        assert wf.getsampwidth() == 2, f"{path.name}: expected 16-bit"
        rate = wf.getframerate()
        assert rate == 22050, f"{path.name}: expected 22050 Hz, got {rate}"
        frames = wf.readframes(wf.getnframes())
    count = len(frames) // 2
    samples = list(struct.unpack("<" + "h" * count, frames))
    return rate, samples


class HorrorSfxAssetsTest(unittest.TestCase):
    def test_all_36_wavs_exist_and_are_valid(self) -> None:
        self.assertEqual(36, len(EXPECTED_FILES))
        total_bytes = 0
        for name in EXPECTED_FILES:
            path = RAW_DIR / name
            self.assertTrue(path.is_file(), f"Missing WAV asset: {path}")
            total_bytes += path.stat().st_size

            rate, samples = load_pcm_samples(path)
            dur = len(samples) / rate
            self.assertGreaterEqual(dur, 0.12, f"{name} too short: {dur:.3f}s")
            self.assertLessEqual(dur, 1.25, f"{name} too long: {dur:.3f}s")

            rms = math.sqrt(sum((s / 32767.0) ** 2 for s in samples) / len(samples))
            self.assertGreaterEqual(rms, 0.02, f"{name} is near-silent (rms={rms:.4f})")

            peak = max(abs(s) for s in samples) / 32767.0
            self.assertLessEqual(peak, 0.99, f"{name} peak too high: {peak:.4f}")

            clipped_ratio = sum(1 for s in samples if abs(s) >= 32766) / len(samples)
            self.assertLessEqual(
                clipped_ratio,
                0.005,
                f"{name} has excessive clipping ({clipped_ratio:.4%})",
            )

        self.assertLess(
            total_bytes,
            1_100_000,
            f"Total WAV assets too large: {total_bytes} bytes",
        )

    def test_variants_within_each_group_have_distinct_waveforms(self) -> None:
        for group in VARIANT_GROUPS:
            loaded = [load_pcm_samples(RAW_DIR / name)[1] for name in group]
            for i in range(len(loaded)):
                for j in range(i + 1, len(loaded)):
                    a, b = loaded[i], loaded[j]
                    n = min(len(a), len(b))
                    diff = sum(abs(a[k] - b[k]) for k in range(n)) / (n * 32767.0)
                    self.assertGreater(
                        diff,
                        0.01,
                        f"Variants {group[i]} and {group[j]} are too similar (diff={diff:.5f})",
                    )

    def test_generator_specs_match_expected_files(self) -> None:
        spec = importlib.util.spec_from_file_location("generate_horror_sfx", GEN_PATH)
        self.assertIsNotNone(spec)
        module = importlib.util.module_from_spec(spec)
        assert spec is not None and spec.loader is not None
        spec.loader.exec_module(module)
        self.assertEqual(set(EXPECTED_FILES), set(module.SFX_SPECS.keys()))


if __name__ == "__main__":
    unittest.main()
