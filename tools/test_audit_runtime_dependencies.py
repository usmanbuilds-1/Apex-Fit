import unittest
from audit_runtime_dependencies import scan

class RuntimeAuditTest(unittest.TestCase):
    def setUp(self):
        self.rows = ["debugRuntimeClasspath\tg:a\t1", "releaseRuntimeClasspath\tg:a\t1",
                     "releaseRuntimeClasspath\tg:b\t2"]

    def test_dedup_and_pagination(self):
        calls = []
        def request(queries):
            calls.append(queries)
            if len(calls) == 1:
                return [{"vulns": [{"id": "TEST-1"}], "next_page_token": "more"}, {}]
            return [{"vulns": [{"id": "TEST-2"}]}]
        result = scan(self.rows, request)
        self.assertEqual(result["modules"], 2)
        self.assertEqual([x["id"] for x in result["findings"]], ["TEST-1", "TEST-2"])
        self.assertEqual(calls[1][0]["page_token"], "more")
        self.assertEqual(result["findings"][0]["variants"], ["debugRuntimeClasspath", "releaseRuntimeClasspath"])

    def test_incomplete_response_fails_closed(self):
        with self.assertRaises(ValueError):
            scan(self.rows, lambda _: [])

    def test_missing_variant_fails_closed(self):
        with self.assertRaises(ValueError):
            scan(self.rows[:1], lambda _: [{}])

    def test_empty_inventory_fails_closed(self):
        with self.assertRaises(ValueError):
            scan([], lambda _: [])

    def test_repeated_page_token_fails_closed(self):
        with self.assertRaises(ValueError):
            scan(self.rows, lambda qs: [{"next_page_token": "again"} for _ in qs])

    def test_clean_scan(self):
        self.assertEqual(scan(self.rows, lambda qs: [{} for _ in qs]), {"modules": 2, "findings": []})

if __name__ == "__main__":
    unittest.main()
