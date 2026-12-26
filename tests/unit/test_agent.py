import sys,unittest
from pathlib import Path
from datetime import date
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"services/ai-intelligence"))
from app.local_parser import local_parse
class Tests(unittest.TestCase):
    def test_date_slot(self):
        r=local_parse("Tomorrow morning",date(2026,12,25))
        self.assertEqual((r["intent"],r["date"],r["slot"]),("schedule","2026-12-26","morning"))
    def test_languages(self):
        self.assertEqual(local_parse("कल सुबह",date.today())["language"],"hi")
        self.assertEqual(local_parse("நாளை காலை",date.today())["language"],"ta")
    def test_stop_priority(self):
        self.assertEqual(local_parse("STOP tomorrow",date.today())["intent"],"stop")
    def test_not_mine(self):
        self.assertEqual(local_parse("This is not mine",date.today())["intent"],"refuse")
    def test_refund(self):
        self.assertEqual(local_parse("Please give me a refund",date.today())["intent"],"refund")
    def test_negated_cancel(self):
        self.assertEqual(local_parse("Please do not cancel",date.today())["intent"],"deny")
    def test_negated_schedule(self):
        self.assertEqual(local_parse("Not tomorrow morning",date.today())["intent"],"deny")
    def test_address_labels_and_typos(self):
        r=local_parse("address:Sample Road,landamark:Library, city:Sample City pincode :123456",date.today())
        self.assertEqual((r["intent"],r["line1"],r["landmark"],r["city"],r["pincode"]),("address","Sample Road","Library","Sample City","123456"))
    def test_mixed_action(self):
        r=local_parse("tommorow at 12 pm picode 123456",date.today())
        self.assertEqual((r["intent"],r["slot"]),("combined","afternoon"))
    def test_partial_address_no_invention(self):
        r=local_parse("picode:123456",date.today())
        self.assertEqual(r["intent"],"address")
        self.assertNotIn("line1",r)
    def test_labels_without_commas(self):
        r=local_parse("address:Sample Road city:Sample City pincode :123456",date.today())
        self.assertEqual((r["line1"],r["city"]),("Sample Road","Sample City"))
        self.assertNotIn("landmark",r)
if __name__=="__main__":unittest.main()
