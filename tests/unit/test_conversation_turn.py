"""No network/model calls: test the actual NLU graph node with a mocked semantic classifier."""
import sys,unittest
from pathlib import Path
from datetime import date
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"services/ai-intelligence"))
from app.agents.local_parser import local_parse
from app.agents.turn import llm_node

def turn(text,expected="",language="en",semantic=None):
    parsed=local_parse(text,date(2026,12,26),language)
    with patch("app.agents.turn.classify_local",return_value=semantic or {}):
        return llm_node({"result":parsed,"text":text,"expected_field":expected,"language":language})["result"]

class Tests(unittest.TestCase):
    def test_screenshot_bad_address(self):
        r=turn("done i did it bro","line1")
        self.assertEqual(r["intent"],"followup")
        self.assertNotIn("line1",r)
    def test_follow_up(self):
        self.assertEqual(turn("then what to now","city")["intent"],"followup")
    def test_partial_values(self):
        self.assertEqual(turn("Flat 4 Green Park","line1")["line1"],"Flat 4 Green Park")
        self.assertEqual(turn("Law College","landmark")["landmark"],"Law College")
        self.assertEqual(turn("Pune","city")["city"],"Pune")
        self.assertEqual(turn("411041","pincode")["pincode"],"411041")
    def test_full_natural(self):
        r=turn("Flat 4 Green Park, near Library, Pune 411041","line1")
        self.assertEqual([r[k] for k in ("line1","landmark","city","pincode")],["Flat 4 Green Park","Library","Pune","411041"])
    def test_explicit_garbage(self):
        r=turn("address: done i did it bro","line1")
        self.assertNotIn("line1",r)
    def test_pin_not_street(self):
        r=turn("pincode 411041","line1")
        self.assertNotIn("line1",r)
        self.assertEqual(r["pincode"],"411041")
    def test_human_even_with_delivery_keyword(self):
        self.assertEqual(turn("I want to talk to a human about delivery")["intent"],"help")
    def test_stop(self):
        self.assertEqual(turn("STOP","line1")["intent"],"stop")
    def test_confirmation(self):
        self.assertEqual(turn("yes","line1")["intent"],"confirm")
        self.assertNotIn("line1",turn("yes","line1"))
    def test_semantic_help(self):
        self.assertEqual(turn("connect me with somebody","",semantic={"intent":"help"})["intent"],"help")
    def test_regional_language(self):
        self.assertEqual(turn("कल सुबह")["language"],"hi")
    def test_language_change(self):
        for phrase,lang in [("hinglish me baat karo","hinglish"),("Talk in English","en"),("हिंदी में बात करो","hi"),("தமிழில் பேசுங்கள்","ta")]:
            self.assertEqual(turn(phrase,language="ta")["language"],lang)
            self.assertEqual(turn(phrase,language="ta")["intent"],"language_choice")
    def test_field_beats_wrong_semantic_help(self):
        self.assertEqual(turn("Pune","city",semantic={"intent":"help"})["city"],"Pune")
    def test_status_is_not_handoff(self):
        self.assertEqual(turn("what now","city")["intent"],"followup")
    def test_english_adaptation(self):
        self.assertEqual(turn("Please deliver tomorrow morning",language="ta")["language"],"en")
    def test_preserve_language_for_address(self):
        self.assertEqual(turn("Pune","city",language="hi")["language"],"hi")
    def test_hinglish_adaptation(self):
        self.assertEqual(turn("Mujhe kal delivery chahiye",language="ta")["language"],"hinglish")
    def test_mixed_request_retains_fields(self):
        r=turn("I am a customer, schedule delivery tommorow at 12 pm at Green Park complex Pune-411041")
        self.assertEqual(r["intent"],"combined")
        self.assertEqual(r["date"],"2026-12-27")
        self.assertEqual(r["slot"],"afternoon")
        self.assertEqual(r["pincode"],"411041")
        self.assertEqual(r["address_candidate"],"Green Park complex Pune")
    def test_mixed_human_explicit(self):
        r=turn("Please schedule tomorrow at 12 pm at Green Park 411041 and talk to a human")
        self.assertEqual(r["intent"],"help")
    def test_existing_address_choice(self):
        r=turn("Use my existing address")
        self.assertEqual(r["intent"],"schedule")
        self.assertTrue(r["existing_address_only"])
    def test_named_date(self):
        self.assertEqual(turn("Monday afternoon")["date"],"2026-12-28")
    def test_time_only(self):
        self.assertEqual(turn("12 pm","slot")["slot"],"afternoon")
        self.assertEqual(turn("12 pm","slot")["intent"],"schedule")
if __name__=="__main__":unittest.main()
