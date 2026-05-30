from __future__ import annotations

from pathlib import Path
import unittest


class RuntimeRequirementsTestCase(unittest.TestCase):
    def test_schema_registry_http_client_dependency_is_declared(self) -> None:
        requirements = Path("requirements.txt").read_text(encoding="utf-8").splitlines()
        normalized = [line.strip().lower() for line in requirements]

        confluent_lines = [line for line in normalized if line.startswith("confluent-kafka")]
        self.assertTrue(confluent_lines)
        self.assertIn("schemaregistry", confluent_lines[0])
        self.assertIn("protobuf", confluent_lines[0])
        self.assertTrue(any(line.startswith("httpx") for line in normalized))


if __name__ == "__main__":
    unittest.main()
