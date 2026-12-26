import sys,unittest
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/'services/ai-intelligence'))
from app.rag.retrieval import search
class Index:
    def count(self):return 2
    def get(self,include):return {'ids':['a','b'],'documents':['No address changes.','Friendly tone.']}
class PolicyRetrievalTest(unittest.TestCase):
    def test_provider_outage_preserves_restriction(self):
        with patch.object(search,'collection',return_value=Index()),patch.object(search,'query_embedding',side_effect=RuntimeError('unavailable')):
            result=search.retrieve('confirm','test')
        self.assertIn('address',result['restricted_actions'])
        self.assertEqual('local_fallback',result['policy_retrieval'])
    def test_storage_failure_does_not_bypass_policy(self):
        with patch.object(search,'collection',side_effect=RuntimeError('storage unavailable')):
            with self.assertRaises(RuntimeError):search.retrieve('confirm','test')
if __name__=='__main__':unittest.main()
