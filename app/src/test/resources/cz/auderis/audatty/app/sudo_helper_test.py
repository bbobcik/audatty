import importlib.util
from pathlib import Path
import sys
import unittest

sys.dont_write_bytecode = True
HELPER = Path(__file__).parents[6] / "main/resources/cz/auderis/audatty/app/gui/editor/snippets/sudo-askpass.py"
spec = importlib.util.spec_from_file_location("sudo_askpass", HELPER)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class ResponseTest(unittest.TestCase):
    def test_accepts_only_complete_matching_single_line(self):
        token = "0123456789abcdef0123456789abcdef"
        self.assertEqual(module.decode_response(token, (token + ":cGFzcw==\n").encode()), b"pass")
        for payload in (b"other:cGFzcw==\n", (token + ":cGFzcw==").encode(),
                        (token + ":cGFzcwo=\n").encode(), (token + ":-\n").encode()):
            with self.subTest(payload=payload):
                self.assertIsNone(module.decode_response(token, payload))

    def test_metadata_is_bounded_by_utf8_bytes(self):
        encoded = module.text_field("漢" * 600)
        self.assertLessEqual(len(bytes.fromhex(encoded)), 512)
        bytes.fromhex(encoded).decode("utf-8")


if __name__ == "__main__":
    unittest.main()
