"""Веб-оболочка: сбой старта виден, а не превращается в пустой экран (D-56)."""

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
INDEX = ROOT / "composeApp/src/wasmJsMain/resources/index.html"
SW = ROOT / "composeApp/src/wasmJsMain/resources/sw.js"
BUILD = ROOT / "composeApp/build.gradle.kts"


class BootPageTest(unittest.TestCase):

    def setUp(self):
        self.index = INDEX.read_text(encoding="utf-8")
        self.sw = SW.read_text(encoding="utf-8")

    def test_failed_start_shows_a_reason(self):
        self.assertIn('id="boot-error"', self.index)
        self.assertIn("__nomadBootFail", self.index)
        self.assertIn("Приложение не запустилось", self.index)

    def test_boot_page_offers_retry_copy_and_reset(self):
        for button in ("boot-retry", "boot-copy", "boot-reset"):
            self.assertIn('id="%s"' % button, self.index, "нет кнопки %s" % button)

    def test_reset_clears_reason_for_the_breakage_itself(self):
        self.assertIn("caches.delete", self.index)
        self.assertIn("unregister", self.index)
        self.assertIn("localStorage.removeItem", self.index)

    def test_skeleton_never_disappears_into_nothing(self):
        self.assertIn("var GIVE_UP = 60000", self.index)
        self.assertIn("hasCanvas", self.index)
        self.assertIn("function ready()", self.index)

    def test_wasm_script_failure_is_reported(self):
        self.assertRegex(self.index, r'src="composeApp\.js"\s+onerror=')

    def test_reported_address_has_no_hash(self):
        self.assertNotIn("location.href", self.index, "в сведения попадает хеш с одноразовым токеном")
        self.assertIn("location.origin + location.pathname", self.index)

    def test_browser_without_webassembly_gets_a_hint(self):
        self.assertIn("WebAssembly", self.index)
        self.assertIn("18.2", self.index)

    def test_service_worker_cache_is_per_build(self):
        self.assertIn("@BUILD_ID@", self.sw)
        self.assertIn("@BUILD_ID@", (ROOT / "composeApp/src/wasmJsMain/resources/index.html").read_text(encoding="utf-8"))
        self.assertIn('"sw.js"', BUILD.read_text(encoding="utf-8"))

    def test_slow_network_falls_back_to_cache(self):
        self.assertIn("NETWORK_TIMEOUT", self.sw)
        self.assertIn("Promise.race", self.sw)


if __name__ == "__main__":
    unittest.main()
