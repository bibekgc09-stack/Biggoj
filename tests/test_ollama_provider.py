import unittest
from backend.llm_provider import OllamaProvider, ProviderError
class OllamaProviderTests(unittest.TestCase):
    def test_anthropic_tool_history_maps_to_openai_format(self):
        messages=[{"role":"assistant","content":[{"type":"text","text":"Inspect."},
          {"type":"tool_use","id":"call_1","name":"workspace_list","input":{"project":"demo"}}]},
          {"role":"user","content":[{"type":"tool_result","tool_use_id":"call_1","content":"{}"}]}]
        mapped=OllamaProvider.to_openai_messages(messages,"system")
        self.assertEqual(mapped[0]["role"],"system")
        self.assertEqual(mapped[1]["tool_calls"][0]["function"]["name"],"workspace_list")
        self.assertEqual(mapped[2]["role"],"tool")
        self.assertEqual(mapped[2]["tool_call_id"],"call_1")
    def test_tool_call_maps_back(self):
        response={"choices":[{"finish_reason":"tool_calls","message":{"content":None,"tool_calls":[
          {"id":"c1","function":{"name":"web_search","arguments":"{\"query\":\"hello\"}"}}]}}]}
        mapped=OllamaProvider.from_openai_response(response)
        self.assertEqual(mapped["stop_reason"],"tool_use")
        self.assertEqual(mapped["content"][0]["input"],{"query":"hello"})
    def test_text_response_maps_back(self):
        mapped=OllamaProvider.from_openai_response({"choices":[{"finish_reason":"stop","message":{"content":"Namaste","tool_calls":[]}}]})
        self.assertEqual(mapped["content"][0]["text"],"Namaste")
        self.assertEqual(mapped["stop_reason"],"end_turn")
    def test_invalid_response_rejected(self):
        with self.assertRaises(ProviderError): OllamaProvider.from_openai_response({})
if __name__=="__main__": unittest.main()
