import os
import unittest
from unittest.mock import patch
from fastapi import HTTPException
from main import TranslationRequest, provider_request, extract_thai, verify_quota, _request_times


class TranslationTests(unittest.TestCase):
    def test_explicit_provider(self):
        with patch.dict(os.environ, {"OPENAI_API_KEY": "test", "HANSUB_OPENAI_MODEL": "example",
                                     "ANTHROPIC_API_KEY": "test", "HANSUB_ANTHROPIC_MODEL": "example"}):
            for mode, provider, host in [
                ("cloud_gpt", "openai", "https://api.openai.com/"),
                ("cloud_claude", "anthropic", "https://api.anthropic.com/"),
            ]:
                result = provider_request(TranslationRequest(text="你好", mode=mode))
                self.assertEqual(result[0], provider)
                self.assertTrue(result[2].startswith(host))

    def test_missing_config(self):
        with patch.dict(os.environ, {"OPENAI_API_KEY": "", "HANSUB_OPENAI_MODEL": ""}):
            with self.assertRaises(HTTPException) as raised:
                provider_request(TranslationRequest(text="你好", mode="cloud_gpt"))
            self.assertEqual(raised.exception.status_code, 503)

    def test_outputs(self):
        self.assertEqual(extract_thai("openai", {"choices": [{"message": {"content": "สวัสดี"}}]}), "สวัสดี")
        self.assertEqual(extract_thai("anthropic", {"content": [{"type": "text", "text": "สวัสดี"}]}), "สวัสดี")
        self.assertEqual(extract_thai("gemini", {"candidates": [{"content": {"parts": [{"text": "สวัสดี"}]}}]}), "สวัสดี")
        with self.assertRaises(ValueError):
            extract_thai("openai", {"choices": [{"message": {"content": "你好"}}]})

    def test_quota(self):
        _request_times.clear()
        try:
            with patch("main.MAX_REQUESTS", 1):
                verify_quota()
                with self.assertRaises(HTTPException) as raised:
                    verify_quota()
                self.assertEqual(raised.exception.status_code, 429)
        finally:
            _request_times.clear()


if __name__ == "__main__":
    unittest.main()
