import unittest
from evaluate import build_report, point_errors, summarize

def row(image, detected=True, x=0.5):
    pts = [{"index": i, "x": x, "y": 0.2 if i < 23 else 0.6, "z": 0, "visibility": 0.9} for i in range(33)] if detected else []
    return {"image": image, "imageWidth": 100, "imageHeight": 100, "detected": detected,
            "landmarks": pts, "processingTimeMs": 10.0, "error": None}

TRUTH = {"11": [0.5, 0.2], "12": [0.5, 0.2], "23": [0.5, 0.6], "24": [0.5, 0.6]}

class EvaluateTest(unittest.TestCase):
    def test_exact_prediction(self):
        errors, pck = point_errors(row("a"), TRUTH)
        self.assertEqual((max(errors), sum(pck)), (0.0, 4.0))

    def test_miss_counts_against_pck(self):
        self.assertEqual(point_errors(row("a", detected=False), TRUTH)[1], [0.0] * 4)

    def test_far_prediction_fails_pck(self):
        self.assertEqual(sum(point_errors(row("a", x=0.9), TRUTH)[1]), 0.0)

    def test_empty_scene_false_positive(self):
        s = summarize([dict(row("a"), person=False)], {})
        self.assertEqual((s["false_positives"], s["detection_rate"], s["pck_0.2"]), (1, None, None))

    def test_report_flags_small_set_and_no_truth(self):
        text = build_report([row("a")], [{"image": "a", "tags": "near", "person": "yes"}], {})
        self.assertIn("INCOMPLETE: 1 of 50", text)
        self.assertIn("accuracy is NOT measured", text)

if __name__ == "__main__":
    unittest.main()
