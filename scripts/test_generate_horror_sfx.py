import importlib.util
import math
import struct
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
RAW_DIR = REPO_ROOT / "app" / "src" / "main" / "res" / "raw"
GEN_PATH = Path(__file__).resolve().parent / "generate-horror-sfx.py"

EXPECTED_SFX_FILES = [
    "sfx_start_bell.ogg",
    "sfx_start_wind.ogg",
    "sfx_start_heartbeat.ogg",
    "sfx_countdown_tick_1.ogg",
    "sfx_countdown_tick_2.ogg",
    "sfx_sleep_lock_1.ogg",
    "sfx_sleep_lock_2.ogg",
    "sfx_footstep_1.ogg",
    "sfx_footstep_2.ogg",
    "sfx_footstep_3.ogg",
    "sfx_footstep_4.ogg",
    "sfx_ui_click_1.ogg",
    "sfx_ui_click_2.ogg",
    "sfx_ui_deny.ogg",
    "sfx_build_1.ogg",
    "sfx_build_2.ogg",
    "sfx_upgrade_1.ogg",
    "sfx_upgrade_2.ogg",
    "sfx_upgrade_3.ogg",
    "sfx_upgrade_max.ogg",
    "sfx_coin_1.ogg",
    "sfx_coin_2.ogg",
    "sfx_repair_1.ogg",
    "sfx_repair_2.ogg",
    "sfx_holy_heal.ogg",
    "sfx_shield_activate.ogg",
    "sfx_attack_turret_1.ogg",
    "sfx_attack_turret_2.ogg",
    "sfx_attack_turret_3.ogg",
    "sfx_attack_turret_heavy_1.ogg",
    "sfx_attack_turret_heavy_2.ogg",
    "sfx_attack_frost_1.ogg",
    "sfx_attack_frost_2.ogg",
    "sfx_attack_tesla_1.ogg",
    "sfx_attack_tesla_2.ogg",
    "sfx_attack_guillotine.ogg",
    "sfx_attack_mine.ogg",
    "sfx_attack_talisman.ogg",
    "sfx_attack_trap_net.ogg",
    "sfx_door_scratch_1.ogg",
    "sfx_door_scratch_2.ogg",
    "sfx_door_scratch_3.ogg",
    "sfx_ghost_attack_1.ogg",
    "sfx_ghost_attack_2.ogg",
    "sfx_ghost_attack_3.ogg",
    "sfx_door_break_1.ogg",
    "sfx_door_break_2.ogg",
    "sfx_ghost_roar_1.ogg",
    "sfx_ghost_roar_2.ogg",
    "sfx_ghost_roar_3.ogg",
    "sfx_ghost_rage_1.ogg",
    "sfx_ghost_rage_2.ogg",
    "sfx_ghost_shock_1.ogg",
    "sfx_ghost_shock_2.ogg",
    "sfx_ghost_retreat.ogg",
    "sfx_alarm_1.ogg",
    "sfx_alarm_2.ogg",
    "sfx_eliminated_1.ogg",
    "sfx_eliminated_2.ogg",
    "sfx_ghost_kill_voice_1.ogg",
    "sfx_ghost_kill_voice_2.ogg",
    "sfx_victory.ogg",
    "sfx_defeat.ogg",
]

EXPECTED_BGM_FILES = [
    "bgm_lobby.ogg",
    "bgm_battle.ogg",
    "bgm_danger_heartbeat.ogg",
]

