import sys,unittest,json
from pathlib import Path
from datetime import date
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/'services/ai-intelligence'))
from app.llm.contextual import checked,build_context,interpret
from app.agents.local_parser import local_parse
from app.agents.turn import llm_node

class ContextTests(unittest.TestCase):
    def state(self,text='deliver Monday afternoon to my new address Green Park, near Library, Pune 411041'):
        return {'text':text,'today':'2026-12-26','language':'hinglish','reason_code':'ADDRESS_ISSUE','expected_field':'line1','history':[{'actor':'AGENT','text':'Which new address?'},{'actor':'CUSTOMER','text':'my phone 9876543210, email a@example.com'}],'draft':{'intent':'address','pincode':'411041','pending_action_id':'secret-not-for-model'}}
    def test_context(self):
        ctx=build_context(self.state()); self.assertEqual(ctx['draft']['intent'],'address');self.assertNotIn('pending_action_id',ctx['draft']);self.assertIn('Which new address?',ctx['history'][0]['text']);self.assertNotIn('9876543210',str(ctx));self.assertNotIn('a@example.com',str(ctx))
    def test_grounded(self):
        result={'intent':'combined','language':'en','fields':{'line1':{'value':'Green Park','evidence':'Green Park'},'landmark':{'value':'Library','evidence':'Library'},'city':{'value':'Mumbai','evidence':'Pune'},'date':{'value':'2026-12-28','evidence':'Monday'},'slot':{'value':'afternoon','evidence':'afternoon'}}}
        out=checked(result,self.state());self.assertEqual(out['line1'],'Green Park');self.assertEqual(out['date'],'2026-12-28');self.assertNotIn('city',out)
    def test_no_fabrication_or_tool(self):
        with self.assertRaises(ValueError):checked({'intent':'execute_sql'},self.state())
    def test_no_model_only_confirmation(self):
        s=self.state('maybe');s['draft']['awaiting_confirmation']='address';self.assertEqual(checked({'intent':'confirm','language':'en'},s)['intent'],'clarify')
    def test_model_not_only_keywords(self):
        s=self.state('Monday afternoon');s['result']=local_parse(s['text'],date(2026,12,26))
        with patch('app.agents.turn.contextual_enabled',return_value=True),patch('app.agents.turn.contextual_interpret',return_value={'intent':'schedule','date':'2026-12-28','slot':'afternoon','language':'en','nlu_source':'gemini_context'}) as call:
            self.assertEqual(llm_node(s)['result']['nlu_source'],'gemini_context');self.assertEqual(call.call_args.args[0]['draft']['intent'],'address')
    def test_llm_json_transport_mocked(self):
        s=self.state();data={'intent':'address','language':'en','fields':{'line1':{'value':'Green Park','evidence':'Green Park'}}}
        with patch('app.llm.contextual.enabled',return_value=True),patch('app.llm.contextual.gemini',return_value={'candidates':[{'content':{'parts':[{'text':json.dumps(data)}]}}]}) as call:
            self.assertEqual(interpret(s)['line1'],'Green Park');self.assertIn('systemInstruction',call.call_args.args[1]);self.assertIn('history',call.call_args.args[1]['contents'][0]['parts'][0]['text'])
    def test_address_choice_natural_fallback(self):
        for text, expected, flag in [
            ("I've moved there", "address", "explicit_address_change"),
            ("That's where I live now", "address", "explicit_address_change"),
            ("Bring it where you normally do", "schedule", "existing_address_only"),
            ("Leave the destination as it was", "schedule", "existing_address_only")]:
            s=self.state(text);s['draft']['address_choice']=True;s['result']=local_parse(text,date(2026,12,26))
            with patch('app.agents.turn.contextual_enabled',return_value=False):
                result=llm_node(s)['result']
            self.assertEqual(result['intent'],expected);self.assertTrue(result[flag])
    def test_address_choice_is_not_confirmation(self):
        s=self.state("yes");s['draft']['address_choice']=True;s['result']=local_parse("yes",date(2026,12,26))
        result=llm_node(s)['result']
        self.assertNotIn('explicit_address_change',result);self.assertNotIn('existing_address_only',result)
    def test_model_failure_visible(self):
        s=self.state('kal bhejo order');s['result']=local_parse(s['text'],date(2026,12,26))
        with patch('app.agents.turn.contextual_enabled',return_value=True),patch('app.agents.turn.contextual_interpret',side_effect=RuntimeError()),patch('app.agents.turn.classify_local',return_value={}):
            self.assertEqual(llm_node(s)['result']['nlu_source'],'local_model_unavailable')
    def test_pin_correction_after_denial(self):
        s=self.state("pincode 411041")
        s["draft"].update(line1="Flat 4",city="Mumbai",landmark="Library",expected_field="pincode")
        result=checked({"intent":"clarify","fields":{"pincode":{"value":"411041","evidence":"411041"}}},s)
        self.assertEqual(result["intent"],"address")
        self.assertEqual(result["pincode"],"411041")
        self.assertNotIn("city",result)
    def test_frustration_not_landmark(self):
        s=self.state("i told you already")
        result=checked({"intent":"followup","fields":{"landmark":{"value":s["text"],"evidence":s["text"]}}},s)
        self.assertNotIn("landmark",result)
        self.assertEqual(result["intent"],"followup")
    def test_grounded_frustration(self):
        s=self.state("I've already explained this twice")
        r=checked({"intent":"followup","customer_frustrated":True,"frustration_evidence":"explained this twice"},s)
        self.assertTrue(r["customer_frustrated"])
        r=checked({"intent":"followup","customer_frustrated":True,"frustration_evidence":"angry"},s)
        self.assertNotIn("customer_frustrated",r)
    def test_screenshot_typo(self):
        s=local_parse('rescd ule tommorow'.replace('rescd ule','rescdule'),date(2026,12,26),'hinglish');self.assertEqual(s['intent'],'schedule');self.assertEqual(s['date'],'2026-12-27');self.assertNotIn('slot',s)
    def test_quantity_not_rto(self):
        s=self.state('I ordered one but got five items');s['result']=local_parse(s['text'],date(2026,12,26));self.assertEqual(llm_node(s)['result']['intent'],'quantity_issue')
if __name__=='__main__':unittest.main()
