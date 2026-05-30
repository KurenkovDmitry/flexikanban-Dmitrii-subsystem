from __future__ import annotations

import importlib
import sys
import types
import unittest


class _FakeSchemaRegistryClient:
    def __init__(self, config: dict) -> None:
        self.config = config


class _FakeProtobufSerializer:
    calls: list[tuple[object, _FakeSchemaRegistryClient, dict | None]] = []

    def __init__(self, msg_type: object, schema_registry_client: _FakeSchemaRegistryClient, conf: dict | None = None):
        self.msg_type = msg_type
        self.schema_registry_client = schema_registry_client
        self.conf = conf
        self.calls.append((msg_type, schema_registry_client, conf))
        if conf is None or "use.deprecated.format" not in conf:
            raise RuntimeError("use.deprecated.format is required")


class _FakeStringSerializer:
    def __init__(self, encoding: str) -> None:
        self.encoding = encoding


class _FakeSerializingProducer:
    def __init__(self, config: dict) -> None:
        self.config = config

    def produce(self, **_: object) -> None:
        return None

    def poll(self, _: int) -> None:
        return None

    def flush(self, _: int) -> None:
        return None


class _FakeEmailPayload2:
    def __init__(self, to: str = "", subject: str = "", body: str = "") -> None:
        self.to = to
        self.subject = subject
        self.body = body


class EmailKafkaPublisherTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self._original_modules = {
            name: sys.modules.get(name)
            for name in (
                "confluent_kafka",
                "confluent_kafka.schema_registry",
                "confluent_kafka.schema_registry.protobuf",
                "confluent_kafka.serialization",
                "src.email_publisher",
                "src.proto.email_pb2",
            )
        }

        confluent_kafka = types.ModuleType("confluent_kafka")
        confluent_kafka.SerializingProducer = _FakeSerializingProducer

        schema_registry = types.ModuleType("confluent_kafka.schema_registry")
        schema_registry.SchemaRegistryClient = _FakeSchemaRegistryClient

        protobuf = types.ModuleType("confluent_kafka.schema_registry.protobuf")
        protobuf.ProtobufSerializer = _FakeProtobufSerializer

        serialization = types.ModuleType("confluent_kafka.serialization")
        serialization.StringSerializer = _FakeStringSerializer

        email_pb2 = types.ModuleType("src.proto.email_pb2")
        email_pb2.EmailPayload2 = _FakeEmailPayload2

        sys.modules["confluent_kafka"] = confluent_kafka
        sys.modules["confluent_kafka.schema_registry"] = schema_registry
        sys.modules["confluent_kafka.schema_registry.protobuf"] = protobuf
        sys.modules["confluent_kafka.serialization"] = serialization
        sys.modules["src.proto.email_pb2"] = email_pb2
        sys.modules.pop("src.email_publisher", None)
        _FakeProtobufSerializer.calls.clear()

    def tearDown(self) -> None:
        for name, module in self._original_modules.items():
            if module is None:
                sys.modules.pop(name, None)
            else:
                sys.modules[name] = module

    def test_protobuf_serializer_uses_explicit_modern_format(self) -> None:
        email_publisher = importlib.import_module("src.email_publisher")

        email_publisher.EmailKafkaPublisher(
            bootstrap_servers="kafka:9092",
            schema_registry_url="http://schema-registry:8081",
            topic="email-proto",
        )

        self.assertEqual(len(_FakeProtobufSerializer.calls), 1)
        msg_type, schema_registry_client, conf = _FakeProtobufSerializer.calls[0]
        self.assertIs(msg_type, _FakeEmailPayload2)
        self.assertEqual(schema_registry_client.config, {"url": "http://schema-registry:8081"})
        self.assertEqual(conf, {"use.deprecated.format": False})


if __name__ == "__main__":
    unittest.main()
