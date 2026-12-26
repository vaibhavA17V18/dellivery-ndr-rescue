"""Offline tests for safe result selection; actual model quality needs live evaluation."""
import sys,unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"services/ai-intelligence"))
from app.llm.semantic import choose,scores
from app.context.language import select,explicit_language
class Tests(unittest.TestCase):
    def test_similarity(self):
        self.assertEqual(choose(scores([1,0],{"address":[[1,0]],"schedule":[[0,1]]})),"address")
    def test_uncertainty(self):
        self.assertIsNone(choose({"address":.72,"schedule":.70}))
    def test_low_confidence(self):
        self.assertIsNone(choose({"address":.30,"schedule":.10}))
    def test_explicit(self):
        self.assertEqual(explicit_language("தமிழில்"),"ta")
    def test_script_overrides(self):
        self.assertEqual(select("कल सुबह","hi","en","en"),"hi")
    def test_short_reply(self):
        self.assertEqual(select("123456","en","ta",None),"ta")
    def test_roman_hint(self):
        self.assertEqual(select("naalai veetla iruppen","en","en","ta"),"ta")
if __name__=="__main__":unittest.main()
