import unittest
from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from app.rag.chunking.chunker import chunks
from app.evaluation.score import accuracy
from app.agents.local_parser import local_parse
from datetime import date
class Modules(unittest.TestCase):
    def test_chunk_overlap(self):
        text="".join(chr(65+i%26) for i in range(1500))
        parts=chunks(text)
        self.assertEqual(parts[0][-100:],parts[1][:100])
    def test_score(self):self.assertEqual(accuracy(["a","b"],["a","c"]),.5)
    def test_stop(self):self.assertEqual(local_parse("STOP",date.today())["intent"],"stop")
if __name__=="__main__":unittest.main()
