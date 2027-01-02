import unittest

from patch import BUNDLE, PATCHES, patch, transform, verify


class BundlePatchTest(unittest.TestCase):
    def test_roundtrip_and_reapplication(self):
        output = BUNDLE.read_bytes()
        original = verify(output)
        self.assertEqual(patch(original), output)
        for data in (output, original + b' '):
            with self.assertRaises(ValueError):
                patch(data)

    def test_each_target_is_required_and_unique(self):
        original = verify(BUNDLE.read_bytes()).decode()
        for target, _ in PATCHES:
            for invalid in (original.replace(target, ''), original + target):
                with self.subTest(target=target), self.assertRaises(ValueError):
                    transform(invalid)