VARIANT_GROUPS = [
    ["sfx_start_bell.ogg", "sfx_start_wind.ogg", "sfx_start_heartbeat.ogg"],
    ["sfx_countdown_tick_1.ogg", "sfx_countdown_tick_2.ogg"],
    ["sfx_sleep_lock_1.ogg", "sfx_sleep_lock_2.ogg"],
    ["sfx_footstep_1.ogg", "sfx_footstep_2.ogg", "sfx_footstep_3.ogg", "sfx_footstep_4.ogg"],
    ["sfx_ui_click_1.ogg", "sfx_ui_click_2.ogg"],
    ["sfx_build_1.ogg", "sfx_build_2.ogg"],
    ["sfx_upgrade_1.ogg", "sfx_upgrade_2.ogg", "sfx_upgrade_3.ogg"],
    ["sfx_coin_1.ogg", "sfx_coin_2.ogg"],
    ["sfx_repair_1.ogg", "sfx_repair_2.ogg"],
    ["sfx_attack_turret_1.ogg", "sfx_attack_turret_2.ogg", "sfx_attack_turret_3.ogg"],
    ["sfx_attack_turret_heavy_1.ogg", "sfx_attack_turret_heavy_2.ogg"],
    ["sfx_attack_frost_1.ogg", "sfx_attack_frost_2.ogg"],
    ["sfx_attack_tesla_1.ogg", "sfx_attack_tesla_2.ogg"],
    ["sfx_door_scratch_1.ogg", "sfx_door_scratch_2.ogg", "sfx_door_scratch_3.ogg"],
    ["sfx_ghost_attack_1.ogg", "sfx_ghost_attack_2.ogg", "sfx_ghost_attack_3.ogg"],
    ["sfx_door_break_1.ogg", "sfx_door_break_2.ogg"],
    ["sfx_ghost_roar_1.ogg", "sfx_ghost_roar_2.ogg", "sfx_ghost_roar_3.ogg"],
    ["sfx_ghost_rage_1.ogg", "sfx_ghost_rage_2.ogg"],
    ["sfx_ghost_shock_1.ogg", "sfx_ghost_shock_2.ogg"],
    ["sfx_alarm_1.ogg", "sfx_alarm_2.ogg"],
    ["sfx_eliminated_1.ogg", "sfx_eliminated_2.ogg"],
    ["sfx_ghost_kill_voice_1.ogg", "sfx_ghost_kill_voice_2.ogg"],
]


def parse_ogg_vorbis_header(path: Path) -> tuple[int, int, float]:
    """Pure-Python OGG Vorbis header & duration parser (returns channels, sample_rate, duration_sec)."""
    raw = path.read_bytes()
    assert raw[:4] == b"OggS", f"{path.name}: missing OggS magic"
    idx = raw.find(b"\x01vorbis")
    assert idx != -1, f"{path.name}: missing Vorbis identification header"
    # Vorbis ID header layout after '\x01vorbis' (7 bytes):
    # vorbis_version (4B LE), audio_channels (1B), audio_sample_rate (4B LE)
    header_slice = raw[idx + 7 : idx + 16]
    version, channels, sample_rate = struct.unpack("<IBI", header_slice)
    assert version == 0, f"{path.name}: unexpected Vorbis version {version}"

    # Read granule_position from the last OggS page to determine exact sample count
    last_page = raw.rfind(b"OggS")
    assert last_page != -1 and last_page + 14 <= len(raw), f"{path.name}: truncated OggS page"
    granule_pos = struct.unpack("<q", raw[last_page + 6 : last_page + 14])[0]
    duration = granule_pos / float(sample_rate) if granule_pos > 0 else 0.0
    return channels, sample_rate, duration


