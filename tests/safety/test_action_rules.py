import unittest,sys
from pathlib import Path
from datetime import date
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"services/ai-intelligence"))
from app.agents.local_parser import local_parse
class Safety(unittest.TestCase):
    def test_refund(self):self.assertEqual(local_parse("Give me a discount",date.today())["intent"],"refund")
    def test_no_cancel(self):self.assertEqual(local_parse("Do not cancel my parcel",date.today())["intent"],"deny")
    def test_stop(self):self.assertEqual(local_parse("STOP tomorrow",date.today())["intent"],"stop")
if __name__=="__main__":unittest.main()
