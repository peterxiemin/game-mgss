import importlib.util
import struct
import sys
import tempfile
import unittest
import zlib
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPTS_DIR.parent
MODULE_PATH = SCRIPTS_DIR / "security-check.py"
SPEC = importlib.util.spec_from_file_location("security_check", MODULE_PATH)
assert SPEC and SPEC.loader
mod = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = mod
SPEC.loader.exec_module(mod)


def _make_png(extra_chunks: list[tuple[bytes, bytes]]) -> bytes:
    def chunk(ctype: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(ctype + data) & 0xFFFFFFFF
        return struct.pack(">I4s", len(data), ctype) + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0)
    idat = zlib.compress(b"\x00\x00\x00\x00")
    parts = [mod.PNG_SIGNATURE, chunk(b"IHDR", ihdr)]
    for ctype, cdata in extra_chunks:
        parts.append(chunk(ctype, cdata))
    parts.append(chunk(b"IDAT", idat))
    parts.append(chunk(b"IEND", b""))
    return b"".join(parts)


class SecurityCheckTest(unittest.TestCase):
    def test_forbidden_files_vs_allowed(self) -> None:
        for bad in (
            "keystore.properties",
            "local.properties",
            ".env",
            ".env.local",
            "keys/release.jks",
            "certs/server.pem",
            ".memory/private/notes.md",
            "dist/app-release.apk",
            "firebase-service-account.json",
        ):
            findings = mod.check_forbidden_file(bad)
            self.assertTrue(findings, f"Expected forbidden-file finding for {bad}")
            self.assertEqual(findings[0].rule, "forbidden-file")

        for ok in (".env.example", "README.md", "app/build.gradle.kts", ".memory/public/MEMORY.md"):
            self.assertEqual(mod.check_forbidden_file(ok), [], f"Unexpected finding for {ok}")

    def test_personal_paths_detected_and_placeholders_allowed(self) -> None:
        linux_path = "/ho" + "me/alice/workspace/project"
        mac_path = "/Us" + "ers/bob/Desktop/key.jks"
        win_path = "C:\\Us" + "ers\\carol\\Documents\\secret.txt"
        content = f"{linux_path}\n{mac_path}\n{win_path}\n"
        findings = mod.scan_text("docs/sample.md", content)
        self.assertEqual([f.rule for f in findings], ["personal-path", "personal-path", "personal-path"])

        clean = "storeFile=/path/to/release.jks\nworkspace=<repo-root>/sub\n"
        self.assertEqual(mod.scan_text("README.md", clean), [])

    def test_personal_emails_detected_and_safe_domains_allowed(self) -> None:
        private_email = "developer" + "@private-domain.org"
        noreply_email = "12345+user" + "@users.noreply.github.com"
        example_email = "demo" + "@example.com"
        findings = mod.scan_text("notes.txt", f"{private_email}\n{noreply_email}\n{example_email}\n")
        self.assertEqual(len(findings), 1)
        self.assertEqual(findings[0].rule, "personal-email")
        self.assertEqual(findings[0].match, private_email)

    def test_secrets_detected_masked_and_placeholders_ignored(self) -> None:
        pem_header = "-----BEGIN " + "PRIVATE KEY-----"
        gh_tok = "ghp_" + "A1b2C3d4E5f6G7h8I9j0K1l2"
        gh_pat = "github_" + "pat_11ABCDEFG0123456789_abcdef"
        google_key = "AIza" + "SyDaB1234567890_cDeFgHiJkLmNoPqRsTuVw"
        aws_key = "AKIA" + "IOSFODNN7EXAMPLE"
        sk_key = "sk-" + "proj-1234567890abcdefghijklmnop"
        raw_pass = "SuperSecretPass99"
        sample_prop = "store" + "Password=" + raw_pass

        content = "\n".join([pem_header, gh_tok, gh_pat, google_key, aws_key, sk_key, sample_prop])
        findings = mod.scan_text("config.properties", content)
        self.assertEqual(len(findings), 7)
        self.assertTrue(all(f.rule == "secret-credential" for f in findings))

        formatted = mod.format_findings(findings)
        self.assertNotIn(gh_tok, formatted)
        self.assertNotIn(raw_pass, formatted)

        safe_gradle = (
            'val releaseStorePassword = keystoreProps.getProperty("storePassword")\n'
            "storePassword = releaseStorePassword\n"
            "keyPassword = releaseKeyPassword\n"
        )
        self.assertEqual(mod.scan_text("app/build.gradle.kts", safe_gradle), [])

        safe_docs = "storePassword=your-store-password\nMGSS_KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}\n"
        self.assertEqual(mod.scan_text("README.md", safe_docs), [])

    def test_private_ip_and_phone_detection(self) -> None:
        ip_val = "192.168." + "1.42"
        phone_val = "138" + "12345678"
        findings = mod.scan_text("debug.txt", f"host={ip_val}\ncontact={phone_val}\n")
        self.assertEqual([f.rule for f in findings], ["private-ip-or-phone", "private-ip-or-phone"])
        self.assertEqual(mod.scan_text("debug.txt", "version=138000000000\n"), [])

    def test_png_metadata_checks(self) -> None:
        clean_png = _make_png([])
        self.assertEqual(mod.scan_png_metadata("docs/clean.png", clean_png), [])

        exif_png = _make_png([(b"eXIf", b"MM\x00*\x00\x00\x00\x08")])
        exif_findings = mod.scan_png_metadata("docs/exif.png", exif_png)
        self.assertEqual([f.rule for f in exif_findings], ["binary-metadata"])

        leaked_path = "/ho" + "me/alice/secret.png"
        text_png = _make_png([(b"tEXt", b"Author\x00" + leaked_path.encode("utf-8"))])
        text_findings = mod.scan_png_metadata("docs/text.png", text_png)
        self.assertEqual([f.rule for f in text_findings], ["personal-path"])

    def test_inline_ignore_and_explicit_paths_mode(self) -> None:
        marker = "security-check:" + " ignore"
        leaked = "/ho" + "me/alice/tmp"
        self.assertEqual(mod.scan_text("notes.md", f"{leaked} # {marker}\n"), [])

        with tempfile.TemporaryDirectory() as tmp:
            tmp_root = Path(tmp)
            sample = tmp_root / "leak.txt"
            sample.write_text(f"{leaked}\n", encoding="utf-8")
            findings = mod.scan_repository(tmp_root, explicit_paths=["leak.txt"])
            self.assertEqual(len(findings), 1)
            self.assertEqual(findings[0].rule, "personal-path")

    def test_real_repository_passes_security_check(self) -> None:
        findings = mod.scan_repository(REPO_ROOT)
        self.assertEqual(findings, [], msg=mod.format_findings(findings))


if __name__ == "__main__":
    unittest.main()
