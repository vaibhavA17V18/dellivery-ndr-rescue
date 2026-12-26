import sys,unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"services/ai-intelligence"))
from app.guardrails.field_input import valid_address_value,conversation_only,expected_value,natural_address
class FieldTest(unittest.TestCase):
    def test_chat_not_address(self):
        for s in ("done i did it bro","then what to now","I already told you","yes","thanks","what now?","हो गया"):
            self.assertFalse(valid_address_value("line1",s),s)
    def test_real_address(self):
        for s in ("Flat 4 Green Park","MG Road","Law College"):
            self.assertTrue(valid_address_value("line1",s),s)
    def test_city(self):
        self.assertTrue(valid_address_value("city","Pune"))
        self.assertFalse(valid_address_value("city","Pune 411041"))
    def test_pin(self):
        self.assertTrue(valid_address_value("pincode","411041"))
        self.assertFalse(valid_address_value("pincode","41104"))
    def test_label(self):
        self.assertFalse(valid_address_value("line1","city:Pune"))
    def test_natural_fields(self):
        self.assertEqual(expected_value("city","It is Pune"),"Pune")
        self.assertEqual(expected_value("line1","I live at Flat 4 Green Park"),"Flat 4 Green Park")
        self.assertIsNone(expected_value("line1","done I did it bro"))
        self.assertEqual(natural_address("Flat 4 Green Park, near Library, Pune 411041"), {"line1":"Flat 4 Green Park","landmark":"Library","city":"Pune","pincode":"411041"})
    def test_frustration(self):
        self.assertTrue(conversation_only("you keep asking the same question"))
if __name__=="__main__":unittest.main()