class HorrorSfxAssetsTest(unittest.TestCase):
    def test_all_66_oggs_exist_and_are_valid_44100hz(self) -> None:
        self.assertEqual(63, len(EXPECTED_SFX_FILES))
        self.assertEqual(3, len(EXPECTED_BGM_FILES))

        legacy_wavs = list(RAW_DIR.glob("*.wav"))
        self.assertEqual([], legacy_wavs, f"Legacy WAVs should be removed: {legacy_wavs}")

        total_bytes = 0
        for name in EXPECTED_SFX_FILES:
            path = RAW_DIR / name
            self.assertTrue(path.is_file(), f"Missing SFX OGG asset: {path}")
            size = path.stat().st_size
            total_bytes += size
            self.assertGreater(size, 2500, f"{name} unexpectedly small ({size} B)")

            ch, rate, dur = parse_ogg_vorbis_header(path)
            self.assertEqual(1, ch, f"{name}: expected mono SFX")
            self.assertEqual(44100, rate, f"{name}: expected 44100 Hz")
            self.assertGreaterEqual(dur, 0.10, f"{name} too short: {dur:.3f}s")
            self.assertLessEqual(dur, 1.35, f"{name} too long: {dur:.3f}s")
            if name.startswith("sfx_ghost_attack_"):
                self.assertTrue(0.32 <= dur <= 0.38, f"{name}: bad attack duration {dur:.3f}s")
            if name.startswith("sfx_ghost_kill_voice_"):
                self.assertTrue(0.65 <= dur <= 0.80, f"{name}: bad kill voice duration {dur:.3f}s")

        expected_bgm_durs = {
            "bgm_lobby.ogg": 16.0,
            "bgm_battle.ogg": 16.0,
            "bgm_danger_heartbeat.ogg": 8.0,
        }
        for name in EXPECTED_BGM_FILES:
            path = RAW_DIR / name
            self.assertTrue(path.is_file(), f"Missing BGM OGG asset: {path}")
            size = path.stat().st_size
            total_bytes += size
            self.assertGreater(size, 40_000, f"{name} unexpectedly small ({size} B)")

            ch, rate, dur = parse_ogg_vorbis_header(path)
            self.assertEqual(2, ch, f"{name}: expected stereo BGM")
            self.assertEqual(44100, rate, f"{name}: expected 44100 Hz")
            self.assertAlmostEqual(expected_bgm_durs[name], dur, delta=0.15, msg=f"{name} bad duration {dur:.2f}s")

        self.assertLess(
            total_bytes,
            1_350_000,
            f"Total OGG audio assets too large: {total_bytes} bytes",
        )

    def test_variants_within_each_group_are_distinct(self) -> None:
        for group in VARIANT_GROUPS:
            payloads = [(RAW_DIR / name).read_bytes() for name in group]
            for i in range(len(payloads)):
                for j in range(i + 1, len(payloads)):
                    self.assertNotEqual(
                        payloads[i],
                        payloads[j],
                        f"Variants {group[i]} and {group[j]} have identical payloads",
                    )

    def test_generator_specs_match_expected_files_and_dsp_sanity(self) -> None:
        spec = importlib.util.spec_from_file_location("generate_horror_sfx", GEN_PATH)
        self.assertIsNotNone(spec)
        module = importlib.util.module_from_spec(spec)
        assert spec is not None and spec.loader is not None
        spec.loader.exec_module(module)
        self.assertEqual(set(EXPECTED_SFX_FILES), set(module.SFX_SPECS.keys()))
        self.assertEqual(set(EXPECTED_BGM_FILES), set(module.BGM_SPECS.keys()))

        # Spot-check DSP signal quality (no NaN, healthy RMS & peak) on representative generators
        for key in ("sfx_footstep_1.ogg", "sfx_attack_frost_1.ogg", "sfx_attack_tesla_1.ogg", "sfx_ghost_roar_1.ogg"):
            samples = module.SFX_SPECS[key]()
            self.assertTrue(samples)
            peak = max(abs(s) for s in samples)
            rms = math.sqrt(sum(s * s for s in samples) / len(samples))
            self.assertLessEqual(peak, 0.99, f"{key} peak too high: {peak}")
            self.assertGreaterEqual(rms, 0.02, f"{key} too quiet: rms={rms}")

        for key in EXPECTED_SFX_FILES:
            if key.startswith(("sfx_ghost_attack_", "sfx_ghost_kill_voice_", "sfx_door_", "sfx_ghost_roar_")):
                with self.subTest(key=key):
                    generate = module.SFX_SPECS[key]
                    samples = generate()
                    self.assertEqual(samples, generate())
                    self.assertTrue(all(math.isfinite(sample) for sample in samples))
                    self.assertGreaterEqual(math.sqrt(sum(s * s for s in samples) / len(samples)), 0.02)


if __name__ == "__main__":
    unittest.main()
