import unittest
from backend.model_router import OPUS_MODEL, SONNET_MODEL, choose_model

class ModelRouterTests(unittest.TestCase):
    def test_complex_engineering_uses_opus(self):
        self.assertEqual(choose_model("Do a security audit of the whole codebase"), OPUS_MODEL)
    def test_routine_task_uses_sonnet(self):
        self.assertEqual(choose_model("Explain what this function does"), SONNET_MODEL)

if __name__ == "__main__":
    unittest.main()
